"""Local-only image analysis worker. Reads a verified Java inventory; never writes original files."""
import argparse, hashlib, json, math, os, sys, time, sqlite3, base64
from pathlib import Path
from collections import defaultdict
os.environ.setdefault("OPENBLAS_NUM_THREADS","2")
os.environ.setdefault("OMP_NUM_THREADS","2")
import numpy as np
import cv2
from PIL import Image, ImageOps
from clustering import cluster, unit

BASE=Path(__file__).resolve().parent
YUNET=BASE/'models/face_detection_yunet_2023mar.onnx'
SFACE=BASE/'models/face_recognition_sface_2021dec.onnx'
Image.MAX_IMAGE_PIXELS=50_000_000
cv2.setNumThreads(2)

def event(kind, **data):
    print(json.dumps(dict(type=kind, **data),ensure_ascii=True,separators=(',',':')),flush=True)

def sha256(path):
    h=hashlib.sha256()
    with path.open('rb') as f:
        for block in iter(lambda:f.read(1024*1024),b''):h.update(block)
    return h.hexdigest()

def image(path):
    with Image.open(path) as im:
        im=ImageOps.exif_transpose(im)
        im.thumbnail((1920,1920), Image.Resampling.LANCZOS)
        return cv2.cvtColor(np.asarray(im.convert('RGB')),cv2.COLOR_RGB2BGR)

def dhash(bgr):
    gray=cv2.cvtColor(cv2.resize(bgr,(9,8),interpolation=cv2.INTER_AREA),cv2.COLOR_BGR2GRAY)
    bits=(gray[:,1:]>gray[:,:-1]).flatten()
    return int(''.join('1' if b else '0' for b in bits),2)

class Faces:
    def __init__(self, prefer_gpu):
        self.detector=cv2.FaceDetectorYN.create(str(YUNET),'',(320,320),0.87,0.3,5000)
        self.recognizer=cv2.FaceRecognizerSF.create(str(SFACE),'')
        self.session=None;self.provider='CPU (OpenCV)';self.note=''
        if prefer_gpu:
            try:
                import onnxruntime as ort
                avail=ort.get_available_providers()
                gpu=next((x for x in ('DmlExecutionProvider','CUDAExecutionProvider') if x in avail),None)
                if gpu:
                    opts=ort.SessionOptions();opts.enable_mem_pattern=False;opts.execution_mode=ort.ExecutionMode.ORT_SEQUENTIAL
                    opts.intra_op_num_threads=2;opts.log_severity_level=3
                    device=os.environ.get('DOCNEXUS_GPU_DEVICE','0')
                    session=ort.InferenceSession(str(SFACE),sess_options=opts,providers=[(gpu,{'device_id':device}),'CPUExecutionProvider'])
                    if gpu not in session.get_providers():raise RuntimeError('GPU provider initialization failed')
                    self.session=session;self.provider=gpu+' adapter '+device+' (embeddings; detection CPU)'
                else:self.note='GPU provider unavailable; using OpenCV CPU.'
            except Exception as e:self.note='GPU initialization failed; using OpenCV CPU: '+str(e)[:180]
    def features(self,bgr):
        def detect(im):
            h,w=im.shape[:2]
            if min(h,w)<24:return []
            self.detector.setInputSize((w,h))
            _,rows=self.detector.detect(im)
            return [] if rows is None else list(rows)
        rows=detect(bgr)
        # EXIF is handled by Pillow; try sideways/upside-down only when upright scan found nothing.
        if not rows:
            for rotation in (cv2.ROTATE_90_CLOCKWISE,cv2.ROTATE_90_COUNTERCLOCKWISE,cv2.ROTATE_180):
                rotated=cv2.rotate(bgr,rotation);rows=detect(rotated)
                if rows:bgr=rotated;break
        results=[]
        def embedding(aligned):
            if self.session is not None:
                try:
                    blob=cv2.dnn.blobFromImage(aligned,1.0,(112,112),(0,0,0),swapRB=True,crop=False)
                    return self.session.run(None,{self.session.get_inputs()[0].name:blob})[0].ravel()
                except Exception as e:
                    self.session=None;self.provider='CPU (OpenCV fallback)';self.note='GPU inference failed: '+str(e)[:180]
            return self.recognizer.feature(aligned).ravel()
        for face in sorted(rows,key=lambda x:(float(x[0]),float(x[1])))[:30]:
            if min(face[2],face[3])<28:continue
            aligned=self.recognizer.alignCrop(bgr,face)
            v1=unit(embedding(aligned).astype(np.float32))
            v2=unit(embedding(cv2.flip(aligned,1)).astype(np.float32))
            vec=unit(v1+v2)
            if not np.isfinite(vec).all():continue
            # Face-only aligned crop, quality prioritizes large/sharp/confident faces.
            sharp=float(cv2.Laplacian(cv2.cvtColor(aligned,cv2.COLOR_BGR2GRAY),cv2.CV_64F).var())
            quality=float(face[-1])*min(1,float(min(face[2],face[3]))/95)*min(1,.45+sharp/180)
            ok,jpeg=cv2.imencode('.jpg',aligned,[int(cv2.IMWRITE_JPEG_QUALITY),76])
            results.append(dict(v=vec.tolist(),quality=quality,cover=base64.b64encode(jpeg.tobytes()).decode('ascii') if ok else ''))
        return results

CACHE_VERSION='sface-yunet-v3-flip-1920'
def open_cache(path):
    path=Path(path);path.parent.mkdir(parents=True,exist_ok=True)
    db=sqlite3.connect(path)
    db.execute('CREATE TABLE IF NOT EXISTS images (key TEXT PRIMARY KEY, payload TEXT NOT NULL)')
    return db

def run(manifest):
    data=json.loads(Path(manifest).read_text(encoding='utf-8'))
    source=Path(data['root']).resolve(strict=True)
    items=data['entries'];requested_faces=bool(data['faces']);gpu=bool(data['gpu'])
    feedback=data.get('feedback',{})
    db=open_cache(data.get('cache',str(BASE/'data'/'faces.sqlite3')))
    start=time.monotonic();exact=defaultdict(list);near=[];faces=[];notes=[];no_face=[];bad=[]
    failed=decoded=hash_bytes=cache_hits=0
    engine=Faces(gpu) if requested_faces else None
    def note(s):
        if len(notes)<100:notes.append(s[:350])
    if engine and engine.note:note(engine.note)
    def tick(done,current='',stage='Analyzing images'):
        event('progress',done=done,total=len(items),provider=engine.provider if engine else 'CPU (duplicates)',current=current,errors=failed,cacheHits=cache_hits,stage=stage)
    tick(0)
    try:
        for i,item in enumerate(items,1):
            ident=int(item['id'])
            try:
                p=source/Path(item['relativePath']);real=p.resolve(strict=True)
                if not real.is_relative_to(source) or p.is_symlink() or not real.is_file():raise ValueError('Unsafe or unavailable file')
                st=real.stat()
                if st.st_size!=item['bytes'] or abs(st.st_mtime_ns//1_000_000-item['modified'])>2:raise ValueError('File changed since inventory scan')
                cachekey=hashlib.sha256(json.dumps([CACHE_VERSION,str(real),st.st_size,st.st_mtime_ns,requested_faces],ensure_ascii=True).encode()).hexdigest()
                row=db.execute('SELECT payload FROM images WHERE key=?',(cachekey,)).fetchone()
                if row:
                    rec=json.loads(row[0]);cache_hits+=1
                    digest=rec['digest'];exact[digest].append(ident)
                else:
                    digest=sha256(real);exact[digest].append(ident);hash_bytes+=st.st_size
                    if st.st_size>64*1024*1024:raise ValueError('Image decode skipped (over 64 MB); exact hash computed')
                    bgr=image(real);h,w=bgr.shape[:2]
                    rec=dict(digest=digest,ratio=math.log(w/max(h,1)),dhash=dhash(bgr),faces=engine.features(bgr) if engine else [])
                    db.execute('INSERT OR REPLACE INTO images VALUES (?,?)',(cachekey,json.dumps(rec,separators=(',',':'))))
                    if i%20==0:db.commit()
                decoded+=1
                ratio,d=rec['ratio'],rec['dhash']
                match=None
                for j,(ref,rr,ids) in enumerate(near):
                    if abs(ratio-rr)<.18 and (ref^d).bit_count()<=5:match=j;break
                if match is None:near.append((d,ratio,[ident]))
                else:near[match][2].append(ident)
                if engine:
                    if not rec['faces']:no_face.append(ident)
                    for j,f in enumerate(rec['faces']):
                        if len(faces)>=30000:note('30,000 face limit reached; remaining faces omitted.');break
                        key=hashlib.sha256((str(real)+'|'+digest+'|'+str(j)+'|'+CACHE_VERSION).encode()).hexdigest()
                        faces.append(dict(id=ident,key=key,v=np.asarray(f['v'],dtype=np.float32),quality=f['quality'],cover=f['cover']))
            except Exception as e:
                failed+=1;bad.append(ident);note(item['relativePath']+': '+str(e))
            if i==len(items) or i%5==0:tick(i,item['relativePath'])
        db.commit()
    finally:db.close()
    tick(len(items),'Comparing face groups','Clustering')
    people=[]
    for i,g in enumerate(cluster(faces,feedback,lambda:tick(len(items),'Refining group matches','Clustering')),1):
        best=max(g['faces'],key=lambda f:f['quality'])
        keys=defaultdict(list)
        for f in g['faces']:keys[str(f['id'])].append(f['key'])
        people.append(dict(id='Person-'+str(i),label=g['label'] or f'Person {i:02d}',entries=sorted(g['photos']),faceKeys=dict(keys),cover=best['cover'],coverEntry=best['id'],tag=g['tag'],review=len(g['photos'])==1))
    def groups(lists,prefix,minimum=2):
        return [dict(id=f'{prefix}-{i+1}',label=f'{prefix} {i+1:02d}',entries=ids) for i,ids in enumerate(lists) if len(ids)>=minimum]
    if engine and engine.note and engine.note not in notes:note(engine.note)
    event('result',done=len(items),total=len(items),decoded=decoded,faces=len(faces),errors=failed,hashedBytes=hash_bytes,cacheHits=cache_hits,elapsedMs=int((time.monotonic()-start)*1000),provider=engine.provider if engine else 'CPU (duplicates)',people=people,exact=groups(list(exact.values()),'Exact'),similar=groups([x[2] for x in near],'Similar'),noFace=no_face,unreadable=bad,notes=notes)

if __name__=='__main__':
    p=argparse.ArgumentParser();p.add_argument('--manifest',required=True);a=p.parse_args()
    try:run(a.manifest)
    except Exception as e:event('fatal',error=str(e)[:500]);sys.exit(1)

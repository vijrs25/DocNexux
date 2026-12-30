"""Local document extraction, classification and cache. No cloud calls."""
import hashlib,json,os,re,shutil,sqlite3,subprocess,tempfile
from pathlib import Path
from PIL import Image,ImageOps
from document_recognition import recognize,recognize_with_filename

BASE=Path(__file__).resolve().parent
ROOT=BASE.parent
Image.MAX_IMAGE_PIXELS=50_000_000
CATEGORIES={
 'Identity': {'आधार':5,'pan card':5,'uidai':5,'elector photo identity card':5,'aadhaar':5,'aadhar':5,'unique identification authority':5,'passport':4,'permanent account number':5,'driving licence':5,'driving license':5,'driver license':5,'driver licence':5,'voter id':5,'date of birth':1},
 'Education': {'statement of marks':5,'senior secondary examination':5,'higher secondary examination':5,'secondary school examination':5,'grade sheet':5,'अंकपत्र':5,'marksheet':5,'mark sheet':5,'transcript':5,'degree certificate':5,'university':2,'semester':2,'examination':2,'roll number':2,'grade point':2,'cgpa':3,'bachelor of':2},
 'Banking': {'passbook':5,'cancelled cheque':5,'statement of account':5,'bank statement':6,'account statement':5,'opening balance':3,'closing balance':3,'account number':2,'ifsc':3,'transaction':2,'debit':1,'credit':1,'balance':1},
 'Medical': {'discharge summary':6,'complete blood count':5,'blood report':5,'medical report':5,'lab report':5,'prescription':5,'diagnosis':4,'patient':3,'hospital':2,'test result':2,'hemoglobin':3,'doctor':2},
 'Insurance': {'insurance policy':6,'health insurance':6,'life insurance':6,'vehicle insurance':6,'motor insurance':6,'policy number':3,'policyholder':3,'premium':2,'sum insured':3},
 'Invoices': {'tax invoice':6,'invoice':4,'bill number':3,'electricity bill':5,'receipt':3,'gstin':3,'amount due':3,'total amount':2,'billing':2,'units consumed':3},
 'Employment': {'experience letter':5,'relieving letter':5,'offer letter':6,'appointment letter':6,'salary slip':6,'payslip':6,'experience certificate':5,'employment':3,'employee id':3,'salary':2,'annual compensation':3,'resignation':4},
 'Legal': {'agreement':4,'affidavit':5,'court':3,'legal notice':5,'contract':3,'lease deed':5,'terms and conditions':2,'party of the first part':4},
 'Travel': {'boarding pass':6,'e-ticket':4,'flight number':4,'booking reference':4,'train number':4,'pnr':3,'departure':2,'arrival':2,'itinerary':4},
}
def classify(text):
    norm=' '.join(text.casefold().split())
    scores=[]
    for name,words in CATEGORIES.items():
        matches=[w for w in words if re.search(r'(?<!\w)'+re.escape(w)+r'(?!\w)',norm)]
        scores.append((sum(words[w] for w in matches),name,matches))
    scores.sort(reverse=True)
    score,category,matched=scores[0];gap=score-scores[1][0]
    if score<3 or gap<2:return 'Needs review','Low evidence',matched[:6]
    return category,('Strong evidence' if score>=7 and gap>=3 else 'Possible match'),matched[:6]

def priority(category):
    if category in {'Identity','Education','Banking','Medical','Employment','Legal','Insurance'}:return 'High'
    if category=='Technical files':return 'Low'
    if category=='Needs review':return 'Review'
    return 'Normal'

def find_tesseract():
    custom=os.environ.get('DOCNEXUS_TESSERACT')
    if custom and Path(custom).is_file():return custom
    for p in (shutil.which('tesseract'),str(Path(os.environ.get('ProgramFiles','C:/Program Files'))/'Tesseract-OCR'/'tesseract.exe'),str(Path(os.environ.get('LOCALAPPDATA','C:/Users/Public'))/'Programs'/'Tesseract-OCR'/'tesseract.exe')):
        if p and Path(p).is_file():return p
    return None

def ocr_image(path,exe,lang):
    with tempfile.TemporaryDirectory(prefix='docnexus-ocr-') as tmp:
        with Image.open(path) as im:
            im=ImageOps.exif_transpose(im).convert('L');im.thumbnail((2400,2400),Image.Resampling.LANCZOS)
            if max(im.size)<1200:
                factor=min(2,1200/max(im.size));im=im.resize(tuple(max(1,int(x*factor)) for x in im.size),Image.Resampling.LANCZOS)
            im=ImageOps.autocontrast(im)
            raster=Path(tmp)/'ocr.png';im.save(raster)
        env=dict(os.environ,OMP_THREAD_LIMIT='2')
        proc=subprocess.run([exe,str(raster),'stdout','-l',lang,'--psm','6'],capture_output=True,timeout=45,env=env)
        if proc.returncode:raise RuntimeError('OCR failed; verify Tesseract and language data.')
        return proc.stdout.decode('utf-8','replace')[:16000]

def pdf_content(path,limit,exe,lang):
    cp=os.pathsep.join([str(ROOT/'runtime'/'classes'),str(ROOT/'runtime'/'lib'/'*')])
    with tempfile.TemporaryDirectory(prefix='docnexus-pdf-') as tmp:
        proc=subprocess.run(['java','-Xmx384m','-cp',cp,'io.docnexus.PdfContent',str(path),tmp,str(limit),str(bool(exe)).lower()],capture_output=True,timeout=90)
        if proc.returncode:raise RuntimeError('PDF cannot be extracted (encrypted, damaged, unsupported, or too large).')
        payload=json.loads((Path(tmp)/'result.json').read_text(encoding='utf-8'));texts=[];ocr_pages=0;needs=0;warnings=[]
        for p in payload['pages']:
            text=p['text']
            if p['sparse']:
                if exe and p['image']:
                    try:
                        recognized=ocr_image(p['image'],exe,lang);ocr_pages+=1
                        if recognized.strip():text=(text+'\n'+recognized).strip()
                    except Exception as e:warnings.append('Page '+str(p['page'])+': '+str(e))
                else:needs+=1
            texts.append(text)
        method='PDFBox + OCR' if ocr_pages else 'PDFBox'
        total=payload['totalPages'];read=len(payload['pages'])
        if total>read:warnings.append(f'Only first {read} of {total} pages analyzed.')
        if needs:warnings.append(f'{needs} sparse page(s) need OCR. Install Tesseract.')
        return '\n\n'.join(texts)[:24000],method,read,total,' '.join(warnings)

def analyse(manifest):
    root=Path(manifest['root']).resolve(strict=True);entries=manifest['entries']
    exe=find_tesseract();lang=os.getenv('DOCNEXUS_OCR_LANG','eng')
    cache=Path(manifest['cache']);cache.parent.mkdir(parents=True,exist_ok=True)
    db=sqlite3.connect(cache);db.execute('CREATE TABLE IF NOT EXISTS documents (key TEXT PRIMARY KEY,payload TEXT NOT NULL)')
    cached=errors=0
    try:
        yield dict(type='progress',done=0,total=len(entries),cacheHits=0,errors=0,current='',ocrAvailable=bool(exe))
        for i,item in enumerate(entries,1):
            result=dict(id=item['id'],name=item['name'],relativePath=item['relativePath'],kind=item['kind'],category='Needs review',evidence='Low evidence',matches=[],text='',method='',pages=0,totalPages=0,warning='',cached=False)
            try:
                p=root/Path(item['relativePath']);real=p.resolve(strict=True)
                if not real.is_relative_to(root) or p.is_symlink() or not real.is_file():raise ValueError('Unsafe or unavailable file.')
                stat=real.stat()
                if stat.st_size!=item['bytes'] or abs(stat.st_mtime_ns//1_000_000-item['modified'])>2:raise ValueError('File changed since scan.')
                if item['kind']=='OTHER':
                    result.update(category='Technical files',priority='Low',evidence='File extension',method='Metadata only',matches=[],warning='Technical file not opened or executed.');result.update(recognize('','Technical files',item['name']))
                    yield dict(type='document',document=result)
                    yield dict(type='progress',done=i,total=len(entries),cacheHits=cached,errors=errors,current=item['name'],ocrAvailable=bool(exe))
                    continue
                if stat.st_size>64*1024*1024:raise ValueError('File exceeds 64 MB document limit.')
                ck=hashlib.sha256(json.dumps(['doc-4.0',str(real),stat.st_size,stat.st_mtime_ns,manifest['pageLimit'],bool(exe),lang]).encode()).hexdigest()
                row=db.execute('SELECT payload FROM documents WHERE key=?',(ck,)).fetchone()
                if row:
                    result.update(json.loads(row[0]));result['cached']=True;cached+=1
                else:
                    if item['kind']=='PDF':
                        text,method,pages,total,warning=pdf_content(real,manifest['pageLimit'],exe,lang)
                    elif exe:
                        text,method,pages,total,warning=ocr_image(real,exe,lang),'Tesseract OCR',1,1,''
                    else:
                        text,method,pages,total,warning='','OCR unavailable',0,1,'Install Tesseract to read images.'
                    cat,evidence,matches=classify(text)
                    if not text.strip():warning=(warning+' No readable text detected.').strip()
                    record=dict(text=text,method=method,category=cat,evidence=evidence,matches=matches,pages=pages,totalPages=total,warning=warning)
                    result.update(record)
                    # Avoid saving transient OCR/PDF failures; text-only valid documents are cacheable.
                    if not warning or (text.strip() and 'Only first' in warning and 'need OCR' not in warning and 'failed' not in warning):
                        db.execute('INSERT OR REPLACE INTO documents VALUES (?,?)',(ck,json.dumps(record,ensure_ascii=False)))
                        db.commit()
            except Exception as e:
                errors+=1;result['warning']=str(e)[:350];result['method']='Unreadable'
            if result['text']:
                result['category'],result['evidence'],result['matches']=classify(result['text'])
            result['priority']=priority(result['category'])
            result.update(recognize_with_filename(result['text'],result['category'],item['name']))
            if result['priority']=='Review' and not result['suggestedName'].rsplit('.',1)[0].lower().endswith('_review'):
                p=Path(result['suggestedName']);result['suggestedName']=p.stem+'_Review'+p.suffix
            yield dict(type='document',document=result)
            yield dict(type='progress',done=i,total=len(entries),cacheHits=cached,errors=errors,current=item['name'],ocrAvailable=bool(exe))
        yield dict(type='complete',done=len(entries),total=len(entries),cacheHits=cached,errors=errors,ocrAvailable=bool(exe))
    finally:db.close()

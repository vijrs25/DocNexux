"""Job-scoped FastAPI server bound to loopback, random port, one authenticated job."""
import argparse,json,os,secrets,socket
from pathlib import Path
from fastapi import FastAPI,Request,HTTPException
from fastapi.responses import StreamingResponse
import uvicorn
from document_engine import analyse,find_tesseract

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--manifest',required=True);args=ap.parse_args()
    manifest=json.loads(Path(args.manifest).read_text(encoding='utf-8'))
    token=os.environ['DOCNEXUS_JOB_TOKEN'];started=False
    app=FastAPI(docs_url=None,redoc_url=None,openapi_url=None)
    def authorize(r):
        if not secrets.compare_digest(r.headers.get('x-docnexus-job',''),token):raise HTTPException(403)
    @app.get('/health')
    def health(r:Request):
        authorize(r);return {'status':'UP','ocrAvailable':bool(find_tesseract())}
    @app.post('/analyze')
    def analyze(r:Request):
        nonlocal started
        authorize(r)
        if started:raise HTTPException(409)
        started=True
        def stream():
            try:
                for event in analyse(manifest):yield json.dumps(event,ensure_ascii=True,separators=(',',':'))+'\n'
            except Exception as e:yield json.dumps({'type':'fatal','error':str(e)[:350]})+'\n'
        return StreamingResponse(stream(),media_type='application/x-ndjson')
    sock=socket.socket();sock.bind(('127.0.0.1',0));sock.listen(16)
    print(json.dumps({'port':sock.getsockname()[1]}),flush=True)
    server=uvicorn.Server(uvicorn.Config(app,log_level='warning',access_log=False))
    server.run(sockets=[sock])
if __name__=='__main__':main()

import { bootstrapApplication, DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { Component, OnDestroy, OnChanges, Input, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';

type Kind='ALL'|'PDF'|'IMAGE'|'OTHER';
interface Entry {id:number;name:string;relativePath:string;kind:Exclude<Kind,'ALL'>;bytes:number;modified:number}
interface Scan {id:string;root:string;state:string;discovered:number;pdfs:number;images:number;others:number;bytes:number;errors:number;truncated:boolean;current:string;notes:string[]}
interface Copy {state:string;destination:string;total:number;copied:number;skipped:number;failed:number;bytes:number;current:string;notes:string[]}
interface Page {items:Entry[];total:number;offset:number;limit:number}
interface Group {id:string;label:string;entries:number[];cover?:string;review?:boolean;tag?:string}
interface Result {done:number;total:number;decoded:number;faces:number;errors:number;hashedBytes:number;cacheHits?:number;elapsedMs:number;provider:string;people:Group[];exact:Group[];similar:Group[];noFace:number[];unreadable:number[];notes:string[]}
interface Analysis {ready:boolean;state:string;error?:string;progress?:{done:number;total:number;provider:string;current:string;errors:number;cacheHits?:number;stage?:string};result?:Result}
interface DocRecord {id:number;name:string;relativePath:string;kind:string;category:string;priority:string;evidence:string;matches:string[];method:string;pages:number;totalPages:number;warning:string;cached:boolean;snippet?:string;text?:string;documentType:string;typeEvidence:string;metadata:Record<string,string>;suggestedName:string;owner?:string;expiryStatus?:string}
interface DocStatus {ready:boolean;state:string;error?:string;count?:number;categories?:Record<string,number>;priorities?:Record<string,number>;types?:Record<string,number>;owners?:Record<string,number>;typeCatalog?:Record<string,string[]>;expiry?:{expired:number;upcoming:number};progress?:{done:number;total:number;cacheHits:number;errors:number;current:string;ocrAvailable?:boolean}}
interface DocPage {items:DocRecord[];total:number;offset:number;limit:number}
@Component({selector:'dn-thumb',standalone:true,imports:[CommonModule],template:'<div class="thumb"><img *ngIf="url" [src]="url" alt="Local thumbnail"><span *ngIf="!url">▧</span></div>'})
class Thumb implements OnChanges, OnDestroy {
 @Input() scan='';@Input() id=0;url='';epoch=0;
 async ngOnChanges(){const e=++this.epoch;if(this.url)URL.revokeObjectURL(this.url);this.url='';if(!this.scan||!this.id)return;try{const r=await fetch('/api/scans/'+this.scan+'/files/'+this.id+'/thumbnail',{headers:{'X-DocNexus':'1'}});if(!r.ok)return;const b=await r.blob();if(e===this.epoch)this.url=URL.createObjectURL(b)}catch{}}
 ngOnDestroy(){this.epoch++;if(this.url)URL.revokeObjectURL(this.url)}
}

@Component({selector:'app-root',standalone:true,imports:[CommonModule,FormsModule,Thumb],templateUrl:'./app.html'})
class App implements OnDestroy {
  private sanitizer=inject(DomSanitizer);
  source=''; destination=''; status:Scan|null=null; copy:Copy|null=null; page:Page={items:[],total:0,offset:0,limit:60};
  kind:Kind='ALL'; query=''; selected=new Set<number>(); busy=false; error=''; tab:'files'|'activity'|'images'|'documents'|'rag'|'monitor'='files'; analysis:Analysis|null=null; faceEnabled=true;gpuEnabled=true;groupKind:'people'|'exact'|'similar'|'noFace'|'unreadable'='people'; groupOffset=0;activeGroupId='';groupName='';memberOffset=0;mergeId='';splitName='';splitSelected=new Set<number>();peopleFilter:'all'|'review'='all';view:'gallery'|'groups'='gallery'; previewEntry:Entry|null=null; previewUrl:SafeResourceUrl|null=null; previewObject=''; previewError=''; previewLoading=false; previewEpoch=0;
  doc:DocStatus|null=null;docPage:DocPage={items:[],total:0,offset:0,limit:40};docCategory='All';docPriority='All';docQuery='';docImages=true;docTechnical=true;docPageLimit=5;docSelected=new Set<number>();docDetail:DocRecord|null=null;docEditCategory='';docEditPriority='';docEditType='';docEditMetadata:Record<string,string>={};docType='All';docOwner='All';docExpiry='All';docByOwner=false;docRename=true;showDocText=false;docEpoch=0;
  rag:{state:string;done:number;total:number;omitted:number;error:string;warning:string;reused:number;embedded:number;indexMs:number;traceId:string;embeddingModel:string;chatModel:string}|null=null;
  question='';answer:{answer:string;model:string;latencyMs:number;tokensPerSecond:number;traceId?:string;stages?:Record<string,number>;sources:{number:number;id:number;name:string;documentType:string;excerpt:string;score:number}[]}|null=null;asking=false;
  monitor:{requests:number;errors:number;avgMs:number;heapUsed:number;heapMax:number;processCpu:number;systemCpu:number;ramTotal:number;ramFree:number;uptimeMs:number;lokiEnabled:boolean;tempoEnabled:boolean;gpu:{available:boolean;status:string;name?:string;utilization?:number;memoryUsedMiB?:number;memoryTotalMiB?:number;temperatureC?:number};routes:{route:string;requests:number;errors:number;avgMs:number;maxMs:number}[];recent:{time:string;requestId:string;method:string;path:string;status:number;durationMs:number}[]}|null=null;
  async openRag(){this.tab='rag';this.answer=null;await this.loadRag();}
  async loadRag(){if(!this.status)return;const id=this.status.id;try{const result=await this.api<typeof this.rag>('/scans/'+id+'/rag');if(this.status?.id===id)this.rag=result}catch(e){this.message(e)}}
  async buildRag(){if(!this.status||this.asking)return;this.answer=null;this.busy=true;try{this.rag=await this.api<typeof this.rag>('/scans/'+this.status.id+'/rag/index',{})}catch(e){this.message(e)}finally{this.busy=false}}
  async askRag(){if(!this.status||this.asking||!this.question.trim())return;this.asking=true;this.error='';this.answer=null;const id=this.status.id;let completed=false;
    try{const r=await fetch('/api/scans/'+id+'/rag/ask-stream',{method:'POST',headers:{'X-DocNexus':'1','Content-Type':'application/json'},body:JSON.stringify({question:this.question})});if(!r.ok||!r.body)throw new Error('Streaming request failed ('+r.status+')');
      const reader=r.body.getReader(),decoder=new TextDecoder();let buffer='';const event=(line:string)=>{if(!line.trim())return;const e=JSON.parse(line);if(this.status?.id!==id)return;
        if(e.type==='sources'){this.answer={answer:'',model:'qwen2.5:1.5b',latencyMs:0,tokensPerSecond:0,sources:e.sources};}
        if(e.type==='delta'&&this.answer)this.answer={...this.answer,answer:this.answer.answer+e.text};
        if(e.type==='done'){this.answer=e.result;completed=true;}
        if(e.type==='error')throw new Error(e.error||'AI operation failed.');
      };
      try{while(true){const {done,value}=await reader.read();if(done)break;buffer+=decoder.decode(value,{stream:true});let at:number;while((at=buffer.indexOf('\n'))>=0){event(buffer.slice(0,at));buffer=buffer.slice(at+1);}}buffer+=decoder.decode();if(buffer.trim())event(buffer);if(!completed&&this.status?.id===id)throw new Error('Incomplete answer stream. Try again.');}finally{await reader.cancel().catch(()=>{});}
    }catch(e){if(this.status?.id===id){this.answer=null;this.message(e)}}finally{this.asking=false}}
  async openMonitor(){this.tab='monitor';await this.loadMonitor()}
  async loadMonitor(){try{this.monitor=await this.api<typeof this.monitor>('/monitoring')}catch(e){this.message(e)}}
  percent(n:number){return n<0?'Unavailable':(n*100).toFixed(1)+'%'}
  docCategories=['Identity','Education','Banking','Medical','Employment','Legal','Insurance','Invoices','Travel','Technical files','Needs review'];docPriorities=['High','Normal','Low','Review'];
  private timer:number; private polling=false; private pageEpoch=0;
  constructor(){this.timer=window.setInterval(()=>void this.poll(),900)}
  ngOnDestroy(){window.clearInterval(this.timer);this.closePreview()}
  get scanning(){return this.status?.state==='SCANNING'}
  get analyzing(){return this.analysis?.state==='ANALYZING'}
  get analyzingPercent(){const p=this.analysis?.progress;return p?.total?Math.round(p.done*100/p.total):0}
  get groups():Group[]{const r=this.analysis?.result;if(!r)return [];if(this.groupKind==='noFace'||this.groupKind==='unreadable')return [{id:this.groupKind,label:this.groupKind==='noFace'?'No face detected':'Unreadable / unsupported',entries:r[this.groupKind]}].filter(g=>g.entries.length);return r[this.groupKind].filter(g=>g.entries.length>0&&(this.groupKind!=='people'||this.peopleFilter==='all'||g.review))}
  get mergeCandidates(){return (this.analysis?.result?.people||[]).filter(g=>g.id!==this.activeGroupId&&g.entries.length)}
  get group(){return this.groups.find(g=>g.id===this.activeGroupId)}
  get documenting(){return this.doc?.state==='ANALYZING'}
  get docPercent(){const p=this.doc?.progress;return p?.total?Math.round(p.done/p.total*100):0}
  get copying(){return this.copy?.state==='COPYING'}
  get canCopy(){return !!this.status&&['COMPLETE','CANCELLED'].includes(this.status.state)&&!this.copying&&!this.busy&&!this.analyzing&&!this.documenting}
  get copyPercent(){return this.copy?.total?Math.round((this.copy.copied+this.copy.failed+this.copy.skipped)*100/this.copy.total):0}
  get allPageSelected(){return this.page.items.length>0&&this.page.items.every(e=>this.selected.has(e.id))}
  get previewImage(){return this.previewEntry?.kind==='IMAGE'}
  async api<T>(path:string,body?:unknown):Promise<T>{const r=await fetch('/api'+path,{method:body===undefined?'GET':'POST',headers:{'X-DocNexus':'1',...(body===undefined?{}:{'Content-Type':'application/json'})},...(body===undefined?{}:{body:JSON.stringify(body)})});if(!r.ok){const data=await r.json().catch(()=>({}));throw new Error(data.error||'Request failed ('+r.status+')')}return r.status===204?null as T:await r.json() as T}
  message(e:unknown){this.error=e instanceof Error?e.message:String(e)}
  async choose(which:'source'|'destination'){this.busy=true;this.error='';try{const r=await this.api<{path:string}>('/choose-folder',{});if(r.path){if(which==='source'){this.source=r.path;this.destination=r.path;}else this.destination=r.path}}catch(e){this.message(e)}finally{this.busy=false}}
  async start(){if(!this.source.trim())return;this.busy=true;this.error='';this.closePreview();try{const result=await this.api<Scan>('/scans',{path:this.source});this.status=result;this.rag=null;this.answer=null;this.copy=null;this.analysis=null;this.doc=null;this.docPage={items:[],total:0,offset:0,limit:40};this.docSelected.clear();this.docDetail=null;this.activeGroupId='';this.selected.clear();this.kind='ALL';this.query='';this.page={items:[],total:0,offset:0,limit:60};this.destination=this.destination||result.root;this.tab='files';await this.loadPage(0);await this.loadAnalysis()}catch(e){this.message(e)}finally{this.busy=false}}
  async poll(){if(this.polling)return;this.polling=true;const id=this.status?.id;try{if(this.tab==='monitor')await this.loadMonitor();if(!id)return;if(this.rag?.state==='INDEXING')await this.loadRag();if(this.scanning){const updated=await this.api<Scan>('/scans/'+id);if(this.status?.id!==id)return;this.status=updated;await this.loadPage(this.page.offset)}if(this.analyzing){await this.loadAnalysis();}if(this.documenting){await this.loadDocs();}if(this.copying){const updated=await this.api<Copy>('/scans/'+id+'/copy');if(this.status?.id===id)this.copy=updated}}catch(e){this.message(e)}finally{this.polling=false}}
  async loadPage(offset=0){if(!this.status)return;const epoch=++this.pageEpoch,id=this.status.id;try{const p=await this.api<Page>('/scans/'+id+'/files?'+new URLSearchParams({kind:this.kind,q:this.query,offset:String(offset),limit:'60'}));if(epoch===this.pageEpoch&&id===this.status?.id)this.page=p}catch(e){this.message(e)}}
  async loadAnalysis(){if(!this.status)return;const id=this.status.id;try{const a=await this.api<Analysis>('/scans/'+id+'/analysis');if(this.status?.id===id){this.analysis=a;if(a.state==='COMPLETE'&&this.view==='gallery'&&this.analyzingPercent===100)this.view='groups'}}catch(e){this.message(e)}}
  openImages(){this.tab='images';this.kind='IMAGE';this.query='';this.view=this.analysis?.result?'groups':'gallery';void this.loadPage(0);void this.loadAnalysis()}
  async runAnalysis(){if(!this.status||this.scanning||this.copying||this.analyzing||this.documenting)return;this.busy=true;this.error='';try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis',{faces:this.faceEnabled,gpu:this.gpuEnabled});this.view='groups';this.activeGroupId='';this.groupOffset=0;this.peopleFilter='all';}catch(e){this.message(e)}finally{this.busy=false}}
  async cancelAnalysis(){if(!this.status)return;try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis/cancel',{})}catch(e){this.message(e)}}
  selectKind(k:'people'|'exact'|'similar'|'noFace'|'unreadable'){this.groupKind=k;this.activeGroupId='';this.groupOffset=0;this.memberOffset=0;this.splitSelected.clear()}
  selectGroup(g:Group){this.activeGroupId=g.id;this.groupName=g.label;this.memberOffset=0;this.mergeId='';this.splitName='';this.splitSelected.clear()}
  async renameGroup(){if(!this.status||!this.group)return;try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis/groups/'+this.group.id+'/rename',{label:this.groupName})}catch(e){this.message(e)}}
  async removeMember(id:number){if(!this.status||!this.group)return;try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis/groups/'+this.group.id+'/remove',{entryId:id});this.memberOffset=0}catch(e){this.message(e)}}
  async mergeGroups(){if(!this.status||!this.group||!this.mergeId||!confirm('Merge these groups? Confirm that they represent the same person.'))return;try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis/groups/'+this.group.id+'/merge',{sourceId:this.mergeId});this.mergeId='';this.splitSelected.clear()}catch(e){this.message(e)}}
  toggleSplit(id:number){this.splitSelected.has(id)?this.splitSelected.delete(id):this.splitSelected.add(id)}
  async splitGroup(){if(!this.status||!this.group||!this.splitSelected.size||!this.splitName.trim())return;try{this.analysis=await this.api<Analysis>('/scans/'+this.status.id+'/analysis/groups/'+this.group.id+'/split',{entries:[...this.splitSelected],label:this.splitName});this.splitSelected.clear();this.splitName='';this.memberOffset=0}catch(e){this.message(e)}}
  async copyGroup(){if(!this.status||!this.group||!this.destination.trim()||!this.canCopy)return;const g=this.group;if(!confirm('Copy '+g.entries.length+' images from '+g.label+' into a new folder? Originals remain unchanged.'))return;try{this.copy=await this.api<Copy>('/scans/'+this.status.id+'/analysis/groups/'+g.id+'/copy',{destination:this.destination});this.tab='activity'}catch(e){this.message(e)}}
  openDocs(){this.tab='documents';this.docDetail=null;void this.loadDocs()}
  async loadDocs(){if(!this.status)return;const id=this.status.id;try{this.doc=await this.api<DocStatus>('/scans/'+id+'/documents');if(this.doc.state!=='IDLE'&&this.tab==='documents')await this.loadDocPage(this.docPage.offset)}catch(e){this.message(e)}}
  async runDocs(){if(!this.status||this.scanning||this.copying||this.analyzing||this.documenting)return;this.busy=true;this.error='';this.rag=null;this.answer=null;this.docSelected.clear();this.docDetail=null;this.docPage={items:[],total:0,offset:0,limit:40};this.docPriority='All';this.docCategory='All';this.docType='All';this.docOwner='All';this.docExpiry='All';this.docQuery='';try{this.doc=await this.api<DocStatus>('/scans/'+this.status.id+'/documents',{images:this.docImages,technical:this.docTechnical,pageLimit:this.docPageLimit})}catch(e){this.message(e)}finally{this.busy=false}}
  async cancelDocs(){if(!this.status)return;try{this.doc=await this.api<DocStatus>('/scans/'+this.status.id+'/documents/cancel',{})}catch(e){this.message(e)}}
  async loadDocPage(offset=0){if(!this.status||!this.doc||this.doc.state==='IDLE')return;const epoch=++this.docEpoch,id=this.status.id;try{const page=await this.api<DocPage>('/scans/'+id+'/documents/results?'+new URLSearchParams({category:this.docCategory,priority:this.docPriority,q:this.docQuery,type:this.docType,owner:this.docOwner,expiry:this.docExpiry,offset:String(offset),limit:'40'}));if(epoch===this.docEpoch&&id===this.status?.id)this.docPage=page}catch(e){this.message(e)}}
  filterDocs(priority:string){this.docPriority=priority;this.docDetail=null;void this.loadDocPage(0)}
  toggleDoc(id:number){this.docSelected.has(id)?this.docSelected.delete(id):this.docSelected.add(id)}
  get docTypeOptions(){const cats=this.doc?.typeCatalog||{};return this.docCategory==='All'?Object.values(cats).flat():(cats[this.docCategory]||[])}
  get docFolders(){return Object.entries(this.doc?.typeCatalog||{}).flatMap(([category,types])=>types.map(type=>({category,type,count:this.doc?.types?.[type]||0}))).filter(f=>f.count>0)}
  openDocFolder(category:string,type:string){this.docPriority='All';this.docCategory=category;this.docType=type;this.docOwner='All';this.docExpiry='All';this.docQuery='';this.docDetail=null;this.docSelected.clear();void this.loadDocPage(0)}
  get docOwnerOptions(){return Object.keys(this.doc?.owners||{}).sort()}
  get docEditTypeOptions(){return this.doc?.typeCatalog?.[this.docEditCategory]||[]}
  changeDocCategory(){this.docType='All';void this.loadDocPage(0)}
  changeEditCategory(){const choices=this.docEditTypeOptions;if(!choices.includes(this.docEditType))this.docEditType=choices[choices.length-1]||''}
  filterExpiry(which:string){this.docExpiry=which;this.docPriority='All';this.docCategory='All';this.docType='All';this.docOwner='All';this.docQuery='';this.docDetail=null;void this.loadDocPage(0)}
  async inspectDoc(id:number){if(!this.status)return;try{this.docDetail=await this.api<DocRecord>('/scans/'+this.status.id+'/documents/results/'+id);this.docEditCategory=this.docDetail.category;this.docEditPriority=this.docDetail.priority;this.docEditType=this.docDetail.documentType;this.docEditMetadata={...this.docDetail.metadata};this.showDocText=false}catch(e){this.message(e)}}
  async saveDoc(){if(!this.status||!this.docDetail||this.documenting)return;try{const id=this.docDetail.id;this.doc=await this.api<DocStatus>('/scans/'+this.status.id+'/documents/results/'+id,{category:this.docEditCategory,priority:this.docEditPriority,documentType:this.docEditType,metadata:this.docEditMetadata});await this.inspectDoc(id);await this.loadDocPage(this.docPage.offset)}catch(e){this.message(e)}}
  async copyDocs(mode:'selected'|'high'|'all'|'folder'){if(!this.status||!this.destination.trim()||!this.canCopy)return;const ids=mode==='selected'?[...this.docSelected]:[];if(mode==='selected'&&!ids.length)return;if(!confirm('Copy '+(mode==='selected'?ids.length+' selected':mode==='high'?'High priority':mode==='folder'?this.docType+' folder':'all analyzed')+' documents into new subtype folders? '+ (this.docByOwner?'Grouped by extracted owner. ':'')+(this.docRename?'Only copies receive suggested names. ':'')+'Originals are unchanged.'))return;this.busy=true;try{this.copy=await this.api<Copy>('/scans/'+this.status.id+'/documents/copy',{destination:this.destination,selected:ids,priority:mode==='high'?'High':'All',byOwner:this.docByOwner,rename:this.docRename,type:mode==='folder'?this.docType:'All'});this.tab='activity'}catch(e){this.message(e)}finally{this.busy=false}}
  async openEntry(id:number){if(!this.status)return;try{const e=await this.api<Entry>('/scans/'+this.status.id+'/files/'+id+'/metadata');await this.preview(e)}catch(e){this.message(e)}}
  filter(k:Kind){this.kind=k;void this.loadPage(0)}
  toggle(id:number){this.selected.has(id)?this.selected.delete(id):this.selected.add(id)}
  togglePage(){const remove=this.allPageSelected;for(const e of this.page.items)remove?this.selected.delete(e.id):this.selected.add(e.id)}
  async cancelScan(){if(!this.status)return;try{this.status=await this.api<Scan>('/scans/'+this.status.id+'/cancel',{});}catch(e){this.message(e)}}
  async organize(allSupported:boolean){if(!this.status||!this.canCopy)return;const count=allSupported?this.status.pdfs+this.status.images:this.selected.size;if(!count||!this.destination.trim())return;if(!window.confirm('Copy '+count.toLocaleString()+' files to a NEW DocNexus folder in:\n'+this.destination+'\n\nOriginal files remain unchanged. Existing files are never overwritten. Continue?'))return;this.busy=true;this.error='';try{this.copy=await this.api<Copy>('/scans/'+this.status.id+'/copy',{destination:this.destination,selected:[...this.selected],allSupported});this.tab='activity'}catch(e){this.message(e)}finally{this.busy=false}}
  async cancelCopy(){if(!this.status)return;try{this.copy=await this.api<Copy>('/scans/'+this.status.id+'/copy/cancel',{})}catch(e){this.message(e)}}
  async preview(e:Entry){if(!this.status)return;this.closePreview();this.previewEntry=e;this.previewLoading=true;const epoch=++this.previewEpoch;try{const r=await fetch('/api/scans/'+this.status.id+'/files/'+e.id+'/preview',{headers:{'X-DocNexus':'1'}});if(!r.ok){const j=await r.json().catch(()=>({}));throw new Error(j.error||'Preview unavailable')};const blob=await r.blob();if(epoch!==this.previewEpoch)return;this.previewObject=URL.createObjectURL(blob);this.previewUrl=this.sanitizer.bypassSecurityTrustResourceUrl(this.previewObject)}catch(err){if(epoch===this.previewEpoch)this.previewError=err instanceof Error?err.message:String(err)}finally{if(epoch===this.previewEpoch)this.previewLoading=false}}
  closePreview(){this.previewEpoch++;if(this.previewObject)URL.revokeObjectURL(this.previewObject);this.previewObject='';this.previewUrl=null;this.previewEntry=null;this.previewError='';this.previewLoading=false}
  size(n:number){if(n<1024)return n+' B';if(n<1024**2)return(n/1024).toFixed(1)+' KB';if(n<1024**3)return(n/1024**2).toFixed(1)+' MB';return(n/1024**3).toFixed(2)+' GB'}
  count(n:number|undefined){return (n??0).toLocaleString()}
  stateLabel(s:string){return s.toLowerCase().replaceAll('_',' ')}
  track(_:number,e:Entry){return e.id}
}
bootstrapApplication(App).catch(console.error);

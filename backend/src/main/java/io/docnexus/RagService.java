package io.docnexus;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import io.micrometer.core.instrument.*;
import io.opentelemetry.api.trace.Span;

@Service public class RagService implements AutoCloseable {
 record Source(long id,String name,String type,String text){}
 record Chunk(long id,String name,String type,String text){}
 record Item(Chunk c,float[] vector){}
 record Hit(int number,long id,String name,String documentType,String excerpt,double score){}
 private final DocumentAnalysis docs; private final LocalModel model; private final MeterRegistry meters;private final TraceService traces;
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"docnexus-rag-index");t.setDaemon(true);return t;});
 private long revision;private String scan="",state="IDLE",error="",warning="",digest="",traceId="";private int done,total,omitted,reused,embedded;private long indexMs; private List<Item> index=List.of(); private boolean asking;
 public RagService(DocumentAnalysis docs,LocalModel model,MeterRegistry meters,TraceService traces){this.docs=docs;this.model=model;this.meters=meters;this.traces=traces;}
 public synchronized Map<String,Object> status(String id){
  docs.status(id);boolean current=scan.equals(id);String display=current?state:"IDLE";
  if(current&&state.equals("READY")){try{if(docs.revision(id)!=revision)display="STALE";}catch(Exception e){display="STALE";}}
  return Map.ofEntries(Map.entry("state",display),Map.entry("done",current?done:0),Map.entry("total",current?total:0),Map.entry("omitted",current?omitted:0),Map.entry("error",current?error:""),Map.entry("warning",current?warning:""),Map.entry("reused",current?reused:0),Map.entry("embedded",current?embedded:0),Map.entry("indexMs",current?indexMs:0),Map.entry("traceId",current?traceId:""),Map.entry("embeddingModel",LocalModel.EMBED),Map.entry("chatModel",LocalModel.CHAT));
 }
 static List<Chunk> chunks(List<Source> src,int limit){
  List<Chunk> out=new ArrayList<>();
  for(var s:src){String text=s.text().strip();if(text.isEmpty())continue;
   for(int start=0;start<text.length()&&out.size()<limit;start+=1000){int end=Math.min(text.length(),start+1200);out.add(new Chunk(s.id(),s.name(),s.type(),text.substring(start,end)));if(end==text.length())break;}
   if(out.size()>=limit)break;
  }return out;
 }
 public synchronized Map<String,Object> build(String id){
  if(state.equals("INDEXING")||asking)throw new IllegalStateException("Wait for current AI operation.");
  long rev=docs.revision(id);var src=docs.ragSources(id);if(docs.revision(id)!=rev)throw new IllegalStateException("Documents changed; retry.");
  var chunks=chunks(src,2401);if(chunks.isEmpty())throw new IllegalArgumentException("Analyze readable documents first.");
  omitted=chunks.size()>2400?1:0;var work=List.copyOf(chunks.subList(0,Math.min(2400,chunks.size())));revision=rev;scan=id;state="INDEXING";error="";warning="";done=0;reused=0;embedded=0;indexMs=0;total=work.size();index=List.of();
  worker.submit(()->indexWork(id,rev,work));return status(id);
 }
 private void indexWork(String id,long rev,List<Chunk> work){
  long start=System.nanoTime();Span root=traces.root("rag.index");boolean ok=false;synchronized(this){traceId=root.getSpanContext().getTraceId();}
  try{
   long mark=System.nanoTime();Span cacheSpan=traces.child(root,"rag.cache.load");String modelDigest;Map<String,float[]> old;
   boolean step=false;try{modelDigest=model.embeddingDigest();old=VectorCache.load(modelDigest);step=true;}finally{traces.finish(cacheSpan,"cache_load",System.nanoTime()-mark,step);}
   List<Item> items=new ArrayList<>();Map<String,float[]> fresh=new LinkedHashMap<>();int dimension=0;
   for(int i=0;i<work.size();i+=16){
    var batch=work.subList(i,Math.min(work.size(),i+16));List<String> inputs=new ArrayList<>();List<String> keys=new ArrayList<>();Map<String,String> missing=new LinkedHashMap<>();
    for(var c:batch){String input=c.type()+" "+c.text(),key=VectorCache.key(modelDigest,input);keys.add(key);inputs.add(input);if(!fresh.containsKey(key)&&!old.containsKey(key))missing.putIfAbsent(key,input);}
    if(!missing.isEmpty()){
     long t=System.nanoTime();Span span=traces.child(root,"rag.embed.batch");boolean success=false;
     try{var v=model.embed(new ArrayList<>(missing.values()),false);int k=0;for(String key:missing.keySet())fresh.put(key,v.get(k++));success=true;}finally{traces.finish(span,"index_embedding",System.nanoTime()-t,success);}
     synchronized(this){embedded+=missing.size();}
    }
    for(int j=0;j<batch.size();j++){String key=keys.get(j);float[] v=fresh.get(key);if(v==null){v=old.get(key);fresh.put(key,v);}if(v==null)throw new IOException("Missing embedding");if(dimension==0)dimension=v.length;if(v.length!=dimension)throw new IOException("Embedding dimension changed; clear vector cache and retry.");items.add(new Item(batch.get(j),v));}
    synchronized(this){done=items.size();reused=done-embedded;}
   }
   long t=System.nanoTime();Span save=traces.child(root,"rag.cache.save");boolean saved=false;
   try{VectorCache.save(modelDigest,fresh);saved=true;}catch(IOException e){synchronized(this){warning="Index ready, but persistent cache could not be saved.";}}finally{traces.finish(save,"cache_save",System.nanoTime()-t,saved);}
   boolean stale;try{stale=docs.revision(id)!=rev;}catch(Exception e){stale=true;}
   synchronized(this){index=List.copyOf(items);digest=modelDigest;state=stale?"STALE":"READY";}
   meters.counter("docnexus.rag.index.chunks","kind","reused").increment(reused);meters.counter("docnexus.rag.index.chunks","kind","embedded").increment(embedded);
   meters.counter("docnexus.rag.index.jobs","outcome","success").increment();ok=true;
  }catch(Exception e){synchronized(this){state="FAILED";error=Objects.toString(e.getMessage(),"Indexing failed.");}meters.counter("docnexus.rag.index.jobs","outcome","error").increment();}
  finally{long elapsed=System.nanoTime()-start;synchronized(this){indexMs=elapsed/1_000_000;}meters.timer("docnexus.rag.index.duration").record(elapsed,TimeUnit.NANOSECONDS);traces.finish(root,"index_total",elapsed,ok);}
 }
 static double similarity(float[] a,float[] b){if(a.length!=b.length)return -1;double sum=0;for(int i=0;i<a.length;i++)sum+=a[i]*b[i];return sum;}
 static List<Hit> retrieve(List<Item> corpus,float[] q){
  var sorted=corpus.stream().sorted(Comparator.comparingDouble((Item i)->similarity(i.vector(),q)).reversed()).toList();
  List<Hit> hits=new ArrayList<>();Map<Long,Integer> counts=new HashMap<>();
  for(var i:sorted){double score=similarity(i.vector(),q);if(score<0.25)break;if(counts.getOrDefault(i.c().id(),0)>=2)continue;var c=i.c();hits.add(new Hit(hits.size()+1,c.id(),c.name(),c.type(),c.text(),score));counts.merge(c.id(),1,Integer::sum);if(hits.size()==4)break;}return hits;
 }
 public Map<String,Object> ask(String id,String question)throws IOException{return answer(id,question,null,null);}
 public Map<String,Object> stream(String id,String question,Consumer<List<Hit>> sources,Consumer<String> delta)throws IOException{return answer(id,question,sources,delta);}
 private Map<String,Object> answer(String id,String question,Consumer<List<Hit>> sources,Consumer<String> delta)throws IOException{
  if(question==null||question.isBlank()||question.length()>1000)throw new IllegalArgumentException("Enter a question of 1–1000 characters.");
  docs.ragSources(id);List<Item> snapshot;String expectedDigest;synchronized(this){if(!scan.equals(id)||!state.equals("READY")||docs.revision(id)!=revision)throw new IllegalStateException("Build / refresh the local search index first.");if(asking)throw new IllegalStateException("Another question is running.");asking=true;snapshot=index;expectedDigest=digest;}
  long start=System.nanoTime();Span root=traces.root("rag.question");boolean ok=false;Map<String,Long> stages=new LinkedHashMap<>();
  try{
   float[] q;long t=System.nanoTime();Span embedding=traces.child(root,"rag.embed.query");boolean success=false;
   try{if(!expectedDigest.equals(model.embeddingDigest()))throw new IOException("Embedding model changed; rebuild the index.");q=model.embed(List.of(question),true).get(0);success=true;}finally{long elapsed=System.nanoTime()-t;stages.put("queryEmbeddingMs",elapsed/1000000);traces.finish(embedding,"query_embedding",elapsed,success);}
   t=System.nanoTime();Span retrieval=traces.child(root,"rag.retrieve");success=false;List<Hit> hits;
   try{hits=retrieve(snapshot,q);success=true;}finally{long elapsed=System.nanoTime()-t;stages.put("retrievalMs",elapsed/1000000);traces.finish(retrieval,"retrieval",elapsed,success);}
   if(sources!=null)sources.accept(hits);
   Map<String,Object> r=new LinkedHashMap<>();
   if(hits.isEmpty()){String no="No sufficiently relevant document excerpts were found. Try adding document type, year or name.";if(delta!=null)delta.accept(no);r.put("answer",no);r.put("tokensPerSecond",0);}
   else{
    var context=new StringBuilder();for(var h:hits)context.append("[").append(h.number()).append("] ").append(h.documentType()).append("\n").append(h.excerpt()).append("\n\n");
    t=System.nanoTime();Span generation=traces.child(root,"rag.generate");success=false;long generationStart=t;long[] first={-1};
    try{r.putAll(delta==null?model.chat(question,context.toString()):model.chatStream(question,context.toString(),piece->{if(first[0]<0)first[0]=(System.nanoTime()-generationStart)/1_000_000;delta.accept(piece);}));success=true;}finally{long elapsed=System.nanoTime()-t;stages.put("generationMs",elapsed/1000000);if(first[0]>=0)stages.put("firstTokenMs",first[0]);traces.finish(generation,"generation",elapsed,success);}
   }
   r.put("sources",hits);r.put("model",LocalModel.CHAT);r.put("latencyMs",(System.nanoTime()-start)/1000000);r.put("stages",stages);r.put("traceId",root.getSpanContext().getTraceId());meters.counter("docnexus.rag.questions","outcome","success").increment();ok=true;return r;
  }catch(IOException|RuntimeException e){meters.counter("docnexus.rag.questions","outcome","error").increment();throw e;}finally{long elapsed=System.nanoTime()-start;meters.timer("docnexus.rag.question.duration").record(elapsed,TimeUnit.NANOSECONDS);traces.finish(root,"question_total",elapsed,ok);synchronized(this){asking=false;}}
 }
 public void close(){worker.shutdownNow();}
}

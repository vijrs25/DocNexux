package io.docnexus;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.springframework.stereotype.Service;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

@Service public class DocumentAnalysis implements AutoCloseable{
 static final List<String> CATEGORIES=List.of("Identity","Education","Banking","Medical","Employment","Legal","Insurance","Invoices","Travel","Technical files","Needs review");
 static final List<String> PRIORITIES=List.of("High","Normal","Low","Review");
 private final FileEngine engine;private final ObjectMapper json;private final io.micrometer.core.instrument.MeterRegistry meters;private long revision;
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"docnexus-documents");t.setDaemon(true);return t;});
 private final Path ai=Path.of("ai").toAbsolutePath().normalize();
 private final ObjectNode catalog;
 private static final List<String> META=List.of("owner","authority","year","issueDate","expiryDate","documentNumber","percentage","marks");
 private final LinkedHashMap<Long,ObjectNode> documents=new LinkedHashMap<>();
 private String scan="",state="IDLE",error="";private volatile Process process;private volatile boolean cancel;
 private ObjectNode progress,corrections;private Path correctionFile;
 public DocumentAnalysis(FileEngine engine,ObjectMapper json,io.micrometer.core.instrument.MeterRegistry meters){this.engine=engine;this.json=json;this.meters=meters;
  try{catalog=(ObjectNode)json.readTree(ai.resolve("document_types.json").toFile());}catch(IOException e){throw new IllegalStateException("Document type catalog missing.",e);}
 }
 private Path python(){String p=System.getenv("DOCNEXUS_PYTHON");return p!=null?Path.of(p):ai.resolve(".venv").resolve(System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"Scripts/python.exe":"bin/python");}
 private boolean ready(){return Files.isRegularFile(python())&&Files.isRegularFile(ai.resolve("document_service.py"))&&(System.getenv("DOCNEXUS_PYTHON")!=null||Files.isRegularFile(ai.resolve(".ready")));}
 public synchronized boolean running(){return state.equals("ANALYZING");}
 public synchronized ObjectNode status(String id){
  engine.status(id);ObjectNode o=json.createObjectNode().put("ready",ready()).put("state",scan.equals(id)?state:"IDLE");
  if(scan.equals(id)){o.put("error",error);if(progress!=null)o.set("progress",progress.deepCopy());ObjectNode cats=o.putObject("categories"),pri=o.putObject("priorities");for(String c:CATEGORIES)cats.put(c,0);for(String p:PRIORITIES)pri.put(p,0);
   for(ObjectNode d:documents.values()){String c=d.path("category").asText("Needs review"),p=d.path("priority").asText("Review");cats.put(c,cats.path(c).asInt()+1);pri.put(p,pri.path(p).asInt()+1);}o.put("count",documents.size());
   ObjectNode owners=o.putObject("owners"),types=o.putObject("types");ObjectNode expiry=o.putObject("expiry").put("expired",0).put("upcoming",0);
   for(ObjectNode d:documents.values()){String owner=owner(d),t=d.path("documentType").asText("Unknown document");owners.put(owner,owners.path(owner).asInt()+1);types.put(t,types.path(t).asInt()+1);String due=due(d);if(!due.equals("none"))expiry.put(due,expiry.path(due).asInt()+1);}
   o.set("typeCatalog",catalog.deepCopy());}
  return o;
 }
 public synchronized ObjectNode start(String id,boolean images,boolean technical,int pageLimit)throws IOException{
  if(running())throw new IllegalStateException("Document analysis already running.");
  var copy=engine.copyStatus(id);if(copy!=null&&copy.state().equals("COPYING"))throw new IllegalStateException("Wait for copy to finish.");
  if(!ready())throw new IllegalArgumentException("Run SETUP-AI.cmd first.");
  var entries=engine.documentEntries(id,images,technical);if(entries.isEmpty())throw new IllegalArgumentException("No supported documents in this scan.");
  if(entries.stream().filter(e->e.kind()!=FileEngine.Kind.OTHER).count()>2000||entries.size()>12000)throw new IllegalArgumentException("Maximum 2,000 PDFs/images and 12,000 total entries per document job. Choose a smaller folder or disable images/technical files.");
  if(pageLimit<1||pageLimit>20)throw new IllegalArgumentException("Choose 1–20 pages per PDF.");
  Path data=ai.resolve("data");Files.createDirectories(data);String root=engine.status(id).root();
  correctionFile=data.resolve("document-feedback-"+hash(root)+".json");
  corrections=Files.exists(correctionFile)?(ObjectNode)json.readTree(correctionFile.toFile()):json.createObjectNode();
  Path manifest=Files.createTempFile("docnexus-doc-",".json");
  try{json.writeValue(manifest.toFile(),Map.of("root",engine.status(id).root(),"entries",entries,"pageLimit",pageLimit,"cache",data.resolve("documents.sqlite3").toString()));}catch(Exception e){Files.deleteIfExists(manifest);throw e;}
  revision++;scan=id;state="ANALYZING";error="";cancel=false;documents.clear();progress=json.createObjectNode().put("done",0).put("total",entries.size()).put("cacheHits",0).put("errors",0).put("current","Starting local service");
  worker.submit(()->run(manifest));return status(id);
 }
 private void stopProcess(){Process p=process;if(p!=null){p.descendants().forEach(ProcessHandle::destroyForcibly);p.destroyForcibly();}}
 private void run(Path manifest){
  long jobStart=System.nanoTime();String outcome="FAILED";
  try{
   String token=UUID.randomUUID().toString()+UUID.randomUUID();var pb=new ProcessBuilder(python().toString(),ai.resolve("document_service.py").toString(),"--manifest",manifest.toString());
   pb.environment().put("DOCNEXUS_JOB_TOKEN",token);pb.environment().put("PYTHONUTF8","1");pb.redirectError(ProcessBuilder.Redirect.DISCARD);
   Process p=pb.start();process=p;if(cancel){stopProcess();throw new IOException("Cancelled");}
   int port;
   try(var reader=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
    while(!reader.ready()&&p.isAlive()&&!cancel&&System.nanoTime()<deadline)Thread.sleep(100);
    if(!reader.ready())throw new IOException("Local FastAPI service failed to start. Rerun SETUP-AI.cmd.");
    port=json.readTree(reader.readLine()).path("port").asInt();if(port<1||port>65535)throw new IOException("Invalid local service port.");
    HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).proxy(ProxySelectorNoProxy.INSTANCE).build();
    URI uri=URI.create("http://127.0.0.1:"+port);
    boolean connected=false;
    for(int i=0;i<30&&!cancel;i++){try{var h=client.send(HttpRequest.newBuilder(uri.resolve("/health")).header("X-DocNexus-Job",token).timeout(Duration.ofSeconds(3)).build(),HttpResponse.BodyHandlers.discarding());if(h.statusCode()==200){connected=true;break;}}catch(IOException ignored){}Thread.sleep(100);}
    if(!connected)throw new IOException("Document service is unavailable.");
    var response=client.send(HttpRequest.newBuilder(uri.resolve("/analyze")).header("X-DocNexus-Job",token).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofInputStream());
    if(response.statusCode()!=200)throw new IOException("Local document service HTTP "+response.statusCode());
    try(var stream=new BufferedReader(new InputStreamReader(response.body(),StandardCharsets.UTF_8))){
     String line;while(!cancel&&(line=stream.readLine())!=null){
      var n=json.readTree(line);synchronized(this){switch(n.path("type").asText()){
       case "document"->{var d=(ObjectNode)n.path("document");long entry=d.path("id").asLong();var rule=corrections.path(key(scan,entry));if(CATEGORIES.contains(rule.path("category").asText())&&PRIORITIES.contains(rule.path("priority").asText())){
           d.put("category",rule.path("category").asText()).put("priority",rule.path("priority").asText()).put("evidence","Manually reviewed");
           if(validType(d.path("category").asText(),rule.path("documentType").asText()))d.put("documentType",rule.path("documentType").asText()).put("typeEvidence","Manually reviewed");
           else if(!validType(d.path("category").asText(),d.path("documentType").asText()))d.put("documentType",defaultType(d.path("category").asText())).put("typeEvidence","Subtype not established");
           if(rule.path("metadata").isObject())d.set("metadata",rule.path("metadata").deepCopy());
           d.put("suggestedName",suggestion(d));
       }documents.put(entry,d);}
       case "progress"->progress=(ObjectNode)n;
       case "complete"->{progress=(ObjectNode)n;outcome="COMPLETE";meters.counter("docnexus.documents.processed").increment(n.path("done").asLong());meters.counter("docnexus.documents.cache.hits").increment(n.path("cacheHits").asLong());meters.counter("docnexus.documents.errors").increment(n.path("errors").asLong());}
       case "fatal"->{error=n.path("error").asText();outcome="FAILED";}
       default->{}
      }}
     }
    }
   }
   synchronized(this){if(cancel)outcome="CANCELLED";else if(!outcome.equals("COMPLETE")&&error.isEmpty())error="Document service stopped unexpectedly."; }
  }catch(Exception e){synchronized(this){outcome=cancel?"CANCELLED":"FAILED";error=cancel?"":Objects.toString(e.getMessage(),"Document analysis failed.");}}
  finally{meters.timer("docnexus.documents.job.duration").record(System.nanoTime()-jobStart,TimeUnit.NANOSECONDS);stopProcess();process=null;try{Files.deleteIfExists(manifest);}catch(IOException ignored){}synchronized(this){state=cancel?"CANCELLED":outcome;}}
 }
 // Never use a system HTTP proxy for private looping service traffic.
 private static final class ProxySelectorNoProxy extends java.net.ProxySelector {
  static final ProxySelectorNoProxy INSTANCE=new ProxySelectorNoProxy();
  public List<java.net.Proxy> select(URI uri){return List.of(java.net.Proxy.NO_PROXY);}
  public void connectFailed(URI uri,java.net.SocketAddress sa,IOException ex){}
 }
 public synchronized ObjectNode cancel(String id){engine.status(id);if(scan.equals(id)&&running()){cancel=true;stopProcess();}return status(id);}
 private void validate(String id){engine.status(id);if(!scan.equals(id))throw new IllegalArgumentException("Analyze this folder first.");}
 private boolean validType(String category,String type){for(JsonNode v:catalog.path(category))if(v.asText().equals(type))return true;return false;}
 private String defaultType(String category){var a=catalog.path(category);return a.isArray()&&!a.isEmpty()?a.get(a.size()-1).asText():"Unknown document";}
 private String owner(ObjectNode d){String o=d.path("metadata").path("owner").asText("").strip();return o.isEmpty()?"Unassigned":o;}
 private String due(ObjectNode d){try{var expiry=java.time.LocalDate.parse(d.path("metadata").path("expiryDate").asText());var now=java.time.LocalDate.now();if(expiry.isBefore(now))return "expired";if(!expiry.isAfter(now.plusDays(90)))return "upcoming";}catch(Exception ignored){}return "none";}
 private String safeSegment(String value,String fallback){String s=value==null?"":value.replaceAll("[^\\p{L}\\p{N} _-]","_").strip();if(s.length()>70)s=s.substring(0,70).strip();if(s.isEmpty())s=fallback;return s;}
 private String suggestion(ObjectNode d){
  String type=d.path("documentType").asText("Unknown document"),name=d.path("name").asText();int dot=name.lastIndexOf('.');String ext=dot>0?name.substring(dot):"";
  String stem=dot>0?name.substring(0,dot):name;
  if(!type.equals("Unknown document")&&!type.equals("Technical file")&&!type.contains("unspecified")){
   String year=d.path("metadata").path("year").asText();stem=safeSegment(type,"Document").replace(' ','_')+(year.matches("(19|20)\\d{2}|2100")?"_"+year:"");
  }
  if(d.path("priority").asText().equals("Review")&&!stem.toLowerCase(Locale.ROOT).endsWith("_review"))stem+="_Review";
  return stem+ext;
 }
 private boolean matchesQuery(ObjectNode d,String query){
  if(query.isBlank())return true;
  String source=(d.path("text").asText()+" "+d.path("name").asText()+" "+d.path("relativePath").asText()+" "+d.path("category").asText()+" "+d.path("documentType").asText()+" "+d.path("metadata").toString()).toLowerCase(Locale.ROOT);
  if(source.contains(query))return true;
  Set<String> stop=Set.of("my","me","the","a","an","find","show","please","give","where","is","are","of","for","in","and","meri","mera","mere","mujhe","dikhao","dikhana","batao","ka","ki","ke","hai");
  String norm=query.replace("class xii","12th").replace("class x","10th").replace("mark sheet","marksheet");
  var terms=Arrays.stream(norm.split("[\\s,?]+")).filter(t->!t.isBlank()&&!stop.contains(t)).toList();
  return !terms.isEmpty()&&terms.stream().allMatch(source::contains);
 }
 private int rank(ObjectNode d){return switch(d.path("priority").asText()){case "High"->0;case "Review"->1;case "Normal"->2;default->3;};}
 public synchronized ObjectNode page(String id,String category,String priority,String q,String type,String ownerFilter,String expiryFilter,int offset,int limit){
  validate(id);String needle=q==null?"":q.strip().toLowerCase(Locale.ROOT);limit=Math.max(1,Math.min(100,limit));offset=Math.max(0,offset);
  var rows=documents.values().stream().filter(d->category.equals("All")||d.path("category").asText().equals(category)).filter(d->priority.equals("All")||d.path("priority").asText().equals(priority)).filter(d->type.equals("All")||d.path("documentType").asText().equals(type)).filter(d->ownerFilter.equals("All")||owner(d).equalsIgnoreCase(ownerFilter)).filter(d->expiryFilter.equals("All")||due(d).equals(expiryFilter)).filter(d->matchesQuery(d,needle)).sorted(Comparator.comparingInt(this::rank).thenComparing(d->d.path("name").asText().toLowerCase(Locale.ROOT))).toList();
  ArrayNode out=json.createArrayNode();for(var d:rows.subList(Math.min(offset,rows.size()),Math.min(Math.min(offset,rows.size())+limit,rows.size()))){var c=d.deepCopy();String text=c.remove("text").asText();c.put("snippet",d.path("category").asText().equals("Identity")?"Sensitive document — open Review to inspect extracted text.":text.substring(0,Math.min(text.length(),300)));c.put("expiryStatus",due(d));c.put("owner",owner(d));out.add(c);}
  return json.createObjectNode().put("offset",offset).put("total",rows.size()).put("limit",limit).set("items",out);
 }
 public synchronized long revision(String id){validate(id);return revision;}
 public synchronized List<RagService.Source> ragSources(String id){
  validate(id);if(!state.equals("COMPLETE"))throw new IllegalStateException("Complete document analysis first.");
  return documents.values().stream().filter(d->!d.path("category").asText().equals("Technical files")&&!d.path("text").asText().isBlank()).map(d->new RagService.Source(d.path("id").asLong(),d.path("name").asText(),d.path("documentType").asText(),d.path("text").asText())).toList();
 }
 public synchronized ObjectNode detail(String id,long entry){validate(id);var d=documents.get(entry);if(d==null)throw new IllegalArgumentException("Document not found.");var copy=d.deepCopy();copy.put("expiryStatus",due(d));copy.put("owner",owner(d));return copy;}
 private static String hash(String v){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(v.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private String key(String id,long entry){var e=engine.entry(id,entry);return hash(e.relativePath()+"|"+e.bytes()+"|"+e.modified());}
 private void persist()throws IOException{Path temp=Files.createTempFile(correctionFile.getParent(),"doc-feedback-",".tmp");try{json.writeValue(temp.toFile(),corrections);try{Files.move(temp,correctionFile,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,correctionFile,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}}
 public synchronized ObjectNode edit(String id,long entry,String category,String priority,String type,Map<String,String> metadata)throws IOException{
  validate(id);if(running())throw new IllegalStateException("Wait for analysis to finish.");if(!CATEGORIES.contains(category)||!PRIORITIES.contains(priority))throw new IllegalArgumentException("Invalid classification.");
  var d=documents.get(entry);if(d==null)throw new IllegalArgumentException("Document not found.");
  if(type==null||type.isBlank())type=validType(category,d.path("documentType").asText())?d.path("documentType").asText():defaultType(category);
  if(!validType(category,type))throw new IllegalArgumentException("Document type does not belong to category.");
  ObjectNode m=d.path("metadata").isObject()?(ObjectNode)d.path("metadata").deepCopy():json.createObjectNode();
  if(metadata!=null)for(var e:metadata.entrySet()){
   if(!META.contains(e.getKey())||e.getKey().equals("documentNumber"))continue;
   String value=Objects.toString(e.getValue(),"").strip();if(value.length()>100)throw new IllegalArgumentException("Metadata field is too long.");
   if(!value.isEmpty()&&Set.of("issueDate","expiryDate").contains(e.getKey()))try{java.time.LocalDate.parse(value);}catch(Exception ex){throw new IllegalArgumentException("Enter a valid ISO date (YYYY-MM-DD).");}
   if(!value.isEmpty()&&e.getKey().equals("year")&&!value.matches("(19|20)\\d{2}|2100"))throw new IllegalArgumentException("Enter a four-digit year between 1900 and 2100.");
   if(!value.isEmpty()&&e.getKey().equals("percentage"))try{double v=Double.parseDouble(value);if(!Double.isFinite(v)||v<0||v>100)throw new Exception();}catch(Exception ex){throw new IllegalArgumentException("Percentage must be 0–100.");}
   m.put(e.getKey(),value);
  }
  ObjectNode rule=json.createObjectNode().put("category",category).put("priority",priority).put("documentType",type);rule.set("metadata",m);
  corrections.set(key(id,entry),rule);persist();revision++;
  d.put("category",category).put("priority",priority).put("documentType",type).put("evidence","Manually reviewed").put("typeEvidence","Manually reviewed");d.set("metadata",m);d.put("suggestedName",suggestion(d));return status(id);
 }
 public synchronized FileEngine.CopyStatus copy(String id,String dest,List<Long> selected,String priority,boolean byOwner,boolean rename,String typeFilter)throws IOException{
  validate(id);if(running())throw new IllegalStateException("Wait for analysis to finish.");if(!priority.equals("All")&&!PRIORITIES.contains(priority))throw new IllegalArgumentException("Invalid priority.");
  Set<Long> ids=selected==null?Set.of():new HashSet<>(selected);Map<Long,String> groups=new HashMap<>(),names=new HashMap<>();
  for(var d:documents.values()){
   long n=d.path("id").asLong();String p=d.path("priority").asText(),c=d.path("category").asText(),type=d.path("documentType").asText(defaultType(c));
   if((ids.isEmpty()||ids.contains(n))&&(priority.equals("All")||priority.equals(p))&&(typeFilter==null||typeFilter.equals("All")||typeFilter.equals(type))&&PRIORITIES.contains(p)&&CATEGORIES.contains(c)){
    String folder="Documents/"+(byOwner?"Person-"+safeSegment(owner(d),"Unassigned")+"/":"")+c+"/"+safeSegment(type,"Unknown document");groups.put(n,folder);
    if(rename||p.equals("Review")){
     String original=d.path("name").asText(),suggested=rename?suggestion(d):original;
     int dot=suggested.lastIndexOf('.');String ext=dot>0?suggested.substring(dot):"";String stem=dot>0?suggested.substring(0,dot):suggested;
     stem=safeSegment(stem,"Document");
     if(p.equals("Review")&&!stem.toLowerCase(Locale.ROOT).endsWith("_review"))stem+="_Review";
     if(stem.matches("(?i)CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]"))stem="Document-"+stem;
     names.put(n,stem+ext);
    }
   }
  }
  if(groups.isEmpty())throw new IllegalArgumentException("No matching documents to copy.");
  return engine.startClassifiedCopy(id,dest,groups,names);
 }
 public void close(){cancel=true;stopProcess();worker.shutdownNow();}
}

package io.docnexus;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.stereotype.Service;

@Service
public class ImageAnalysis implements AutoCloseable {
 private final FileEngine engine; private final ObjectMapper json;
 private final ExecutorService executor=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"docnexus-ai");t.setDaemon(true);return t;});
 private final Path ai=Path.of("ai").toAbsolutePath().normalize();
 private String scanId="",state="IDLE",error=""; private volatile Process process;private volatile boolean cancel;
 private ObjectNode progress,result,feedback; private Path feedbackFile;
 public ImageAnalysis(FileEngine engine,ObjectMapper json){this.engine=engine;this.json=json;}
 private Path python(){String configured=System.getenv("DOCNEXUS_PYTHON");if(configured!=null)return Path.of(configured);return ai.resolve(".venv").resolve(System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"Scripts/python.exe":"bin/python");}
 private boolean ready(){return Files.isRegularFile(python())&&Files.isRegularFile(ai.resolve("analyzer.py"))&&(System.getenv("DOCNEXUS_PYTHON")!=null||Files.isRegularFile(ai.resolve(".ready")));}
 public synchronized boolean running(){return state.equals("ANALYZING");}
 public synchronized ObjectNode status(String id){engine.status(id);ObjectNode out=json.createObjectNode();out.put("ready",ready());out.put("state",scanId.equals(id)?state:"IDLE");if(scanId.equals(id)){out.put("error",error);if(progress!=null)out.set("progress",progress.deepCopy());if(result!=null)out.set("result",result.deepCopy());}return out;}
 public synchronized ObjectNode start(String id,boolean faces,boolean gpu) throws IOException {
  if(running())throw new IllegalStateException("Analysis is already running.");
  var copy=engine.copyStatus(id);if(copy!=null&&copy.state().equals("COPYING"))throw new IllegalStateException("Wait for copying to finish.");
  if(!ready())throw new IllegalArgumentException("Run SETUP-AI.cmd once to install the Python image engine.");
  var entries=engine.imageEntries(id);if(entries.isEmpty())throw new IllegalArgumentException("No images in this scan.");
  if(entries.size()>10000)throw new IllegalArgumentException("DocNexus supports analysis of up to 10,000 images per folder. Choose a smaller folder.");
  var root=engine.status(id).root();Path manifest=Files.createTempFile("docnexus-ai-",".json");
  try{
   Path data=ai.resolve("data");Files.createDirectories(data);
   String key=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(root.getBytes(StandardCharsets.UTF_8)));
   feedbackFile=data.resolve("feedback-"+key+".json");
   feedback=Files.exists(feedbackFile)?(ObjectNode)json.readTree(feedbackFile.toFile()):json.createObjectNode();
   json.writeValue(manifest.toFile(),Map.of("root",root,"entries",entries,"faces",faces,"gpu",gpu,"feedback",feedback,"cache",data.resolve("faces.sqlite3").toString()));
  }catch(java.security.NoSuchAlgorithmException ex){Files.deleteIfExists(manifest);throw new IOException(ex);}catch(Exception ex){Files.deleteIfExists(manifest);throw ex;}
  scanId=id;state="ANALYZING";error="";result=null;cancel=false;progress=json.createObjectNode().put("done",0).put("total",entries.size()).put("provider","Starting").put("current","").put("errors",0);
  executor.submit(()->run(manifest));return status(id);
 }
 private void run(Path manifest){
  try{
   ProcessBuilder pb=new ProcessBuilder(python().toString(),ai.resolve("analyzer.py").toString(),"--manifest",manifest.toString());
   pb.environment().put("PYTHONUTF8","1");pb.redirectErrorStream(true);Process p=pb.start();process=p;if(cancel)p.destroyForcibly();
   String last="";
   try(BufferedReader reader=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){
    String line;while((line=reader.readLine())!=null){if(cancel)break;try{JsonNode n=json.readTree(line);if(n==null||!n.isObject())continue;switch(n.path("type").asText()){
     case "progress"->{synchronized(this){progress=(ObjectNode)n;}}
     case "result"->{synchronized(this){result=(ObjectNode)n;}}
     case "fatal"->{synchronized(this){error=n.path("error").asText();}}
     default->{}
    }}catch(Exception e){last=line.length()>300?line.substring(0,300):line;}}
   }
   int exit=p.waitFor();synchronized(this){state=cancel?"CANCELLED":exit==0&&result!=null?"COMPLETE":"FAILED";if(state.equals("FAILED")&&error.isEmpty())error="AI worker stopped. "+last;}
  }catch(Exception e){synchronized(this){state=cancel?"CANCELLED":"FAILED";error=Objects.toString(e.getMessage(),"Worker failed.");}}
  finally{process=null;try{Files.deleteIfExists(manifest);}catch(IOException ignored){}}
 }
 public synchronized ObjectNode cancel(String id){engine.status(id);if(running()&&scanId.equals(id)){cancel=true;Process p=process;if(p!=null)p.destroyForcibly();}return status(id);}
 private ObjectNode group(String id,String groupId){engine.status(id);if(!scanId.equals(id)||!state.equals("COMPLETE")||result==null)throw new IllegalStateException("Finish analysis first.");
  for(String kind:List.of("people","exact","similar"))for(JsonNode n:result.path(kind))if(n.path("id").asText().equals(groupId))return(ObjectNode)n;
  throw new IllegalArgumentException("Group not found.");
 }
 private void saveFeedback()throws IOException{
  Path temp=Files.createTempFile(feedbackFile.getParent(),"feedback-",".tmp");
  try{json.writeValue(temp.toFile(),feedback);try{Files.move(temp,feedbackFile,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(temp,feedbackFile,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(temp);}
 }
 private boolean person(ObjectNode g){return g.path("id").asText().startsWith("Person-");}
 private String tag(ObjectNode g){String t=g.path("tag").asText("");if(t.isEmpty()||t.equals("null")){t=UUID.randomUUID().toString();g.put("tag",t);}return t;}
 private void pin(ObjectNode g){
  String t=tag(g),label=g.path("label").asText();
  g.path("faceKeys").fields().forEachRemaining(e->e.getValue().forEach(k->feedback.set(k.asText(),json.createObjectNode().put("tag",t).put("label",label))));
 }
 private ArrayNode people(){return (ArrayNode)result.get("people");}
 public synchronized ObjectNode rename(String id,String groupId,String label)throws IOException{if(label==null||label.strip().isEmpty()||label.length()>60)throw new IllegalArgumentException("Enter a name up to 60 characters.");var g=group(id,groupId);g.put("label",label.strip());if(person(g)){pin(g);saveFeedback();}return status(id);}
 public synchronized ObjectNode remove(String id,String groupId,long entry)throws IOException{var g=group(id,groupId);if(person(g))return split(id,groupId,List.of(entry),"Review face");ArrayNode a=(ArrayNode)g.get("entries");for(int i=a.size()-1;i>=0;i--)if(a.get(i).asLong()==entry)a.remove(i);return status(id);}
 public synchronized ObjectNode merge(String id,String targetId,String sourceId)throws IOException{
  var t=group(id,targetId);var s=group(id,sourceId);if(t==s||!person(t)||!person(s))throw new IllegalArgumentException("Select two different people groups.");
  Set<Long> ids=new TreeSet<>();t.path("entries").forEach(n->ids.add(n.asLong()));s.path("entries").forEach(n->ids.add(n.asLong()));
  ObjectNode keys=(ObjectNode)t.get("faceKeys");s.path("faceKeys").fields().forEachRemaining(e->{ArrayNode a=keys.withArray(e.getKey());e.getValue().forEach(k->{boolean found=false;for(JsonNode v:a)if(v.equals(k)){found=true;break;}if(!found)a.add(k);});});
  ArrayNode entries=json.createArrayNode();ids.forEach(entries::add);t.set("entries",entries);t.put("review",ids.size()==1);
  if(t.path("cover").asText("").isEmpty()){t.set("cover",s.path("cover"));t.set("coverEntry",s.path("coverEntry"));}
  pin(t);saveFeedback();for(int i=people().size()-1;i>=0;i--)if(people().get(i)==s)people().remove(i);return status(id);
 }
 public synchronized ObjectNode split(String id,String groupId,List<Long> selected,String label)throws IOException{
  var g=group(id,groupId);if(!person(g)||selected==null||selected.isEmpty())throw new IllegalArgumentException("Choose photos from a people group.");
  if(label==null||label.isBlank()||label.length()>60)throw new IllegalArgumentException("Enter a name up to 60 characters.");
  var keys=(ObjectNode)g.get("faceKeys");Set<Long> chosen=new LinkedHashSet<>(selected);ArrayNode old=json.createArrayNode(),moved=json.createArrayNode();ObjectNode newKeys=json.createObjectNode();
  for(JsonNode e:g.path("entries")){long n=e.asLong();if(chosen.contains(n)){moved.add(n);JsonNode k=keys.remove(Long.toString(n));if(k!=null)newKeys.set(Long.toString(n),k);}else old.add(n);}
  if(moved.isEmpty())throw new IllegalArgumentException("No matching photos in group.");
  var ng=json.createObjectNode().put("id","Person-"+UUID.randomUUID()).put("label",label.strip()).put("review",moved.size()==1).put("cover","");ng.set("entries",moved);ng.set("faceKeys",newKeys);
  if(chosen.contains(g.path("coverEntry").asLong(-1))){ng.set("cover",g.path("cover"));ng.set("coverEntry",g.path("coverEntry"));g.put("cover","");g.remove("coverEntry");}
  g.set("entries",old);g.put("review",old.size()==1);pin(g);pin(ng);saveFeedback();people().add(ng);
  if(old.isEmpty())for(int i=people().size()-1;i>=0;i--)if(people().get(i)==g)people().remove(i);
  return status(id);
 }
 public synchronized FileEngine.CopyStatus copyGroup(String id,String groupId,String dest)throws IOException{var g=group(id,groupId);List<Long> ids=new ArrayList<>();g.path("entries").forEach(n->ids.add(n.asLong()));return engine.startGroupCopy(id,dest,ids,g.path("label").asText(),groupId.startsWith("Person-")?"People":groupId.startsWith("Exact-")?"Exact duplicates":"Similar images");}
 public void close(){cancel=true;Process p=process;if(p!=null)p.destroyForcibly();executor.shutdownNow();}
}

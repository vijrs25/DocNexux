package io.docnexus;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.PreDestroy;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
@RestController @RequestMapping("/api/automation")
public class AutomationController {
 private final ObjectMapper json; private final FileEngine files; private final DocumentAnalysis docs; private final ImageAnalysis images;
 private final Path store=Path.of("ai/data/automation.json"); private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile String state="IDLE", message="", scan=""; private volatile boolean cancel; private ArrayNode reminders; private final Object lock=new Object();
 public AutomationController(ObjectMapper j,FileEngine f,DocumentAnalysis d,ImageAnalysis i)throws Exception{json=j;files=f;docs=d;images=i;reminders=Files.exists(store)?(ArrayNode)j.readTree(store.toFile()):j.createArrayNode();}
 record Job(String path,boolean images,int pages){}
 @PostMapping("/start") public synchronized Object start(@RequestBody Job job){if(state.equals("RUNNING")||docs.running()||images.running())throw new IllegalStateException("Another job is running");if(job.pages()<1||job.pages()>20)throw new IllegalArgumentException("Pages must be 1–20");state="RUNNING";cancel=false;message="Queued";scan="";worker.submit(()->run(job));return status();}
 private void run(Job job){try{message="Scanning";scan=files.start(job.path()).id();while(files.status(scan).state().equals("SCANNING")){if(cancel)files.cancel(scan);Thread.sleep(500);}if(cancel)throw new InterruptedException();if(!files.status(scan).state().equals("COMPLETE")||files.status(scan).truncated())throw new Exception("Scan incomplete");message="Analyzing documents";docs.start(scan,job.images(),false,job.pages());while(docs.running()){if(cancel)docs.cancel(scan);Thread.sleep(500);}if(cancel)throw new InterruptedException();if(!docs.status(scan).path("state").asText().equals("COMPLETE"))throw new Exception("Document analysis did not complete");message="Saving expiry reminders";capture(scan);message="Completed; review before copying";state="COMPLETE";}catch(Exception e){message=cancel?"Cancelled":Objects.toString(e.getMessage(),"Job failed");state=cancel?"CANCELLED":"FAILED";}}
 @PostMapping("/capture/{id}") public Object capture(@PathVariable("id") String id)throws Exception{if(!docs.status(id).path("state").asText().equals("COMPLETE"))throw new IllegalStateException("Complete analysis first");String root=files.status(id).root();ArrayNode fresh=json.createArrayNode();for(int offset=0;;offset+=100){var page=docs.page(id,"All","All","","All","All","All",offset,100);for(var row:page.path("items")){String date=row.path("metadata").path("expiryDate").asText();try{LocalDate.parse(date);}catch(Exception e){continue;}fresh.addObject().put("root",root).put("file",row.path("relativePath").asText()).put("type",row.path("documentType").asText()).put("date",date);}if(offset+100>=page.path("total").asInt())break;}synchronized(lock){ArrayNode next=json.createArrayNode();for(var r:reminders)if(!r.path("root").asText().equals(root))next.add(r);next.addAll(fresh);Files.createDirectories(store.getParent());Path tmp=Files.createTempFile(store.getParent(),"automation-",".tmp");json.writeValue(tmp.toFile(),next);Files.move(tmp,store,StandardCopyOption.REPLACE_EXISTING);reminders=next;}return status();}
 @GetMapping public Object status(){var result=json.createObjectNode().put("state",state).put("message",message).put("scan",scan);ArrayNode due=result.putArray("reminders");synchronized(lock){for(var r:reminders){long days=java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(),LocalDate.parse(r.path("date").asText()));if(days<=90){var copy=(ObjectNode)r.deepCopy();copy.put("days",days);due.add(copy);}}}return result;}
 @PostMapping("/cancel") public Object cancel(){cancel=true;return status();}
 @PreDestroy public void close(){cancel=true;worker.shutdownNow();}
}

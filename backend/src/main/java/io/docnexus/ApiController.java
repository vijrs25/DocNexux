package io.docnexus;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.util.*;
import javax.swing.*;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api")
public class ApiController {
 private final FileEngine engine; private final ImageAnalysis analysis; private final DocumentAnalysis documents;
 public ApiController(FileEngine engine,ImageAnalysis analysis,DocumentAnalysis documents){this.engine=engine;this.analysis=analysis;this.documents=documents;}
 record Folder(String path){}
 record CopyRequest(String destination,List<Long> selected,boolean allSupported){}
 @GetMapping("/health") public Map<String,String> health(){return Map.of("status","UP","version","6.0.0");}
 @PostMapping("/choose-folder") public Map<String,String> choose() throws Exception{
   if(System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")){
     String script="Add-Type -AssemblyName System.Windows.Forms; [Console]::OutputEncoding=[Text.Encoding]::UTF8; $d=New-Object System.Windows.Forms.FolderBrowserDialog; $d.Description='Choose a DocNexus folder'; $d.ShowNewFolderButton=$true; if($d.ShowDialog() -eq 'OK'){[Console]::WriteLine($d.SelectedPath)}";
     Process p=new ProcessBuilder("powershell.exe","-NoProfile","-STA","-Command",script).redirectErrorStream(true).start();
     String path=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).strip();
     if(p.waitFor()!=0)throw new IllegalArgumentException("Windows folder chooser unavailable. Paste the path manually.");
     return Map.of("path",path);
   }
   if(GraphicsEnvironment.isHeadless())throw new IllegalArgumentException("Native folder chooser unavailable. Enter the folder path manually.");
   final String[] selected={""};
   SwingUtilities.invokeAndWait(()->{JFileChooser chooser=new JFileChooser();chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);chooser.setAcceptAllFileFilterUsed(false);chooser.setDialogTitle("DocNexus — Select folder");JDialog dialog= new JDialog((java.awt.Frame)null);dialog.setAlwaysOnTop(true);try{if(chooser.showOpenDialog(dialog)==JFileChooser.APPROVE_OPTION)selected[0]=chooser.getSelectedFile().getAbsolutePath();}finally{dialog.dispose();}});
   return Map.of("path",selected[0]);
 }
 @PostMapping("/scans") public FileEngine.Status start(@RequestBody Folder folder)throws IOException{if(analysis.running()||documents.running())throw new IllegalStateException("Cancel analysis first.");return engine.start(folder.path());}
 @GetMapping("/scans/{id}") public FileEngine.Status status(@PathVariable("id") String id){return engine.status(id);}
 @PostMapping("/scans/{id}/cancel") public FileEngine.Status cancel(@PathVariable("id") String id){return engine.cancel(id);}
 @GetMapping("/scans/{id}/files") public FileEngine.Page files(@PathVariable("id") String id,@RequestParam(name="kind",defaultValue="ALL") String kind,@RequestParam(name="q",defaultValue="") String q,@RequestParam(name="offset",defaultValue="0") int offset,@RequestParam(name="limit",defaultValue="60") int limit){return engine.page(id,kind,q,offset,limit);}
 @GetMapping("/scans/{id}/files/{fileId}/preview") public ResponseEntity<FileSystemResource> preview(@PathVariable("id") String id,@PathVariable("fileId") long fileId)throws IOException{var p=engine.preview(id,fileId);return ResponseEntity.ok().contentType(MediaType.parseMediaType(p.mime())).header("Content-Disposition","inline").body(new FileSystemResource(p.path()));}
 @PostMapping("/scans/{id}/copy") public FileEngine.CopyStatus startCopy(@PathVariable("id") String id,@RequestBody CopyRequest req)throws IOException{if(analysis.running()||documents.running())throw new IllegalStateException("Wait for analysis first.");return engine.startCopy(id,req.destination(),req.selected(),req.allSupported());}
 @GetMapping("/scans/{id}/copy") public ResponseEntity<FileEngine.CopyStatus> copy(@PathVariable("id") String id){var c=engine.copyStatus(id);return c==null?ResponseEntity.noContent().build():ResponseEntity.ok(c);}
 @PostMapping("/scans/{id}/copy/cancel") public FileEngine.CopyStatus cancelCopy(@PathVariable("id") String id){return engine.cancelCopy(id);}
 record AnalysisRequest(boolean faces,boolean gpu){}
 record RenameRequest(String label){}
 record RemoveRequest(long entryId){}
 record MergeRequest(String sourceId){}
 record SplitRequest(List<Long> entries,String label){}
 @GetMapping("/scans/{id}/analysis") public Object analysisStatus(@PathVariable("id") String id){return analysis.status(id);}
 @PostMapping("/scans/{id}/analysis") public Object startAnalysis(@PathVariable("id") String id,@RequestBody AnalysisRequest req)throws IOException{if(documents.running())throw new IllegalStateException("Wait for document analysis first.");return analysis.start(id,req.faces(),req.gpu());}
 @PostMapping("/scans/{id}/analysis/cancel") public Object stopAnalysis(@PathVariable("id") String id){return analysis.cancel(id);}
 @PostMapping("/scans/{id}/analysis/groups/{group}/rename") public Object rename(@PathVariable("id") String id,@PathVariable("group") String group,@RequestBody RenameRequest req)throws IOException{return analysis.rename(id,group,req.label());}
 @PostMapping("/scans/{id}/analysis/groups/{group}/remove") public Object remove(@PathVariable("id") String id,@PathVariable("group") String group,@RequestBody RemoveRequest req)throws IOException{return analysis.remove(id,group,req.entryId());}
 @PostMapping("/scans/{id}/analysis/groups/{group}/merge") public Object merge(@PathVariable("id") String id,@PathVariable("group") String group,@RequestBody MergeRequest req)throws IOException{return analysis.merge(id,group,req.sourceId());}
 @PostMapping("/scans/{id}/analysis/groups/{group}/split") public Object split(@PathVariable("id") String id,@PathVariable("group") String group,@RequestBody SplitRequest req)throws IOException{return analysis.split(id,group,req.entries(),req.label());}
 @PostMapping("/scans/{id}/analysis/groups/{group}/copy") public Object copyGroup(@PathVariable("id") String id,@PathVariable("group") String group,@RequestBody CopyRequest req)throws IOException{if(documents.running())throw new IllegalStateException("Wait for document analysis first.");return analysis.copyGroup(id,group,req.destination());}
 record DocumentRequest(boolean images,boolean technical,int pageLimit){}
 record DocumentEdit(String category,String priority,String documentType,Map<String,String> metadata){}
 record DocumentCopy(String destination,List<Long> selected,String priority,boolean byOwner,boolean rename,String type){}
 @GetMapping("/scans/{id}/documents") public Object documentStatus(@PathVariable("id") String id){return documents.status(id);}
 @PostMapping("/scans/{id}/documents") public Object documentStart(@PathVariable("id") String id,@RequestBody DocumentRequest req)throws IOException{if(analysis.running())throw new IllegalStateException("Wait for face analysis first.");return documents.start(id,req.images(),req.technical(),req.pageLimit());}
 @PostMapping("/scans/{id}/documents/cancel") public Object documentCancel(@PathVariable("id") String id){return documents.cancel(id);}
 @GetMapping("/scans/{id}/documents/results") public Object documentPage(@PathVariable("id") String id,@RequestParam(name="category",defaultValue="All") String category,@RequestParam(name="priority",defaultValue="All") String priority,@RequestParam(name="q",defaultValue="") String q,@RequestParam(name="type",defaultValue="All") String type,@RequestParam(name="owner",defaultValue="All") String owner,@RequestParam(name="expiry",defaultValue="All") String expiry,@RequestParam(name="offset",defaultValue="0") int offset,@RequestParam(name="limit",defaultValue="40") int limit){return documents.page(id,category,priority,q,type,owner,expiry,offset,limit);}
 @GetMapping("/scans/{id}/documents/results/{entry}") public Object documentDetail(@PathVariable("id") String id,@PathVariable("entry") long entry){return documents.detail(id,entry);}
 @PostMapping("/scans/{id}/documents/results/{entry}") public Object documentEdit(@PathVariable("id") String id,@PathVariable("entry") long entry,@RequestBody DocumentEdit req)throws IOException{return documents.edit(id,entry,req.category(),req.priority(),req.documentType(),req.metadata());}
 @PostMapping("/scans/{id}/documents/copy") public Object documentCopy(@PathVariable("id") String id,@RequestBody DocumentCopy req)throws IOException{if(analysis.running())throw new IllegalStateException("Wait for face analysis first.");return documents.copy(id,req.destination(),req.selected(),req.priority(),req.byOwner(),req.rename(),req.type());}
 @GetMapping("/scans/{id}/files/{entry}/metadata") public FileEngine.Entry metadata(@PathVariable("id") String id,@PathVariable("entry") long entry){return engine.entry(id,entry);}
 @GetMapping("/scans/{id}/files/{entry}/thumbnail") public ResponseEntity<byte[]> thumbnail(@PathVariable("id") String id,@PathVariable("entry") long entry)throws IOException{return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(engine.thumbnail(id,entry));}
 @ExceptionHandler({IllegalArgumentException.class,IOException.class}) public ResponseEntity<Map<String,String>> bad(Exception e){return ResponseEntity.badRequest().body(Map.of("error",Objects.toString(e.getMessage(),"Operation failed")));}
 @ExceptionHandler(IllegalStateException.class) public ResponseEntity<Map<String,String>> conflict(Exception e){return ResponseEntity.status(409).body(Map.of("error",Objects.toString(e.getMessage(),"Operation in progress")));}
}

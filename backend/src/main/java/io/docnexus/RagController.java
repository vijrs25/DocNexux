package io.docnexus;
import java.io.IOException;
import java.io.UncheckedIOException;
import jakarta.servlet.http.HttpServletResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
@RestController @RequestMapping("/api/scans/{id}/rag")
public class RagController {
 private final RagService rag;private final ObjectMapper json;
 public RagController(RagService rag,ObjectMapper json){this.rag=rag;this.json=json;}
 record Question(String question){}
 @GetMapping public Object status(@PathVariable("id") String id){return rag.status(id);}
 @PostMapping("/index") public Object index(@PathVariable("id") String id){return rag.build(id);}
 @PostMapping("/ask") public Object ask(@PathVariable("id") String id,@RequestBody Question req)throws IOException{return rag.ask(id,req.question());}
 @PostMapping(value="/ask-stream",produces="application/x-ndjson")
 public void stream(@PathVariable("id") String id,@RequestBody Question req,HttpServletResponse res)throws IOException{
  res.setContentType("application/x-ndjson");res.setCharacterEncoding("UTF-8");res.setHeader("Cache-Control","no-store");
  var out=res.getOutputStream();java.util.function.Consumer<Map<String,Object>> emit=m->{try{out.write(json.writeValueAsBytes(m));out.write('\n');out.flush();res.flushBuffer();}catch(IOException e){throw new UncheckedIOException(e);}};
  try{var result=rag.stream(id,req.question(),hits->emit.accept(Map.of("type","sources","sources",hits)),text->emit.accept(Map.of("type","delta","text",text)));emit.accept(Map.of("type","done","result",result));}
  catch(UncheckedIOException e){throw e.getCause();}
  catch(Exception e){emit.accept(Map.of("type","error","error",e instanceof IllegalArgumentException||e instanceof IllegalStateException||e instanceof IOException?Objects.toString(e.getMessage(),"AI operation failed."):"AI operation failed."));}
 }
 @ExceptionHandler({IllegalArgumentException.class,IOException.class,IllegalStateException.class}) ResponseEntity<Map<String,String>> error(Exception e){return ResponseEntity.badRequest().body(Map.of("error",Objects.toString(e.getMessage(),"AI operation failed.")));}
}

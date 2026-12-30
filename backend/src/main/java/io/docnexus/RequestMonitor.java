package io.docnexus;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.stereotype.Component;
import org.springframework.core.annotation.Order;
import org.slf4j.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.lang.management.ManagementFactory;

@Component @Order(20)
public class RequestMonitor extends OncePerRequestFilter {
 record Event(String time,String requestId,String method,String path,int status,long durationMs){}
 static final class Stats {long count,errors,total,max; void add(int status,long ms){count++;if(status>=400)errors++;total+=ms;max=Math.max(max,ms);}}
 private final Map<String,Stats> routes=new TreeMap<>(); private final ArrayDeque<Event> recent=new ArrayDeque<>();
 private final Logger log=LoggerFactory.getLogger("docnexus.requests"); private final ObjectMapper json;
 private final boolean loki= "1".equals(System.getenv("DOCNEXUS_LOKI"));
 private final ThreadPoolExecutor sender=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(200),r->{Thread t=new Thread(r,"docnexus-loki");t.setDaemon(true);return t;},new ThreadPoolExecutor.DiscardPolicy());
 private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).proxy(new ProxySelector(){public List<Proxy> select(URI u){return List.of(Proxy.NO_PROXY);}public void connectFailed(URI u,SocketAddress a,IOException e){}}).build();
 public RequestMonitor(ObjectMapper json){this.json=json;}
 @Override protected boolean shouldNotFilter(HttpServletRequest req){return !req.getRequestURI().startsWith("/api/")||req.getRequestURI().equals("/api/monitoring");}
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String id=UUID.randomUUID().toString();res.setHeader("X-Request-ID",id);long start=System.nanoTime();
  boolean failed=false;
  try{chain.doFilter(req,res);}catch(IOException|ServletException|RuntimeException e){failed=true;throw e;}finally{
   Object pattern=req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);String path=pattern==null?"/unmatched":pattern.toString();
   String method=Set.of("GET","POST","PUT","DELETE","PATCH","OPTIONS","HEAD").contains(req.getMethod())?req.getMethod():"OTHER";
   var event=new Event(Instant.now().toString(),id,method,path,failed?500:res.getStatus(),(System.nanoTime()-start)/1000000);
   record(event);
  }
 }
 private void record(Event e){
  synchronized(this){routes.computeIfAbsent(e.method()+" "+e.path(),k->new Stats()).add(e.status(),e.durationMs());recent.addFirst(e);while(recent.size()>100)recent.removeLast();}
  try{String line=json.writeValueAsString(e);log.info(line);if(loki)sender.execute(()->push(line));}catch(Exception ignored){}
 }
 private void push(String line){try{String ts=Long.toString(Instant.now().toEpochMilli()*1000000L);String body=json.writeValueAsString(Map.of("streams",List.of(Map.of("stream",Map.of("app","docnexus","service","spring-boot"),"values",List.of(List.of(ts,line))))));var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:3100/loki/api/v1/push")).timeout(Duration.ofSeconds(3)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();client.send(req,HttpResponse.BodyHandlers.discarding());}catch(Exception ignored){}}
 public synchronized Map<String,Object> snapshot(){
  long total=0,errors=0,ms=0;List<Map<String,Object>> rows=new ArrayList<>();
  for(var e:routes.entrySet()){Stats s=e.getValue();total+=s.count;errors+=s.errors;ms+=s.total;rows.add(Map.of("route",e.getKey(),"requests",s.count,"errors",s.errors,"avgMs",s.count==0?0.0:(double)s.total/s.count,"maxMs",s.max));}
  rows.sort(Comparator.comparingLong((Map<String,Object> m)->((Number)m.get("requests")).longValue()).reversed());
  var mem=ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();var os=ManagementFactory.getOperatingSystemMXBean();double cpu=-1,system=-1;long ram=-1,free=-1;
  if(os instanceof com.sun.management.OperatingSystemMXBean ext){cpu=ext.getProcessCpuLoad();system=ext.getCpuLoad();ram=ext.getTotalMemorySize();free=ext.getFreeMemorySize();}
  return Map.ofEntries(Map.entry("requests",total),Map.entry("errors",errors),Map.entry("avgMs",total==0?0.0:(double)ms/total),Map.entry("heapUsed",mem.getUsed()),Map.entry("heapMax",mem.getMax()),Map.entry("processCpu",cpu),Map.entry("systemCpu",system),Map.entry("ramTotal",ram),Map.entry("ramFree",free),Map.entry("uptimeMs",ManagementFactory.getRuntimeMXBean().getUptime()),Map.entry("lokiEnabled",loki),Map.entry("routes",rows),Map.entry("recent",List.copyOf(recent)));
 }
 @jakarta.annotation.PreDestroy public void close(){sender.shutdownNow();}
}

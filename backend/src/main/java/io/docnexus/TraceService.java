package io.docnexus;
import io.opentelemetry.api.trace.*;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.*;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.common.CompletableResultCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.net.*;
import java.net.http.*;
import java.io.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Service;

@Service public class TraceService implements AutoCloseable {
 private final SdkTracerProvider provider; private final Tracer tracer;private final MeterRegistry meters;
 private final boolean enabled="1".equals(System.getenv("DOCNEXUS_TEMPO"));
 public TraceService(ObjectMapper json,MeterRegistry meters){
  this.meters=meters;var builder=SdkTracerProvider.builder();
  if(enabled)builder.addSpanProcessor(BatchSpanProcessor.builder(new LocalExporter(json,meters)).setMaxQueueSize(512).setMaxExportBatchSize(64).setScheduleDelay(Duration.ofSeconds(1)).build());
  provider=builder.build();tracer=provider.get("docnexus-rag","5.1");
 }
 Span root(String name){return tracer.spanBuilder(name).setNoParent().startSpan();}
 Span child(Span parent,String name){return tracer.spanBuilder(name).setParent(Context.root().with(parent)).startSpan();}
 void finish(Span span,String stage,long nanos,boolean success){if(!success)span.setStatus(StatusCode.ERROR);span.end();meters.timer("docnexus.stage.duration","stage",stage,"outcome",success?"success":"error").record(nanos,TimeUnit.NANOSECONDS);}
 boolean enabled(){return enabled;}
 public void close(){provider.close();}
 private static class LocalExporter implements SpanExporter{
  private final ObjectMapper json;private final MeterRegistry meters;
  private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).proxy(new ProxySelector(){public List<Proxy> select(URI u){return List.of(Proxy.NO_PROXY);}public void connectFailed(URI u,SocketAddress a,IOException e){}}).build();
  LocalExporter(ObjectMapper json,MeterRegistry meters){this.json=json;this.meters=meters;}
  public CompletableResultCode export(Collection<SpanData> spans){
   try{
    List<Map<String,Object>> items=new ArrayList<>();
    for(var s:spans){Map<String,Object> span=new LinkedHashMap<>();span.put("traceId",s.getTraceId());span.put("spanId",s.getSpanId());if(s.getParentSpanContext().isValid())span.put("parentSpanId",s.getParentSpanId());span.put("name",s.getName());span.put("kind",1);span.put("startTimeUnixNano",Long.toString(s.getStartEpochNanos()));span.put("endTimeUnixNano",Long.toString(s.getEndEpochNanos()));span.put("status",Map.of("code",s.getStatus().getStatusCode()==StatusCode.ERROR?2:0));items.add(span);}
    String body=json.writeValueAsString(Map.of("resourceSpans",List.of(Map.of("resource",Map.of("attributes",List.of(Map.of("key","service.name","value",Map.of("stringValue","docnexus")))),"scopeSpans",List.of(Map.of("scope",Map.of("name","docnexus-rag"),"spans",items))))));
    var request=HttpRequest.newBuilder(URI.create("http://127.0.0.1:4318/v1/traces")).timeout(Duration.ofSeconds(4)).header("Content-Type","application/json").POST(HttpRequest.BodyPublishers.ofString(body)).build();
    var r=http.send(request,HttpResponse.BodyHandlers.discarding());boolean ok=r.statusCode()>=200&&r.statusCode()<300;meters.counter("docnexus.trace.export","outcome",ok?"success":"error").increment();return ok?CompletableResultCode.ofSuccess():CompletableResultCode.ofFailure();
   }catch(Exception e){meters.counter("docnexus.trace.export","outcome","error").increment();return CompletableResultCode.ofFailure();}
  }
  public CompletableResultCode flush(){return CompletableResultCode.ofSuccess();}
  public CompletableResultCode shutdown(){return CompletableResultCode.ofSuccess();}
 }
}

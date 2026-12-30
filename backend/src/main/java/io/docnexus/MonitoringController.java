package io.docnexus;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController public class MonitoringController {
 private final RequestMonitor monitor;private final GpuMonitor gpu;private final TraceService traces;
 public MonitoringController(RequestMonitor monitor,GpuMonitor gpu,TraceService traces){this.monitor=monitor;this.gpu=gpu;this.traces=traces;}
 @GetMapping("/api/monitoring") public Object metrics(){var m=new LinkedHashMap<String,Object>(monitor.snapshot());m.put("gpu",gpu.snapshot());m.put("tempoEnabled",traces.enabled());return m;}
}

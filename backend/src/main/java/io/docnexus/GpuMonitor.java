package io.docnexus;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import io.micrometer.core.instrument.*;
import org.springframework.stereotype.Service;
@Service public class GpuMonitor implements AutoCloseable{
 record Gpu(String name,double utilization,double memoryUsedMiB,double memoryTotalMiB,double temperatureC){}
 private volatile Gpu gpu;private volatile String status="Waiting for NVIDIA sample";
 private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"docnexus-gpu-monitor");t.setDaemon(true);return t;});
 public GpuMonitor(MeterRegistry registry){
  Gauge.builder("docnexus.gpu.utilization",this,g->g.gpu==null?Double.NaN:g.gpu.utilization()).register(registry);
  Gauge.builder("docnexus.gpu.memory.used.mib",this,g->g.gpu==null?Double.NaN:g.gpu.memoryUsedMiB()).register(registry);
  Gauge.builder("docnexus.gpu.memory.total.mib",this,g->g.gpu==null?Double.NaN:g.gpu.memoryTotalMiB()).register(registry);
  Gauge.builder("docnexus.gpu.temperature.celsius",this,g->g.gpu==null?Double.NaN:g.gpu.temperatureC()).register(registry);
  worker.scheduleWithFixedDelay(this::sample,0,5,TimeUnit.SECONDS);
 }
 private void sample(){Process p=null;try{
  p=new ProcessBuilder("nvidia-smi","--query-gpu=name,utilization.gpu,memory.used,memory.total,temperature.gpu","--format=csv,noheader,nounits").redirectErrorStream(true).start();
  if(!p.waitFor(3,TimeUnit.SECONDS)||p.exitValue()!=0)throw new IOException("nvidia-smi unavailable");
  String line=new String(p.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().findFirst().orElse("");String[] a=line.split(",",-1);if(a.length!=5)throw new IOException("Invalid GPU sample");
  gpu=new Gpu(a[0].strip(),Double.parseDouble(a[1].strip()),Double.parseDouble(a[2].strip()),Double.parseDouble(a[3].strip()),Double.parseDouble(a[4].strip()));status="Available (first NVIDIA GPU)";
 }catch(Exception e){gpu=null;status="NVIDIA metrics unavailable (check nvidia-smi and GPU driver)";}finally{if(p!=null&&p.isAlive())p.destroyForcibly();}}
 public Map<String,Object> snapshot(){Gpu g=gpu;return g==null?Map.of("available",false,"status",status):Map.of("available",true,"status",status,"name",g.name(),"utilization",g.utilization(),"memoryUsedMiB",g.memoryUsedMiB(),"memoryTotalMiB",g.memoryTotalMiB(),"temperatureC",g.temperatureC());}
 public void close(){worker.shutdownNow();}
}

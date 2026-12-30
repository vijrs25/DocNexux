package io.docnexus;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

final class VectorCache {
 private static final Path FILE=Path.of("ai","data","rag-vectors-v1.bin");
 static String key(String modelDigest,String input){
  try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(("docnexus-v1\n"+modelDigest+"\nsearch_document: "+input).getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}
 }
 static Map<String,float[]> load(String digest){
  if(!Files.isRegularFile(FILE))return Map.of();
  try{if(Files.size(FILE)>85_000_000L)return Map.of();try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(FILE)))){
   if(in.readInt()!=0x444E5631||!digest.equals(in.readUTF()))return Map.of();
   int count=in.readInt();if(count<0||count>2400)return Map.of();Map<String,float[]> cache=new HashMap<>();int dim=0;
   for(int i=0;i<count;i++){String key=in.readUTF();int n=in.readInt();if(!key.matches("[a-f0-9]{64}")||n<1||n>8192||(dim!=0&&dim!=n))return Map.of();dim=n;float[] v=new float[n];double norm=0;for(int j=0;j<n;j++){v[j]=in.readFloat();if(!Float.isFinite(v[j]))return Map.of();norm+=v[j]*v[j];}if(norm<0.95||norm>1.05)return Map.of();cache.put(key,v);}
   if(in.read()!=-1)return Map.of();return cache;
  }}catch(IOException|RuntimeException e){return Map.of();}
 }
 static void save(String digest,Map<String,float[]> cache)throws IOException{
  Files.createDirectories(FILE.getParent());Path temp=Files.createTempFile(FILE.getParent(),"rag-vectors-",".tmp");
  try{try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
   out.writeInt(0x444E5631);out.writeUTF(digest);out.writeInt(cache.size());
   for(var e:cache.entrySet()){out.writeUTF(e.getKey());out.writeInt(e.getValue().length);for(float v:e.getValue())out.writeFloat(v);}
  }try{Files.move(temp,FILE,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException e){Files.move(temp,FILE,StandardCopyOption.REPLACE_EXISTING);}}
  finally{Files.deleteIfExists(temp);}
 }
}

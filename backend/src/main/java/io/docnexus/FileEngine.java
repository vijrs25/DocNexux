package io.docnexus;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/** Dependency-free file engine. Never deletes, moves or replaces user files. */
public final class FileEngine implements AutoCloseable {
    public enum Kind { PDF, IMAGE, OTHER }
    public record Entry(long id, String name, String relativePath, Kind kind, long bytes, long modified) {}
    public record Status(String id, String root, String state, long discovered, long pdfs, long images,
                         long others, long bytes, long errors, boolean truncated, String current, List<String> notes) {}
    public record Page(List<Entry> items, int total, int offset, int limit) {}
    public record CopyStatus(String state, String destination, int total, int copied, int skipped, int failed,
                             long bytes, String current, List<String> notes) {}
    private static final Set<String> IMAGES = Set.of("jpg","jpeg","png","gif","webp","bmp","tif","tiff","heic","heif","avif","ico","raw","dng","cr2","nef","arw","svg");
    private static final int MAX_FILES=100_000, MAX_NOTES=100;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"docnexus-file-worker");t.setDaemon(true);return t;});
    private Job job;
    private Copy copy;
    private static final class Job {
        final String id=UUID.randomUUID().toString(); final Path root; final AtomicBoolean cancel=new AtomicBoolean();
        final List<Entry> entries=new ArrayList<>(); final List<String> notes=new ArrayList<>();
        String state="SCANNING", current=""; long pdfs,images,others,bytes,errors; boolean truncated;
        Job(Path root){this.root=root;}
        synchronized void note(String s){if(notes.size()<MAX_NOTES)notes.add(s);}
        synchronized Status snapshot(){return new Status(id,root.toString(),state,entries.size(),pdfs,images,others,bytes,errors,truncated,current,List.copyOf(notes));}
    }
    private static final class Copy {
        final Path destination; final int total; final List<String> notes=new ArrayList<>(); final AtomicBoolean cancel=new AtomicBoolean();
        String state="COPYING", current=""; int copied,skipped,failed; long bytes;
        Copy(Path p,int n){destination=p;total=n;}
        synchronized void note(String s){if(notes.size()<MAX_NOTES)notes.add(s);}
        synchronized CopyStatus snapshot(){return new CopyStatus(state,destination.toString(),total,copied,skipped,failed,bytes,current,List.copyOf(notes));}
    }
    public static Kind classify(String name){String ext=extension(name);return ext.equals("pdf")?Kind.PDF:IMAGES.contains(ext)?Kind.IMAGE:Kind.OTHER;}
    public static String extension(String name){int dot=name.lastIndexOf('.');return dot<0?"":name.substring(dot+1).toLowerCase(Locale.ROOT);}
    public synchronized Status start(String input) throws IOException {
        if(job!=null && job.snapshot().state().equals("SCANNING"))throw new IllegalStateException("A scan is already running.");
        if(copy!=null && copy.snapshot().state().equals("COPYING"))throw new IllegalStateException("A copy is already running.");
        Path root=existingDirectory(input);job=new Job(root);copy=null;Job active=job;worker.submit(()->scan(active));return active.snapshot();
    }
    private static Path existingDirectory(String path) throws IOException {
        if(path==null||path.isBlank())throw new IllegalArgumentException("Enter an existing folder path.");
        Path p=Path.of(path.strip());if(!p.isAbsolute())throw new IllegalArgumentException("Use an absolute folder path.");
        Path real=p.toRealPath();if(!Files.isDirectory(real)||!Files.isReadable(real))throw new IllegalArgumentException("Folder is not readable.");return real;
    }
    private void scan(Job j){
        try {
            Files.walkFileTree(j.root,EnumSet.noneOf(FileVisitOption.class),Integer.MAX_VALUE,new SimpleFileVisitor<Path>(){
                @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes a){
                    if(j.cancel.get())return FileVisitResult.TERMINATE;
                    if(!dir.equals(j.root)){
                        try{if(Files.isSymbolicLink(dir)||!dir.toRealPath().equals(dir)||dir.getFileName().toString().startsWith("DocNexus-Organized-"))return FileVisitResult.SKIP_SUBTREE;}
                        catch(IOException ex){error(j,dir,ex);return FileVisitResult.SKIP_SUBTREE;}
                    }
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path p,BasicFileAttributes a){
                    if(j.cancel.get())return FileVisitResult.TERMINATE;
                    if(!a.isRegularFile()||Files.isSymbolicLink(p))return FileVisitResult.CONTINUE;
                    synchronized(j){
                        if(j.entries.size()>=MAX_FILES){j.truncated=true;return FileVisitResult.TERMINATE;}
                        String rel=j.root.relativize(p).toString(), name=p.getFileName().toString();Kind kind=classify(name);
                        j.entries.add(new Entry(j.entries.size()+1L,name,rel,kind,a.size(),a.lastModifiedTime().toMillis()));
                        j.current=rel;j.bytes+=a.size();switch(kind){case PDF->j.pdfs++;case IMAGE->j.images++;case OTHER->j.others++;}
                    }
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFileFailed(Path p,IOException ex){error(j,p,ex);return j.cancel.get()?FileVisitResult.TERMINATE:FileVisitResult.CONTINUE;}
            });
            synchronized(j){j.state=j.cancel.get()?"CANCELLED":"COMPLETE";j.current="";if(j.truncated)j.note("Scan stopped at 100,000 files; scan smaller folders for a complete result.");}
        }catch(Exception ex){synchronized(j){j.state="FAILED";j.errors++;j.note(ex.toString());}}
    }
    private static void error(Job j,Path p,Exception e){synchronized(j){j.errors++;j.note(p+" — "+e.getMessage());}}
    private synchronized Job require(String id){if(job==null||!job.id.equals(id))throw new IllegalArgumentException("Scan not found. Start a new scan.");return job;}
    public Status status(String id){return require(id).snapshot();}
    public Status cancel(String id){Job j=require(id);j.cancel.set(true);return j.snapshot();}
    private static boolean matches(Entry e,String kind,String q){return ("ALL".equals(kind)||e.kind().name().equals(kind))&&e.relativePath().toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));}
    public Page page(String id,String kind,String q,int offset,int limit){
        Job j=require(id);int l=Math.min(200,Math.max(1,limit)),o=Math.max(0,offset);
        synchronized(j){List<Entry> all=j.entries.stream().filter(e->matches(e,kind,q)).collect(Collectors.toList());int start=Math.min(o,all.size());return new Page(List.copyOf(all.subList(start,Math.min(start+l,all.size()))),all.size(),o,l);}
    }
    private static Path resolveChecked(Job j,Entry e) throws IOException{
        Path p=j.root.resolve(e.relativePath()).normalize();if(!p.startsWith(j.root)||Files.isSymbolicLink(p)||!p.toRealPath().equals(p)||!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))throw new IOException("Source moved or is a link.");
        if(Files.size(p)!=e.bytes()||Files.getLastModifiedTime(p).toMillis()!=e.modified())throw new IOException("Source changed since scan. Rescan first.");
        return p;
    }
    public List<Entry> imageEntries(String id) {
        Job j=require(id);
        if(!Set.of("COMPLETE","CANCELLED").contains(j.snapshot().state()))throw new IllegalStateException("Complete or cancel the inventory scan first.");
        synchronized(j){return j.entries.stream().filter(e->e.kind()==Kind.IMAGE).toList();}
    }
    public List<Entry> documentEntries(String id,boolean images,boolean technical){
        Job j=require(id);
        if(!Set.of("COMPLETE","CANCELLED").contains(j.snapshot().state()))throw new IllegalStateException("Complete the inventory scan first.");
        Set<String> extensions=Set.of("xml","sh","bat","cmd","ps1","json","yml","yaml","properties","log","java","py","js","ts","css","html","ini","sql","conf");
        synchronized(j){return j.entries.stream().filter(e->e.kind()==Kind.PDF||(images&&e.kind()==Kind.IMAGE)||(technical&&e.kind()==Kind.OTHER&&extensions.contains(extension(e.name())))).toList();}
    }
    public synchronized CopyStatus startClassifiedCopy(String id,String dest,Map<Long,String> categories)throws IOException{
        return startClassifiedCopy(id,dest,categories,Map.of());
    }
    public synchronized CopyStatus startClassifiedCopy(String id,String dest,Map<Long,String> categories,Map<Long,String> names)throws IOException{
        return startCopyInternal(id,dest,new ArrayList<>(categories.keySet()),false,null,Map.copyOf(categories),Map.copyOf(names));
    }
    public Entry entry(String id,long entryId) {
        Job j=require(id); synchronized(j){if(entryId<1||entryId>j.entries.size())throw new IllegalArgumentException("Unknown file.");return j.entries.get((int)entryId-1);}
    }
    public byte[] thumbnail(String id,long entryId) throws IOException {
        Job j=require(id); Entry e=entry(id,entryId); if(e.kind()!=Kind.IMAGE||e.bytes()>64L*1024*1024)throw new IllegalArgumentException("Thumbnail unavailable.");
        try(var stream=javax.imageio.ImageIO.createImageInputStream(resolveChecked(j,e).toFile())){
            if(stream==null)throw new IOException("Thumbnail unavailable.");
            var readers=javax.imageio.ImageIO.getImageReaders(stream);if(!readers.hasNext())throw new IOException("Image format not supported by Java thumbnails.");
            var reader=readers.next();
            try {
                reader.setInput(stream,true,true);int w=reader.getWidth(0),h=reader.getHeight(0);
                if((long)w*h>100_000_000L)throw new IOException("Image too large to preview.");
                var param=reader.getDefaultReadParam();int factor=Math.max(1,Math.max(w,h)/360);param.setSourceSubsampling(factor,factor,0,0);
                var img=reader.read(0,param);double scale=Math.min(1,320.0/Math.max(img.getWidth(),img.getHeight()));
                var out=new java.awt.image.BufferedImage(Math.max(1,(int)(img.getWidth()*scale)),Math.max(1,(int)(img.getHeight()*scale)),java.awt.image.BufferedImage.TYPE_INT_RGB);
                var g=out.createGraphics();try{g.drawImage(img,0,0,out.getWidth(),out.getHeight(),null);}finally{g.dispose();}
                var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(out,"jpeg",bytes);return bytes.toByteArray();
            } finally {reader.dispose();}
        }
    }
    public record Preview(Path path,String mime) {}
    public Preview preview(String id,long entryId) throws IOException{
        Job j=require(id);Entry e; synchronized(j){if(entryId<1||entryId>j.entries.size())throw new IllegalArgumentException("Unknown file.");e=j.entries.get((int)entryId-1);}
        if(e.bytes()>32L*1024*1024)throw new IllegalArgumentException("Preview limit is 32 MB.");
        String mime=switch(extension(e.name())){case "pdf"->"application/pdf";case "jpg","jpeg"->"image/jpeg";case "png"->"image/png";case "gif"->"image/gif";case "webp"->"image/webp";case "bmp"->"image/bmp";case "avif"->"image/avif";default->throw new IllegalArgumentException("Browser preview is unavailable for this file type.");};
        return new Preview(resolveChecked(j,e),mime);
    }
    public synchronized CopyStatus startCopy(String id,String target,List<Long> selected,boolean allSupported) throws IOException{
        return startCopyInternal(id,target,selected,allSupported,null);
    }
    public synchronized CopyStatus startGroupCopy(String id,String target,List<Long> selected,String label,String category) throws IOException {
        String clean=label==null?"Group":label.replaceAll("[^\\p{L}\\p{N} _-]","_").strip();
        if(clean.isEmpty())clean="Group";if(clean.length()>60)clean=clean.substring(0,60);
        // Prefix avoids Windows reserved device names such as CON or AUX.
        return startCopyInternal(id,target,selected,false,category+"/Group-"+clean);
    }
    private CopyStatus startCopyInternal(String id,String target,List<Long> selected,boolean allSupported,String override) throws IOException {
        return startCopyInternal(id,target,selected,allSupported,override,Map.of(),Map.of());
    }
    private CopyStatus startCopyInternal(String id,String target,List<Long> selected,boolean allSupported,String override,Map<Long,String> categories,Map<Long,String> names) throws IOException {
        Job j=require(id);if(!j.snapshot().state().equals("COMPLETE")&&!j.snapshot().state().equals("CANCELLED"))throw new IllegalStateException("Wait for scan to stop.");
        if(copy!=null&&copy.snapshot().state().equals("COPYING"))throw new IllegalStateException("Copy already running.");
        Set<Long> ids=selected==null?Set.of():new HashSet<>(selected);
        List<Entry> todo; synchronized(j){todo=j.entries.stream().filter(e->allSupported?e.kind()!=Kind.OTHER:ids.contains(e.id())).toList();}
        if(todo.isEmpty())throw new IllegalArgumentException("Select at least one file.");
        Path parent=existingDirectory(target);Path out=Files.createDirectory(parent.resolve("DocNexus-Organized-"+UUID.randomUUID().toString().substring(0,8)));
        copy=new Copy(out,todo.size());Copy c=copy;worker.submit(()->copyFiles(j,c,todo,override,categories,names));return c.snapshot();
    }
    private void copyFiles(Job j,Copy c,List<Entry> todo,String override,Map<Long,String> categories,Map<Long,String> names){
        for(Entry e:todo){
            if(c.cancel.get())break;
            synchronized(c){c.current=e.relativePath();}
            try{
                Path source=resolveChecked(j,e);String category=categories.containsKey(e.id())?categories.get(e.id()):override!=null?override:switch(e.kind()){case PDF->"PDFs";case IMAGE->"Images";case OTHER->"Other";};
                // Classified documents are flattened into their type folders. Other copy modes retain relative paths.
                Path dest=c.destination.resolve(category).resolve(categories.containsKey(e.id())?e.name():e.relativePath()).normalize();
                if(categories.containsKey(e.id())||names.containsKey(e.id())){
                    String name=names.getOrDefault(e.id(),e.name());Path candidate=dest.resolveSibling(name);
                    int dot=name.lastIndexOf('.');String stem=dot>0?name.substring(0,dot):name,ext=dot>0?name.substring(dot):"";
                    int attempt=0;while(Files.exists(candidate,LinkOption.NOFOLLOW_LINKS)){
                        candidate=dest.resolveSibling(stem+"-"+e.id()+(attempt==0?"":"-"+attempt)+ext);attempt++;
                    }
                    dest=candidate.normalize();
                }
                if(!dest.startsWith(c.destination))throw new IOException("Unsafe destination.");
                Files.createDirectories(dest.getParent());
                if(!dest.getParent().toRealPath().equals(dest.getParent())||!dest.getParent().toRealPath().startsWith(c.destination))throw new IOException("Destination contains link.");
                Files.copy(source,dest); // No REPLACE_EXISTING. Originals never changed.
                synchronized(c){c.copied++;c.bytes+=e.bytes();}
            }catch(FileAlreadyExistsException ex){synchronized(c){c.skipped++;c.note("Already exists: "+e.relativePath());}}
            catch(Exception ex){synchronized(c){c.failed++;c.note(e.relativePath()+" — "+ex.getMessage());}}
        }
        synchronized(c){c.state=c.cancel.get()?"CANCELLED":c.failed>0?"COMPLETE_WITH_ERRORS":"COMPLETE";c.current="";}
    }
    public synchronized CopyStatus copyStatus(String id){require(id);return copy==null?null:copy.snapshot();}
    public synchronized CopyStatus cancelCopy(String id){require(id);if(copy==null)throw new IllegalArgumentException("No copy job.");copy.cancel.set(true);return copy.snapshot();}
    @Override public void close(){worker.shutdownNow();}
    // Standalone self-test, also usable without Spring dependencies.
    public static void main(String[] args)throws Exception{
        Path tmp=Files.createTempDirectory("docnexus-test-"), root=Files.createDirectory(tmp.resolve("source")), target=Files.createDirectory(tmp.resolve("target"));
        Files.createDirectories(root.resolve("nested")); Files.writeString(root.resolve("a.PDF"),"pdf sample");
        Files.writeString(root.resolve("nested/a.PDF"),"another");Files.writeString(root.resolve("nested/photo.JPG"),"photo");
        Files.writeString(root.resolve("note.txt"),"note");
        try(FileEngine f=new FileEngine()){
            String id=f.start(root.toString()).id();while(f.status(id).state().equals("SCANNING"))Thread.sleep(10);
            Status s=f.status(id);if(s.pdfs()!=2||s.images()!=1||s.others()!=1)throw new AssertionError(s);
            if(f.page(id,"PDF","nested",0,50).total()!=1)throw new AssertionError("Filter failed");
            CopyStatus c=f.startCopy(id,target.toString(),List.of(),true);while(f.copyStatus(id).state().equals("COPYING"))Thread.sleep(10);c=f.copyStatus(id);
            Path out=Path.of(c.destination());if(c.copied()!=3||!Files.exists(out.resolve("PDFs/nested/a.PDF"))||!Files.exists(out.resolve("Images/nested/photo.JPG"))||!Files.exists(root.resolve("a.PDF"))||Files.exists(out.resolve("Other")))throw new AssertionError(c);
            if(Files.mismatch(root.resolve("a.PDF"),out.resolve("PDFs/a.PDF"))!=-1L)throw new AssertionError("Copy mismatch");
            Files.writeString(root.resolve("a.PDF"),"changed document");
            c=f.startCopy(id,target.toString(),List.of(1L,2L,3L,4L),false);while(f.copyStatus(id).state().equals("COPYING"))Thread.sleep(10);if(f.copyStatus(id).failed()!=1)throw new AssertionError("Changed source was not rejected");
            System.out.println("PASS: recursive scan, classification, search, safe copy, duplicate names, originals preserved, changed source rejection.");
        }
    }
}

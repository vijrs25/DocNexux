package io.docnexus;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.text.PDFTextStripper;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Bounded, isolated PDFBox extraction/render helper for the local Python OCR service. */
public final class PdfContent {
 public static void main(String[] args) throws Exception {
  if(args.length!=4)throw new IllegalArgumentException("Requires PDF, temporary directory, page limit, OCR flag");
  Path file=Path.of(args[0]),temp=Path.of(args[1]);int limit=Math.max(1,Math.min(20,Integer.parseInt(args[2])));boolean raster=Boolean.parseBoolean(args[3]);
  var pages=new ArrayList<Map<String,Object>>();
  try(PDDocument pdf=Loader.loadPDF(file.toFile())){
   if(pdf.isEncrypted()&&!pdf.getCurrentAccessPermission().canExtractContent())throw new IOException("PDF does not allow content extraction.");
   PDFTextStripper stripper=new PDFTextStripper();stripper.setSortByPosition(true);
   PDFRenderer renderer=new PDFRenderer(pdf);renderer.setSubsamplingAllowed(true);
   for(int i=0;i<Math.min(pdf.getNumberOfPages(),limit);i++){
    stripper.setStartPage(i+1);stripper.setEndPage(i+1);String text=stripper.getText(pdf);
    if(text.length()>16000)text=text.substring(0,16000);
    String image="";boolean sparse=text.replaceAll("\\s","").length()<40;
    if(sparse&&raster){
     var box=pdf.getPage(i).getCropBox();float max=Math.max(box.getWidth(),box.getHeight());float scale=Math.min(2.8f,2000f/Math.max(1f,max));
     if(scale<=0||!Float.isFinite(scale))throw new IOException("Invalid PDF page size.");
     var out=renderer.renderImage(i,scale,ImageType.GRAY);
     Path png=temp.resolve("page-"+(i+1)+".png");ImageIO.write(out,"png",png.toFile());image=png.toString();
    }
    pages.add(Map.of("page",i+1,"text",text,"image",image,"sparse",sparse));
   }
   var result=Map.of("totalPages",pdf.getNumberOfPages(),"pages",pages);
   new ObjectMapper().writeValue(temp.resolve("result.json").toFile(),result);
  }
 }
}

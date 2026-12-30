package io.docnexus;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
@SpringBootApplication
public class DocNexusApplication {
 public static void main(String[] args){SpringApplication.run(DocNexusApplication.class,args);}
 @Bean(destroyMethod="close") FileEngine fileEngine(){return new FileEngine();}
}

package io.docnexus;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
@Component
public class LocalOnlyFilter extends OncePerRequestFilter {
 private static final Set<String> HOSTS=Set.of("localhost:8765","127.0.0.1:8765","localhost:4200","127.0.0.1:4200");
 private static final Set<String> ORIGINS=Set.of("http://localhost:8765","http://127.0.0.1:8765","http://localhost:4200","http://127.0.0.1:4200");
 @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)throws ServletException,IOException{
  String host=req.getHeader("Host"), origin=req.getHeader("Origin");
  if(host==null||!HOSTS.contains(host.toLowerCase(java.util.Locale.ROOT))|| (origin!=null&&!ORIGINS.contains(origin)) || (req.getRequestURI().startsWith("/api/")&&!"1".equals(req.getHeader("X-DocNexus")))){res.sendError(403);return;}
  res.setHeader("X-Content-Type-Options","nosniff");res.setHeader("Referrer-Policy","no-referrer");res.setHeader("X-Frame-Options","DENY");res.setHeader("Cache-Control","no-store");
  chain.doFilter(req,res);
 }
}

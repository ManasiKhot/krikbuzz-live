package in.krikbuzz;

import java.io.IOException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class Headers extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,
                                           FilterChain chain) throws IOException,ServletException {
        response.setHeader("X-Content-Type-Options","nosniff");
        response.setHeader("Referrer-Policy","same-origin");
        response.setHeader("Content-Security-Policy","default-src 'self'; connect-src 'self' ws: wss:; "
            +"object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
        if (request.getRequestURI().startsWith("/api/")) response.setHeader("Cache-Control","no-store");
        chain.doFilter(request,response);
    }
}

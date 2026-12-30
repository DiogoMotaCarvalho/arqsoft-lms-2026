package pt.psoft.g1.psoftg1.configuration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class DemoLiveRouteFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("live".equals(request.getHeader("X-LMS-Route"))) {
            response.sendError(HttpStatus.INTERNAL_SERVER_ERROR.value(), "demo: ci-fail-bluegreen");
        } else {
            chain.doFilter(request, response);
        }
    }
}

package by.ticketflow.ticket.common.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        boolean created = false;
        if (MDC.get("traceId") == null) {
            MDC.put("traceId", UUID.randomUUID().toString().replace("-", ""));
            created = true;
        }
        try {
            filterChain.doFilter(request, response);
        } finally {
            if (created) {
                MDC.remove("traceId");
            }
        }
    }
}

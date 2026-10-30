package by.ticketflow.ticket.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Component
public class ProblemFactory {

    public ProblemDetail create(
            HttpStatus status,
            String code,
            String title,
            String detail,
            HttpServletRequest request,
            List<Map<String, String>> errors) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create("urn:ticketflow:problem:" + code.toLowerCase(Locale.ROOT)));
        if (request != null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        problem.setProperty("code", code);
        problem.setProperty("errors", errors == null ? List.of() : errors);
        problem.setProperty("traceId", traceId());
        return problem;
    }

    private String traceId() {
        String value = MDC.get("traceId");
        if (value == null || value.isBlank()) {
            value = MDC.get("trace_id");
        }
        if (value == null || value.isBlank()) {
            return UUID.randomUUID().toString().replace("-", "");
        }
        return value;
    }
}

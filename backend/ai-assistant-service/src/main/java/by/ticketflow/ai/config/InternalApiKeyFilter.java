package by.ticketflow.ai.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Аутентификация сервис-сервис: запросы к {@code /internal/**} принимаются только с общим секретом
 * в заголовке {@code X-Internal-Api-Key}. Сравнение — за постоянное время. Если секрет не задан
 * в настройках, внутренний API закрыт для всех. Actuator фильтр не затрагивает.
 */
@Component
public class InternalApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Api-Key";

    private final byte[] expected;

    public InternalApiKeyFilter(AiProperties properties) {
        String key = properties.internalApiKey() == null ? "" : properties.internalApiKey().trim();
        this.expected = key.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        boolean allowed = expected.length > 0
                && provided != null
                && MessageDigest.isEqual(expected, provided.getBytes(StandardCharsets.UTF_8));
        if (!allowed) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write(
                    "{\"status\":401,\"code\":\"UNAUTHORIZED\",\"detail\":\"Нужен заголовок X-Internal-Api-Key\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}

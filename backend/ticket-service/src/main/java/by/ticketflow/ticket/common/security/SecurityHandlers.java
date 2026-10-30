package by.ticketflow.ticket.common.security;

import by.ticketflow.ticket.common.web.ProblemHttpWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

public final class SecurityHandlers {

    private SecurityHandlers() {
    }

    @Component
    @RequiredArgsConstructor
    public static class EntryPoint implements AuthenticationEntryPoint {
        private final ProblemHttpWriter writer;

        @Override
        public void commence(
                HttpServletRequest request,
                HttpServletResponse response,
                AuthenticationException authException) throws IOException {
            writer.write(response, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
                    "Требуется аутентификация", "Войдите в систему", request);
        }
    }

    @Component
    @RequiredArgsConstructor
    public static class Denied implements AccessDeniedHandler {
        private final ProblemHttpWriter writer;

        @Override
        public void handle(
                HttpServletRequest request,
                HttpServletResponse response,
                AccessDeniedException accessDeniedException) throws IOException {
            writer.write(response, HttpStatus.FORBIDDEN, "FORBIDDEN",
                    "Доступ запрещён", "Недостаточно прав для выполнения операции", request);
        }
    }
}

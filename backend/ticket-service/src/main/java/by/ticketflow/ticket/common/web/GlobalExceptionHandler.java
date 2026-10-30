package by.ticketflow.ticket.common.web;

import by.ticketflow.ticket.common.exception.BusinessException;
import by.ticketflow.ticket.common.exception.OptimisticLockConflictException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;
import java.util.Map;

@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private final ProblemFactory problemFactory;

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusiness(BusinessException exception, HttpServletRequest request) {
        return body(problemFactory.create(
                exception.getStatus(),
                exception.getCode(),
                title(exception.getStatus()),
                exception.getMessage(),
                request,
                List.of()));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ProblemDetail> handleOptimistic(OptimisticLockingFailureException exception, HttpServletRequest request) {
        OptimisticLockConflictException translated = new OptimisticLockConflictException(
                "Обращение изменилось параллельно, обновите данные и повторите действие");
        return handleBusiness(translated, request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException exception, HttpServletRequest request) {
        return body(problemFactory.create(
                HttpStatus.FORBIDDEN,
                "FORBIDDEN",
                "Доступ запрещён",
                "Недостаточно прав для выполнения операции",
                request,
                List.of()));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException exception, HttpServletRequest request) {
        return body(problemFactory.create(
                HttpStatus.UNAUTHORIZED,
                "UNAUTHORIZED",
                "Требуется аутентификация",
                "Войдите в систему",
                request,
                List.of()));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ProblemDetail> handleConstraint(ConstraintViolationException exception, HttpServletRequest request) {
        List<Map<String, String>> errors = exception.getConstraintViolations().stream()
                .map(violation -> Map.of(
                        "field", violation.getPropertyPath().toString(),
                        "message", violation.getMessage()))
                .toList();
        return body(problemFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Ошибка валидации",
                "Проверьте параметры запроса",
                request,
                errors));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ProblemDetail> handleIntegrity(DataIntegrityViolationException exception, HttpServletRequest request) {
        log.warn("Integrity violation: {}", exception.getMostSpecificCause().getMessage());
        return body(problemFactory.create(
                HttpStatus.CONFLICT,
                "CONFLICT",
                "Конфликт данных",
                "Операция нарушает ограничение целостности",
                request,
                List.of()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception exception, HttpServletRequest request) {
        log.error("Unhandled error", exception);
        return body(problemFactory.create(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Внутренняя ошибка",
                "Внутренняя ошибка сервера",
                request,
                List.of()));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        List<Map<String, String>> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of(
                        "field", error.getField(),
                        "message", error.getDefaultMessage() == null ? "Некорректное значение" : error.getDefaultMessage()))
                .toList();
        ProblemDetail problem = problemFactory.create(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Ошибка валидации",
                "Проверьте поля запроса",
                servlet(request),
                errors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode status,
            WebRequest request) {
        if (body instanceof ProblemDetail) {
            return super.handleExceptionInternal(exception, body, headers, status, request);
        }
        HttpStatus httpStatus = HttpStatus.resolve(status.value());
        if (httpStatus == null) {
            httpStatus = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String code = httpStatus == HttpStatus.BAD_REQUEST ? "VALIDATION_ERROR" : "INTERNAL_ERROR";
        ProblemDetail problem = problemFactory.create(
                httpStatus,
                code,
                title(httpStatus),
                "Запрос не может быть обработан",
                servlet(request),
                List.of());
        return ResponseEntity.status(httpStatus)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static ResponseEntity<ProblemDetail> body(ProblemDetail problem) {
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    private static HttpServletRequest servlet(WebRequest request) {
        if (request instanceof ServletWebRequest servletWebRequest) {
            return servletWebRequest.getRequest();
        }
        return null;
    }

    private static String title(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> "Ошибка валидации";
            case UNAUTHORIZED -> "Требуется аутентификация";
            case FORBIDDEN -> "Доступ запрещён";
            case NOT_FOUND -> "Не найдено";
            case CONFLICT -> "Конфликт";
            case UNPROCESSABLE_CONTENT -> "Нарушено бизнес-правило";
            case TOO_MANY_REQUESTS -> "Слишком много запросов";
            case SERVICE_UNAVAILABLE -> "Сервис недоступен";
            default -> "Ошибка";
        };
    }
}

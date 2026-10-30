package by.ticketflow.ticket.auth.api;

import by.ticketflow.ticket.auth.application.AuthService;
import by.ticketflow.ticket.common.config.SecurityProperties;
import by.ticketflow.ticket.user.api.UserResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Аутентификация", description = "Регистрация клиента, вход, обновление и выход")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    public static final String REFRESH_COOKIE = "refresh_token";

    private final AuthService authService;
    private final SecurityProperties securityProperties;

    @Operation(summary = "Зарегистрировать клиента")
    @SecurityRequirements
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody AuthRequests.RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @Operation(summary = "Войти и получить access JWT и refresh-cookie")
    @SecurityRequirements
    @PostMapping("/login")
    public AuthRequests.AuthResponse login(
            @Valid @RequestBody AuthRequests.LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        AuthService.IssuedSession session = authService.login(request, userAgent(httpRequest), ip(httpRequest));
        writeCookie(httpResponse, session.refreshToken(), securityProperties.refreshTokenTtl().toSeconds());
        return session.response();
    }

    @Operation(summary = "Обновить access-токен, ротировав refresh-cookie")
    @SecurityRequirements
    @PostMapping("/refresh")
    public AuthRequests.AuthResponse refresh(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        AuthService.IssuedSession session = authService.refresh(readCookie(httpRequest), userAgent(httpRequest), ip(httpRequest));
        writeCookie(httpResponse, session.refreshToken(), securityProperties.refreshTokenTtl().toSeconds());
        return session.response();
    }

    @Operation(summary = "Выйти и отозвать refresh-токен. Access-токен не требуется")
    @SecurityRequirements
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        authService.logout(readCookie(httpRequest));
        writeCookie(httpResponse, "", 0);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Текущий пользователь")
    @GetMapping("/me")
    public UserResponse me() {
        return authService.me();
    }

    private void writeCookie(HttpServletResponse response, String value, long maxAgeSeconds) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, value)
                .httpOnly(true)
                .secure(securityProperties.cookieSecure())
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(maxAgeSeconds)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private static String readCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (REFRESH_COOKIE.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private static String userAgent(HttpServletRequest request) {
        return request.getHeader(HttpHeaders.USER_AGENT);
    }

    private static String ip(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}

package by.ticketflow.ticket.auth.api;

import by.ticketflow.ticket.common.validation.PasswordPolicy;
import by.ticketflow.ticket.user.api.UserResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthRequests {

    private AuthRequests() {
    }

    @Schema(description = "Регистрация клиента")
    public record RegisterRequest(
            @Schema(description = "E-mail, уникален без учёта регистра", example = "client@example.com")
            @NotBlank(message = "Укажите e-mail")
            @Email(message = "Некорректный e-mail")
            @Size(max = 255, message = "E-mail не длиннее 255 символов")
            String email,
            @Schema(description = "Пароль: 8–64 символа, минимум одна буква и одна цифра")
            @NotBlank(message = "Укажите пароль")
            @PasswordPolicy
            String password,
            @Schema(description = "ФИО", example = "Иван Иванов")
            @NotBlank(message = "Укажите ФИО")
            @Size(min = 2, max = 150, message = "ФИО должно содержать от 2 до 150 символов")
            String fullName,
            @Schema(description = "Телефон, необязательно")
            @Size(max = 30, message = "Телефон не длиннее 30 символов")
            String phone
    ) {
    }

    @Schema(description = "Вход по e-mail и паролю")
    public record LoginRequest(
            @NotBlank(message = "Укажите e-mail")
            @Email(message = "Некорректный e-mail")
            String email,
            @NotBlank(message = "Укажите пароль")
            String password
    ) {
    }

    @Schema(description = "Access-токен и профиль. Refresh-токен передаётся в cookie.")
    public record AuthResponse(String accessToken, long expiresIn, UserResponse user) {
    }
}

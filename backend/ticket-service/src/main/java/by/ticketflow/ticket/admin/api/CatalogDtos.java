package by.ticketflow.ticket.admin.api;

import by.ticketflow.ticket.common.domain.DayType;
import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SettingValueType;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.validation.PasswordPolicy;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record CreateEmployeeRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @PasswordPolicy String password,
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotNull UserRole role,
            @Size(max = 30) String phone
    ) {
    }

    public record UpdateEmployeeRequest(
            @NotBlank @Size(min = 2, max = 150) String fullName,
            @NotNull UserRole role
    ) {
    }

    public record UserAdminResponse(
            Long id,
            String email,
            String fullName,
            String phone,
            UserRole role,
            String status,
            Instant lastLoginAt,
            Instant createdAt
    ) {
    }

    public record GroupRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            @Size(max = 50) String telegramChatId,
            Boolean active
    ) {
    }

    public record GroupResponse(
            Long id,
            String name,
            String description,
            String telegramChatId,
            boolean active,
            Instant createdAt
    ) {
    }

    public record MemberResponse(Long userId, String fullName, UserRole role, Instant joinedAt) {
    }

    public record CategoryRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 500) String description,
            @NotNull Long defaultGroupId,
            Boolean active
    ) {
    }

    public record CategoryResponse(
            Long id,
            String code,
            String name,
            String description,
            Long defaultGroupId,
            String defaultGroupName,
            boolean active
    ) {
    }

    public record KeywordItem(
            @NotBlank @Size(max = 100) String keyword,
            @NotNull @Min(1) @Max(5) Short weight
    ) {
    }

    public record KeywordReplaceRequest(@NotNull @NotEmpty List<@Valid KeywordItem> keywords) {
    }

    public record KeywordResponse(Long id, String keyword, short weight) {
    }

    public record SlaPolicyResponse(
            Long id,
            Priority priority,
            String name,
            int firstResponseMinutes,
            int resolutionMinutes,
            boolean active
    ) {
    }

    public record SlaPolicyUpdateRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Min(1) Integer firstResponseMinutes,
            @NotNull @Min(1) Integer resolutionMinutes,
            Boolean active
    ) {
    }

    public record SettingResponse(
            String key,
            String value,
            SettingValueType valueType,
            String description,
            Instant updatedAt
    ) {
    }

    public record SettingUpdateRequest(@NotNull String value) {
    }

    @Schema(description = "Ручная правка типа дня. Источник станет MANUAL.")
    public record CalendarOverrideRequest(@NotNull DayType dayType) {
    }

    public record CalendarDayResponse(LocalDate date, DayType dayType, String source) {
    }
}

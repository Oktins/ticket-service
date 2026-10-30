package by.ticketflow.ticket.admin.api;

import by.ticketflow.ticket.admin.api.CatalogDtos.CreateEmployeeRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.UpdateEmployeeRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.UserAdminResponse;
import by.ticketflow.ticket.admin.application.UserAdminService;
import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Администрирование пользователей", description = "Сотрудники, роли, блокировка")
@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserAdminService userAdminService;

    @Operation(summary = "Список пользователей")
    @GetMapping
    public PageResponse<UserAdminResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return userAdminService.list(q, role, status, page, size, sort);
    }

    @Operation(summary = "Создать сотрудника")
    @PostMapping
    public ResponseEntity<UserAdminResponse> create(@Valid @RequestBody CreateEmployeeRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userAdminService.create(request));
    }

    @Operation(summary = "Изменить ФИО и роль сотрудника")
    @PatchMapping("/{id}")
    public UserAdminResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEmployeeRequest request) {
        return userAdminService.update(id, request);
    }

    @Operation(summary = "Заблокировать пользователя и отозвать refresh-токены")
    @PostMapping("/{id}/block")
    public UserAdminResponse block(@PathVariable Long id) {
        return userAdminService.block(id);
    }

    @Operation(summary = "Разблокировать пользователя")
    @PostMapping("/{id}/unblock")
    public UserAdminResponse unblock(@PathVariable Long id) {
        return userAdminService.unblock(id);
    }
}

package by.ticketflow.ticket.admin.api;

import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.GroupResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.MemberResponse;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Справочники", description = "Активные категории и группы для авторизованных пользователей")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReferenceController {

    private final CatalogAdminService catalog;

    @Operation(summary = "Активные категории")
    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return catalog.listActiveCategories();
    }

    @Operation(summary = "Активные группы поддержки")
    @PreAuthorize("hasAnyRole('AGENT','SUPERVISOR','ADMIN')")
    @GetMapping("/support-groups")
    public List<GroupResponse> groups() {
        return catalog.listGroups(true);
    }

    @Operation(summary = "Активные агенты группы")
    @PreAuthorize("hasAnyRole('SUPERVISOR','ADMIN')")
    @GetMapping("/support-groups/{id}/members")
    public List<MemberResponse> activeAgents(@PathVariable Long id) {
        return catalog.activeAgents(id);
    }
}

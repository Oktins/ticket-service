package by.ticketflow.ticket.admin.api;

import by.ticketflow.ticket.admin.api.CatalogDtos.CalendarDayResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.CalendarOverrideRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.CategoryResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.GroupRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.GroupResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.KeywordReplaceRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.KeywordResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.MemberResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.SettingResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.SettingUpdateRequest;
import by.ticketflow.ticket.admin.api.CatalogDtos.SlaPolicyResponse;
import by.ticketflow.ticket.admin.api.CatalogDtos.SlaPolicyUpdateRequest;
import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.admin.application.SettingsService;
import by.ticketflow.ticket.admin.domain.SystemSetting;
import by.ticketflow.ticket.calendar.application.BusinessCalendarService;
import by.ticketflow.ticket.common.security.SecurityUtils;
import by.ticketflow.ticket.sla.application.SlaService;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Tag(name = "Администрирование справочников", description = "Группы, категории, SLA, календарь и настройки")
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminCatalogController {

    private final CatalogAdminService catalog;
    private final SlaService slaService;
    private final SettingsService settingsService;
    private final BusinessCalendarService calendarService;

    @Operation(summary = "Все группы поддержки")
    @GetMapping("/support-groups")
    public List<GroupResponse> groups() {
        return catalog.listGroups(false);
    }

    @Operation(summary = "Карточка группы")
    @GetMapping("/support-groups/{id}")
    public GroupResponse group(@PathVariable Long id) {
        return catalog.getGroup(id);
    }

    @Operation(summary = "Создать группу")
    @PostMapping("/support-groups")
    public ResponseEntity<GroupResponse> createGroup(@Valid @RequestBody GroupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createGroup(request));
    }

    @Operation(summary = "Изменить группу")
    @PutMapping("/support-groups/{id}")
    public GroupResponse updateGroup(@PathVariable Long id, @Valid @RequestBody GroupRequest request) {
        return catalog.updateGroup(id, request);
    }

    @Operation(summary = "Удалить группу, если на неё никто не ссылается")
    @DeleteMapping("/support-groups/{id}")
    public ResponseEntity<Void> deleteGroup(@PathVariable Long id) {
        catalog.deleteGroup(id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Состав группы")
    @GetMapping("/support-groups/{id}/members")
    public List<MemberResponse> members(@PathVariable Long id) {
        return catalog.members(id);
    }

    @Operation(summary = "Добавить участника группы")
    @PutMapping("/support-groups/{id}/members/{userId}")
    public ResponseEntity<Void> addMember(@PathVariable Long id, @PathVariable Long userId) {
        catalog.addMember(id, userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Удалить участника группы")
    @DeleteMapping("/support-groups/{id}/members/{userId}")
    public ResponseEntity<Void> removeMember(@PathVariable Long id, @PathVariable Long userId) {
        catalog.removeMember(id, userId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Все категории")
    @GetMapping("/categories")
    public List<CategoryResponse> categories() {
        return catalog.listAllCategories();
    }

    @Operation(summary = "Создать категорию")
    @PostMapping("/categories")
    public ResponseEntity<CategoryResponse> createCategory(@Valid @RequestBody CategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(catalog.createCategory(request));
    }

    @Operation(summary = "Изменить категорию")
    @PutMapping("/categories/{id}")
    public CategoryResponse updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return catalog.updateCategory(id, request);
    }

    @Operation(summary = "Удалить категорию или деактивировать, если есть обращения")
    @DeleteMapping("/categories/{id}")
    public ResponseEntity<?> deleteCategory(@PathVariable Long id) {
        return catalog.deleteCategory(id)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "Ключевые слова категории")
    @GetMapping("/categories/{id}/keywords")
    public List<KeywordResponse> keywords(@PathVariable Long id) {
        return catalog.keywords(id);
    }

    @Operation(summary = "Полностью заменить ключевые слова категории")
    @PutMapping("/categories/{id}/keywords")
    public List<KeywordResponse> replaceKeywords(@PathVariable Long id, @Valid @RequestBody KeywordReplaceRequest request) {
        return catalog.replaceKeywords(id, request.keywords());
    }

    @Operation(summary = "SLA-политики")
    @GetMapping("/sla-policies")
    public List<SlaPolicyResponse> slaPolicies() {
        return slaService.list().stream().map(AdminCatalogController::sla).toList();
    }

    @Operation(summary = "Изменить SLA-политику")
    @PutMapping("/sla-policies/{id}")
    public SlaPolicyResponse updateSla(@PathVariable Long id, @Valid @RequestBody SlaPolicyUpdateRequest request) {
        boolean active = request.active() == null || request.active();
        return sla(slaService.update(id, request.name(), request.firstResponseMinutes(), request.resolutionMinutes(), active));
    }

    @Operation(summary = "Системные настройки")
    @GetMapping("/settings")
    public List<SettingResponse> settings() {
        return settingsService.list().stream().map(AdminCatalogController::setting).toList();
    }

    @Operation(summary = "Изменить настройку с проверкой типа")
    @PutMapping("/settings/{key}")
    public SettingResponse updateSetting(@PathVariable String key, @Valid @RequestBody SettingUpdateRequest request) {
        return setting(settingsService.update(key, request.value(), SecurityUtils.current().id()));
    }

    @Operation(summary = "Производственный календарь за год")
    @GetMapping("/calendar")
    public List<CalendarDayResponse> calendar(@RequestParam int year) {
        return calendarService.year(year).stream()
                .map(day -> new CalendarDayResponse(day.getDate(), day.getDayType(), day.getSource().name()))
                .toList();
    }

    @Operation(summary = "Загрузить календарь из isdayoff.ru")
    @PostMapping("/calendar/sync")
    public Map<String, Integer> sync(@RequestParam int year) {
        return Map.of("year", year, "days", calendarService.syncFromApi(year));
    }

    @Operation(summary = "Вручную задать тип дня")
    @PutMapping("/calendar/{date}")
    public ResponseEntity<Void> override(
            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @Valid @RequestBody CalendarOverrideRequest request) {
        calendarService.override(date, request.dayType());
        return ResponseEntity.noContent().build();
    }

    private static SlaPolicyResponse sla(SlaPolicy policy) {
        return new SlaPolicyResponse(
                policy.getId(),
                policy.getPriority(),
                policy.getName(),
                policy.getFirstResponseMinutes(),
                policy.getResolutionMinutes(),
                policy.isActive());
    }

    private static SettingResponse setting(SystemSetting setting) {
        return new SettingResponse(
                setting.getKey(),
                setting.getValue(),
                setting.getValueType(),
                setting.getDescription(),
                setting.getUpdatedAt());
    }
}

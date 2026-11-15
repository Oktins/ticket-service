package by.ticketflow.ticket.notification.api;

import by.ticketflow.ticket.common.api.PageResponse;
import by.ticketflow.ticket.notification.api.NotificationDtos.NotificationResponse;
import by.ticketflow.ticket.notification.api.NotificationDtos.ReadAllResponse;
import by.ticketflow.ticket.notification.api.NotificationDtos.UnreadCountResponse;
import by.ticketflow.ticket.notification.application.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Уведомления", description = "Уведомления текущего пользователя в приложении")
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @Operation(summary = "Свои уведомления, новые сверху")
    @GetMapping
    public PageResponse<NotificationResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean unreadOnly) {
        return notificationService.list(page, size, unreadOnly);
    }

    @Operation(summary = "Число непрочитанных уведомлений")
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount() {
        return new UnreadCountResponse(notificationService.unreadCount());
    }

    @Operation(summary = "Отметить уведомление прочитанным")
    @PostMapping("/{id}/read")
    public NotificationResponse read(@PathVariable Long id) {
        return notificationService.markRead(id);
    }

    @Operation(summary = "Отметить все свои уведомления прочитанными")
    @PostMapping("/read-all")
    public ReadAllResponse readAll() {
        return new ReadAllResponse(notificationService.markAllRead());
    }
}

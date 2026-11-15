package by.ticketflow.ticket.notification;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.notification.application.NotificationWriter;
import by.ticketflow.ticket.notification.domain.Notification;
import by.ticketflow.ticket.notification.domain.NotificationType;
import by.ticketflow.ticket.notification.infrastructure.NotificationRepository;
import by.ticketflow.ticket.support.IntegrationTestBase;
import by.ticketflow.ticket.user.domain.UserAccount;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationApiIT extends IntegrationTestBase {

    @Autowired
    private NotificationWriter writer;
    @Autowired
    private NotificationRepository repository;

    @Test
    @DisplayName("Пользователь видит только свои уведомления; чужое — 404; отметки прочтения")
    void notifications_ownOnly_andReadMarks() throws Exception {
        UserAccount agent = createUser(UserRole.AGENT);
        UserAccount other = createUser(UserRole.AGENT);
        long first = notify(agent, "TF-000001: назначено вам");
        long second = notify(agent, "TF-000002: назначено вам");
        long third = notify(agent, "TF-000003: новый комментарий");
        long foreign = notify(other, "TF-000004: назначено вам");
        String token = login(agent.getEmail());

        mockMvc.perform(get("/api/v1/notifications").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(third))
                .andExpect(jsonPath("$.content[0].title").value("TF-000003: новый комментарий"))
                .andExpect(jsonPath("$.content[0].type").value("TICKET_ASSIGNED"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andExpect(jsonPath("$.content[2].id").value(first));
        mockMvc.perform(get("/api/v1/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));

        mockMvc.perform(post("/api/v1/notifications/" + second + "/read").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true))
                .andExpect(jsonPath("$.readAt").isNotEmpty());
        mockMvc.perform(post("/api/v1/notifications/" + foreign + "/read").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(repository.findById(foreign)).get().extracting(Notification::isRead).isEqualTo(false);

        mockMvc.perform(get("/api/v1/notifications?unreadOnly=true&size=1").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(third));

        mockMvc.perform(post("/api/v1/notifications/read-all").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(2));
        mockMvc.perform(get("/api/v1/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(jsonPath("$.count").value(0));
        // Уведомления другого пользователя «прочитать все» не затрагивает.
        assertThat(repository.countByRecipientIdAndReadFalse(other.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Без токена уведомления недоступны; размер страницы ограничен")
    void notifications_requireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());

        String token = login(createUser(UserRole.CLIENT).getEmail());
        mockMvc.perform(get("/api/v1/notifications?size=101").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Повтор события для того же получателя не создаёт второе уведомление")
    void writer_isIdempotentPerEventAndRecipient() {
        UserAccount agent = createUser(UserRole.AGENT);
        UUID eventId = UUID.randomUUID();

        int first = writer.notify(List.of(agent.getId()), null, NotificationType.STATUS_CHANGED, "Заголовок", "Текст", eventId);
        int second = writer.notify(List.of(agent.getId()), null, NotificationType.STATUS_CHANGED, "Заголовок", "Текст", eventId);

        assertThat(first).isEqualTo(1);
        assertThat(second).isZero();
        assertThat(repository.findByRecipientId(agent.getId(), PageRequest.of(0, 10)).getTotalElements()).isEqualTo(1);
    }

    private long notify(UserAccount recipient, String title) {
        writer.notify(List.of(recipient.getId()), null, NotificationType.TICKET_ASSIGNED, title, "Текст уведомления", UUID.randomUUID());
        return repository.findByRecipientId(recipient.getId(), PageRequest.of(0, 50)).getContent().stream()
                .mapToLong(Notification::getId).max().orElseThrow();
    }
}

package by.ticketflow.ticket.notification.application;

import by.ticketflow.ticket.admin.application.CatalogAdminService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class NotificationConfig {

    @Bean
    public NotificationRecipientResolver notificationRecipientResolver(CatalogAdminService catalog) {
        return new NotificationRecipientResolver(catalog::supervisorIdsOf);
    }
}

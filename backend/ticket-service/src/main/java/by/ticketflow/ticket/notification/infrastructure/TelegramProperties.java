package by.ticketflow.ticket.notification.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ticketflow.telegram")
public record TelegramProperties(String apiUrl, String botToken, String appPublicUrl) {}

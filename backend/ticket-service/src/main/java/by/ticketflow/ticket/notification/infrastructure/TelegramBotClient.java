package by.ticketflow.ticket.notification.infrastructure;

import by.ticketflow.ticket.notification.application.TelegramNotifier;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;

@Component
@Slf4j
public class TelegramBotClient implements TelegramNotifier {

    private record SendMessage(@JsonProperty("chat_id") String chatId, String text,
            @JsonProperty("disable_web_page_preview") boolean disableWebPagePreview) {}

    private final TelegramProperties properties;
    private final RestClient http;

    public TelegramBotClient(TelegramProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        // URI Telegram содержит токен. Клиент без HTTP-наблюдения не добавляет этот URI в трассировку.
        http = RestClient.builder().baseUrl(properties.apiUrl()).requestFactory(requestFactory).build();
    }

    @Override
    public boolean configured() {
        return properties.botToken() != null && !properties.botToken().isBlank();
    }

    @Override
    public void send(String chatId, String message) {
        if (!configured()) {
            return;
        }
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                http.post().uri("/bot{token}/sendMessage", properties.botToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(new SendMessage(chatId, message, true)).retrieve().toBodilessEntity();
                return;
            } catch (RestClientResponseException exception) {
                int status = exception.getStatusCode().value();
                log.warn("Telegram rejected notification: HTTP {}, attempt {}", status, attempt);
                if (status < 500) {
                    return;
                }
            } catch (RestClientException exception) {
                log.warn("Telegram unavailable: {}, attempt {}", exception.getClass().getSimpleName(), attempt);
            }
        }
    }
}

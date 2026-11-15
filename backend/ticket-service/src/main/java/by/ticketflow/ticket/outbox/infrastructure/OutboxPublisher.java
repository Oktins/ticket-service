package by.ticketflow.ticket.outbox.infrastructure;

import by.ticketflow.ticket.outbox.application.OutboxProperties;
import by.ticketflow.ticket.outbox.application.OutboxSender;
import by.ticketflow.ticket.outbox.domain.OutboxEvent;
import by.ticketflow.ticket.outbox.domain.OutboxStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Публикатор transactional outbox.
 *
 * <p>Изменение обращения и запись события в {@code outbox_events} фиксируются одной транзакцией,
 * поэтому событие не может потеряться или уйти без изменения в БД. Этот класс доставляет
 * накопленные события в Kafka отдельно от бизнес-операции:</p>
 * <ol>
 *   <li>раз в 2 секунды выбирает до 50 записей со статусом {@code NEW}, у которых наступило
 *       время следующей попытки ({@code FOR UPDATE SKIP LOCKED});</li>
 *   <li>отправляет каждую синхронно и ждёт подтверждения брокера;</li>
 *   <li>при успехе ставит {@code PUBLISHED} и {@code published_at};</li>
 *   <li>при ошибке увеличивает {@code attempts}, сохраняет {@code last_error} и откладывает
 *       следующую попытку на {@code min(2^attempts, 300)} секунд;</li>
 *   <li>после 10 неудачных попыток ставит {@code FAILED} и пишет лог уровня ERROR.</li>
 * </ol>
 *
 * <p>Пока Kafka недоступна, события остаются в таблице со статусом {@code NEW} и уходят после
 * восстановления брокера (NFR-03). Доставка «не менее одного раза»: потребители отбрасывают
 * дубликаты по {@code eventId}.</p>
 */
@Slf4j
@Component
public class OutboxPublisher {

    public static final String PENDING_GAUGE = "outbox.pending";

    private final OutboxEventRepository repository;
    private final OutboxSender sender;
    private final OutboxProperties properties;
    private final Clock clock;
    private final TransactionTemplate transactions;

    public OutboxPublisher(
            OutboxEventRepository repository,
            OutboxSender sender,
            OutboxProperties properties,
            Clock clock,
            TransactionTemplate transactions,
            MeterRegistry meters) {
        this.repository = repository;
        this.sender = sender;
        this.properties = properties;
        this.clock = clock;
        this.transactions = transactions;
        Gauge.builder(PENDING_GAUGE, repository, repo -> repo.countByStatus(OutboxStatus.NEW))
                .description("События outbox, ожидающие публикации")
                .register(meters);
    }

    @Scheduled(fixedDelayString = "${ticketflow.outbox.poll-interval:2s}")
    public void publishOnSchedule() {
        if (!properties.enabled()) {
            return;
        }
        transactions.executeWithoutResult(status -> publishBatch());
    }

    /**
     * Один проход публикации. Вызывается внутри транзакции: блокировки строк держатся до её конца.
     *
     * @return число успешно опубликованных событий
     */
    public int publishBatch() {
        Instant now = clock.instant();
        List<OutboxEvent> batch = repository.lockBatch(now, properties.batchSize());
        int published = 0;
        for (OutboxEvent event : batch) {
            try {
                sender.send(event.getTopic(), Long.toString(event.getAggregateId()), event.getPayload());
                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(now);
                event.setLastError(null);
                published++;
                log.info("Outbox event {} {} published to {}", event.getEventType(), event.getId(), event.getTopic());
            } catch (Exception exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                registerFailure(event, exception, now);
                // Брокер, скорее всего, недоступен: остальные события пачки подождут следующего прохода.
                break;
            }
        }
        return published;
    }

    private void registerFailure(OutboxEvent event, Exception exception, Instant now) {
        int attempts = event.getAttempts() + 1;
        event.setAttempts(attempts);
        event.setLastError(describe(exception));
        if (attempts >= properties.maxAttempts()) {
            event.setStatus(OutboxStatus.FAILED);
            log.error("Outbox event {} {} failed after {} attempts: {}",
                    event.getEventType(), event.getId(), attempts, event.getLastError());
            return;
        }
        Duration delay = nextDelay(attempts, properties.maxDelaySeconds());
        event.setNextAttemptAt(now.plus(delay));
        log.warn("Outbox event {} {} not published, attempt {}, next try in {} s: {}",
                event.getEventType(), event.getId(), attempts, delay.toSeconds(), event.getLastError());
    }

    /** Задержка перед следующей попыткой: {@code min(2^attempts, maxDelaySeconds)} секунд. */
    static Duration nextDelay(int attempts, long maxDelaySeconds) {
        long seconds = attempts >= 31 ? maxDelaySeconds : Math.min(1L << attempts, maxDelaySeconds);
        return Duration.ofSeconds(seconds);
    }

    private static String describe(Exception exception) {
        Throwable root = exception;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String text = root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage());
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }
}

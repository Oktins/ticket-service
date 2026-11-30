package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;

import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TicketUsageQueryService implements TicketUsageQuery {

    private final TicketRepository ticketRepository;

    @Override
    @Transactional(readOnly = true)
    public boolean existsByCategoryId(Long categoryId) {
        return ticketRepository.existsByCategory_Id(categoryId);
    }

    public record TelegramContext(String group, String chatId, Instant dueAt, String status) {}

    /** Реквизиты для сообщения без темы, описания и данных клиента. */
    @Transactional(readOnly = true)
    public Optional<TelegramContext> telegramContext(Long ticketId, Long eventGroupId) {
        return ticketRepository.findById(ticketId)
                .filter(ticket -> ticket.getSupportGroup() != null
                        && ticket.getSupportGroup().getId().equals(eventGroupId))
                .map(ticket -> new TelegramContext(ticket.getSupportGroup().getName(),
                        ticket.getSupportGroup().getTelegramChatId(),
                        ticket.getResolutionDueAt(), ticket.getStatus().name()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByGroupId(Long groupId) {
        return ticketRepository.existsBySupportGroup_Id(groupId);
    }
}

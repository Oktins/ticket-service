package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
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

    @Override
    @Transactional(readOnly = true)
    public boolean existsByGroupId(Long groupId) {
        return ticketRepository.existsBySupportGroup_Id(groupId);
    }
}

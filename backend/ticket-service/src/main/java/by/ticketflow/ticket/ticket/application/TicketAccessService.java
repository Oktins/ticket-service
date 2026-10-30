package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.admin.application.CatalogAdminService;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.AccessDeniedBusinessException;
import by.ticketflow.ticket.common.exception.NotFoundException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.ticket.domain.Ticket;
import by.ticketflow.ticket.ticket.infrastructure.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TicketAccessService {

    private final TicketRepository ticketRepository;
    private final CatalogAdminService catalog;

    @Transactional(readOnly = true)
    public Ticket require(Long id, CurrentUser user) {
        Ticket ticket = ticketRepository.findDetailedById(id)
                .orElseThrow(() -> new NotFoundException("Обращение не найдено"));
        assertCanView(ticket, user);
        return ticket;
    }

    public void assertCanView(Ticket ticket, CurrentUser user) {
        if (user.role() == UserRole.CLIENT) {
            if (!ticket.getClient().getId().equals(user.id())) {
                throw new NotFoundException("Обращение не найдено");
            }
            return;
        }
        if (user.role() == UserRole.AGENT) {
            Long groupId = ticket.getSupportGroup() == null ? null : ticket.getSupportGroup().getId();
            if (!catalog.isMember(user.id(), groupId)) {
                throw new AccessDeniedBusinessException("Обращение не относится к вашим группам");
            }
        }
    }
}

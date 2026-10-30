package by.ticketflow.ticket.ticket.application;

public interface TicketUsageQuery {

    boolean existsByCategoryId(Long categoryId);

    boolean existsByGroupId(Long groupId);
}

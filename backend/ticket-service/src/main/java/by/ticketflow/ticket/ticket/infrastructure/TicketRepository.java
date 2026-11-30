package by.ticketflow.ticket.ticket.infrastructure;

import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.ticket.domain.Ticket;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.Optional;

public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

    @EntityGraph(attributePaths = {"client", "client.role", "category", "supportGroup", "assignee", "slaPolicy"})
    Optional<Ticket> findDetailedById(Long id);

    @Override
    @EntityGraph(attributePaths = {"client", "category", "supportGroup", "assignee", "slaPolicy"})
    org.springframework.data.domain.Page<Ticket> findAll(
            org.springframework.data.jpa.domain.Specification<Ticket> spec,
            org.springframework.data.domain.Pageable pageable);

    long countByAssignee_IdAndStatusIn(Long assigneeId, Collection<TicketStatus> statuses);

    /** Новые обращения без исполнителя, созданные не позже указанного момента (для резервной маршрутизации). */
    @org.springframework.data.jpa.repository.Query("""
            select ticket.id from Ticket ticket
            where ticket.status = by.ticketflow.ticket.common.domain.TicketStatus.NEW
              and ticket.assignee is null
              and ticket.createdAt <= :createdBefore
            order by ticket.createdAt, ticket.id
            """)
    java.util.List<Long> findUnroutedIds(java.time.Instant createdBefore, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query(value = """
            select id from tickets where id > :afterId
              and status in ('NEW', 'ASSIGNED', 'IN_PROGRESS') and sla_paused_at is null
              and ((first_responded_at is null and not first_response_breached and first_response_due_at <= :now)
                or (sla_status <> 'BREACHED' and resolution_due_at <= :now)
                or (sla_status = 'ON_TRACK' and resolution_warning_at <= :now))
            order by id limit 100
            """, nativeQuery = true)
    java.util.List<Long> findSlaCandidates(long afterId, java.time.Instant now);

    @org.springframework.data.jpa.repository.Query(value = """
            select id from tickets where id > :afterId and status = 'RESOLVED'
              and resolved_at <= :before
            order by id limit 100
            """, nativeQuery = true)
    java.util.List<Long> findAutoCloseCandidates(long afterId, java.time.Instant before);

    boolean existsByCategory_Id(Long categoryId);

    boolean existsBySupportGroup_Id(Long groupId);
}

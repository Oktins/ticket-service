package by.ticketflow.ticket.ticket.application;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.common.domain.SlaStatus;
import by.ticketflow.ticket.common.domain.TicketScope;
import by.ticketflow.ticket.common.domain.TicketStatus;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.exception.AccessDeniedBusinessException;
import by.ticketflow.ticket.common.security.CurrentUser;
import by.ticketflow.ticket.ticket.domain.Ticket;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class TicketSpecifications {

    private TicketSpecifications() {
    }

    public record Search(
            List<TicketStatus> statuses,
            Priority priority,
            Long categoryId,
            Long groupId,
            Long assigneeId,
            SlaStatus slaStatus,
            TicketScope scope,
            String query,
            Instant createdFrom,
            Instant createdTo
    ) {
    }

    public static Specification<Ticket> of(Search search, CurrentUser user, List<Long> membership) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(visibility(search.scope(), user, membership, root, cb));
            if (search.statuses() != null && !search.statuses().isEmpty()) {
                predicates.add(root.get("status").in(search.statuses()));
            }
            if (search.priority() != null) {
                predicates.add(cb.equal(root.get("priority"), search.priority()));
            }
            if (search.categoryId() != null) {
                predicates.add(cb.equal(root.get("category").get("id"), search.categoryId()));
            }
            if (search.groupId() != null) {
                predicates.add(cb.equal(root.get("supportGroup").get("id"), search.groupId()));
            }
            if (search.assigneeId() != null) {
                predicates.add(cb.equal(root.get("assignee").get("id"), search.assigneeId()));
            }
            if (search.slaStatus() != null) {
                predicates.add(cb.equal(root.get("slaStatus"), search.slaStatus()));
            }
            if (search.query() != null && !search.query().isBlank()) {
                String pattern = "%" + escape(search.query().trim().toLowerCase(Locale.ROOT)) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("number")), pattern, '\\'),
                        cb.like(cb.lower(root.get("subject")), pattern, '\\')));
            }
            if (search.createdFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), search.createdFrom()));
            }
            if (search.createdTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), search.createdTo()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Predicate visibility(
            TicketScope scope,
            CurrentUser user,
            List<Long> membership,
            jakarta.persistence.criteria.Root<Ticket> root,
            jakarta.persistence.criteria.CriteriaBuilder cb) {
        if (user.role() == UserRole.CLIENT) {
            return cb.equal(root.get("client").get("id"), user.id());
        }
        if (user.role() == UserRole.AGENT) {
            TicketScope effective = scope == null ? TicketScope.group : scope;
            if (effective == TicketScope.all) {
                throw new AccessDeniedBusinessException("Агенту недоступна выборка всех обращений");
            }
            if (membership == null || membership.isEmpty()) {
                return cb.disjunction();
            }
            Predicate inGroups = root.get("supportGroup").get("id").in(membership);
            return switch (effective) {
                case mine -> cb.and(inGroups, cb.equal(root.get("assignee").get("id"), user.id()));
                case unassigned -> cb.and(inGroups, cb.isNull(root.get("assignee")));
                case group -> inGroups;
                case all -> cb.disjunction();
            };
        }
        TicketScope effective = scope == null ? TicketScope.all : scope;
        return switch (effective) {
            case all -> cb.conjunction();
            case mine -> cb.equal(root.get("assignee").get("id"), user.id());
            case unassigned -> cb.isNull(root.get("assignee"));
            case group -> {
                if (membership == null || membership.isEmpty()) {
                    yield cb.disjunction();
                }
                yield root.get("supportGroup").get("id").in(membership);
            }
        };
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}

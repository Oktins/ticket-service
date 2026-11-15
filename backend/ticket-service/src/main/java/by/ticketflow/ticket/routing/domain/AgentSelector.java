package by.ticketflow.ticket.routing.domain;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Выбор исполнителя — шаги 7–8 алгоритма 1: отбросить агентов с нагрузкой не ниже лимита,
 * из оставшихся взять наименее загруженного; при равенстве — того, кто дольше не получал
 * обращений (никогда не получавший идёт первым); затем — с меньшим id.
 */
public final class AgentSelector {

    private static final Comparator<AgentLoad> ORDER = Comparator
            .comparingLong(AgentLoad::activeTickets)
            .thenComparing(AgentLoad::lastAssignedAt, Comparator.nullsFirst(Comparator.<Instant>naturalOrder()))
            .thenComparing(AgentLoad::agentId);

    private AgentSelector() {
    }

    public static Optional<AgentLoad> select(List<AgentLoad> candidates, int maxActiveTickets) {
        return candidates.stream()
                .filter(candidate -> candidate.activeTickets() < maxActiveTickets)
                .min(ORDER);
    }
}

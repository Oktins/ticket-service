package by.ticketflow.ticket.sla.infrastructure;

import by.ticketflow.ticket.common.domain.Priority;
import by.ticketflow.ticket.sla.domain.SlaPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, Long> {

    Optional<SlaPolicy> findByPriorityAndActiveTrue(Priority priority);

    List<SlaPolicy> findAllByOrderByIdAsc();
}

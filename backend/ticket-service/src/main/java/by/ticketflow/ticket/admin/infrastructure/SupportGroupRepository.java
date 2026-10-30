package by.ticketflow.ticket.admin.infrastructure;

import by.ticketflow.ticket.admin.domain.SupportGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SupportGroupRepository extends JpaRepository<SupportGroup, Long> {

    Optional<SupportGroup> findByName(String name);

    boolean existsByName(String name);

    List<SupportGroup> findByActiveTrueOrderByNameAsc();

    List<SupportGroup> findAllByOrderByNameAsc();
}

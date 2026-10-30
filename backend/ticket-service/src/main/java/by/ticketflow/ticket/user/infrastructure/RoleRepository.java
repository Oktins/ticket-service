package by.ticketflow.ticket.user.infrastructure;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.user.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role, Short> {

    Optional<Role> findByCode(UserRole code);
}

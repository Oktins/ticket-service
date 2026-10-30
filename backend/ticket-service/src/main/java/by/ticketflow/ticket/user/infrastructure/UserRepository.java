package by.ticketflow.ticket.user.infrastructure;

import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import by.ticketflow.ticket.user.domain.UserAccount;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface UserRepository extends JpaRepository<UserAccount, Long>, JpaSpecificationExecutor<UserAccount> {

    @EntityGraph(attributePaths = "role")
    Optional<UserAccount> findWithRoleById(Long id);

    @EntityGraph(attributePaths = "role")
    Optional<UserAccount> findWithRoleByEmail(String email);

    boolean existsByEmail(String email);

    long countByRole_CodeAndStatus(UserRole role, UserStatus status);
}

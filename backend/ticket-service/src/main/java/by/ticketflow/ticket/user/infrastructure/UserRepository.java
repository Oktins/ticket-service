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

    @org.springframework.data.jpa.repository.Query(
            "select user.id from UserAccount user where user.role.code = :role and user.status = :status order by user.id")
    java.util.List<Long> findIdsByRoleAndStatus(UserRole role, UserStatus status);
}

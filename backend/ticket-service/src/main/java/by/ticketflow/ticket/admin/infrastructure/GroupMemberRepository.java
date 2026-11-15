package by.ticketflow.ticket.admin.infrastructure;

import by.ticketflow.ticket.admin.domain.GroupMember;
import by.ticketflow.ticket.admin.domain.GroupMemberId;
import by.ticketflow.ticket.common.domain.UserRole;
import by.ticketflow.ticket.common.domain.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {

    boolean existsByIdGroupIdAndIdUserId(Long groupId, Long userId);

    @Query("select member.id.groupId from GroupMember member where member.id.userId = :userId")
    List<Long> findGroupIdsByUserId(Long userId);

    List<GroupMember> findByIdGroupId(Long groupId);

    @Query("""
            select member from GroupMember member
            join fetch member.user user
            join fetch user.role role
            where member.id.groupId = :groupId
              and user.status = :status
              and role.code = :role
            order by user.fullName
            """)
    List<GroupMember> findActiveAgents(Long groupId, UserStatus status, UserRole role);

    @Query("""
            select user.id from GroupMember member
            join member.user user
            join user.role role
            where member.id.groupId = :groupId
              and user.status = :status
              and role.code = :role
            order by user.id
            """)
    List<Long> findUserIds(Long groupId, UserStatus status, UserRole role);

    void deleteByIdGroupIdAndIdUserId(Long groupId, Long userId);
}

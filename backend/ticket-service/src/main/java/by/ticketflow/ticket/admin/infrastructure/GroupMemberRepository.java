package by.ticketflow.ticket.admin.infrastructure;

import by.ticketflow.ticket.admin.domain.GroupMember;
import by.ticketflow.ticket.admin.domain.GroupMemberId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface GroupMemberRepository extends JpaRepository<GroupMember, GroupMemberId> {

    boolean existsByIdGroupIdAndIdUserId(Long groupId, Long userId);

    @Query("select member.id.groupId from GroupMember member where member.id.userId = :userId")
    List<Long> findGroupIdsByUserId(Long userId);

    List<GroupMember> findByIdGroupId(Long groupId);

    void deleteByIdGroupIdAndIdUserId(Long groupId, Long userId);
}

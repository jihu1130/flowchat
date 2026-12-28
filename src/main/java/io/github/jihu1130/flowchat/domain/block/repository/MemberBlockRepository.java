package io.github.jihu1130.flowchat.domain.block.repository;

import io.github.jihu1130.flowchat.domain.block.entity.MemberBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface MemberBlockRepository extends JpaRepository<MemberBlock, Long> {

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    Optional<MemberBlock> findByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    /** 내가 차단한 사람들 (최근에 차단한 순) */
    @Query("select b from MemberBlock b join fetch b.blocked where b.blocker.id = :memberId order by b.id desc")
    List<MemberBlock> findMine(@Param("memberId") Long memberId);

    /** 내가 차단한 회원 id들 */
    @Query("select b.blocked.id from MemberBlock b where b.blocker.id = :memberId")
    Set<Long> findBlockedIds(@Param("memberId") Long memberId);

    /** 나를 차단한 회원 id들 */
    @Query("select b.blocker.id from MemberBlock b where b.blocked.id = :memberId")
    Set<Long> findBlockerIds(@Param("memberId") Long memberId);

    /** 이 회원이 차단했거나 차단당한 기록 모두 (탈퇴) */
    @Query("select b from MemberBlock b where b.blocker.id = :memberId or b.blocked.id = :memberId")
    List<MemberBlock> findAllInvolving(@Param("memberId") Long memberId);
}

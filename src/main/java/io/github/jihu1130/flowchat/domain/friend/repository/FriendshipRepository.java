package io.github.jihu1130.flowchat.domain.friend.repository;

import io.github.jihu1130.flowchat.domain.friend.entity.Friendship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    /** 두 회원 사이의 관계 (방향 상관없이) */
    @Query("""
            select f from Friendship f
            where (f.requester.id = :a and f.addressee.id = :b)
               or (f.requester.id = :b and f.addressee.id = :a)
            """)
    Optional<Friendship> findBetween(@Param("a") Long a, @Param("b") Long b);

    /** 내 친구 관계 전체 (수락된 것) — 양쪽 회원 정보를 한 번에 */
    @Query("""
            select f from Friendship f
            join fetch f.requester join fetch f.addressee
            where f.status = 'ACCEPTED' and (f.requester.id = :memberId or f.addressee.id = :memberId)
            """)
    List<Friendship> findAccepted(@Param("memberId") Long memberId);

    /** 이 회원이 들어간 관계 전체 (친구 + 대기 중 요청, 탈퇴용) */
    @Query("""
            select f from Friendship f
            join fetch f.requester join fetch f.addressee
            where f.requester.id = :memberId or f.addressee.id = :memberId
            """)
    List<Friendship> findAllInvolving(@Param("memberId") Long memberId);

    /** 내가 받은 대기 중 요청 (최신순) */
    @Query("""
            select f from Friendship f join fetch f.requester
            where f.status = 'PENDING' and f.addressee.id = :memberId
            order by f.id desc
            """)
    List<Friendship> findReceivedPending(@Param("memberId") Long memberId);

    /** 내가 보낸 대기 중 요청 (최신순) */
    @Query("""
            select f from Friendship f join fetch f.addressee
            where f.status = 'PENDING' and f.requester.id = :memberId
            order by f.id desc
            """)
    List<Friendship> findSentPending(@Param("memberId") Long memberId);
}

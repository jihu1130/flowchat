package io.github.jihu1130.flowchat.domain.room.repository;

import io.github.jihu1130.flowchat.domain.room.entity.RoomBan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RoomBanRepository extends JpaRepository<RoomBan, Long> {

    boolean existsByRoomIdAndMemberId(Long roomId, Long memberId);

    /** 한 명 풀기. 이미 풀렸으면 0 (동시에 두 번 눌러도 오류 없이) */
    @Modifying(flushAutomatically = true)
    @Query("delete from RoomBan b where b.room.id = :roomId and b.member.id = :memberId")
    int deleteOne(@Param("roomId") Long roomId, @Param("memberId") Long memberId);

    Optional<RoomBan> findByRoomIdAndMemberId(Long roomId, Long memberId);

    /** 이 방에 다시 참여할 수 없는 사람들 (최근에 내보낸 순) */
    @Query("select b from RoomBan b join fetch b.member where b.room.id = :roomId order by b.id desc")
    List<RoomBan> findByRoomIdWithMember(@Param("roomId") Long roomId);

    @Modifying(clearAutomatically = true)
    @Query("delete from RoomBan b where b.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);

    /** 탈퇴한 회원의 기록 삭제 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RoomBan b where b.member.id = :memberId")
    int deleteAllByMemberId(@Param("memberId") Long memberId);
}

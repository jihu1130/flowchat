package io.github.jihu1130.flowchat.domain.room.repository;

import io.github.jihu1130.flowchat.domain.room.entity.RoomMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoomMemberRepository extends JpaRepository<RoomMember, Long> {

    boolean existsByRoomIdAndMemberId(Long roomId, Long memberId);

    Optional<RoomMember> findByRoomIdAndMemberId(Long roomId, Long memberId);

    long countByRoomId(Long roomId);

    /** 참여자 목록 (들어온 순). 회원 정보를 한 번에 가져옴 */
    @Query("select rm from RoomMember rm join fetch rm.member where rm.room.id = :roomId order by rm.joinedAt asc, rm.id asc")
    List<RoomMember> findByRoomIdWithMember(@Param("roomId") Long roomId);

    /** 참여자 아이디들 (실시간 알림 보낼 대상) */
    @Query("select rm.member.username from RoomMember rm where rm.room.id = :roomId")
    List<String> findUsernamesByRoomId(@Param("roomId") Long roomId);

    /** 참여 전 대화가 있는 참여자들: [username, historyStartId] (처음부터 다 보는 사람은 빠짐) */
    @Query("select rm.member.username, rm.historyStartId from RoomMember rm where rm.room.id = :roomId and rm.historyStartId > 0")
    List<Object[]> findHistoryStarts(@Param("roomId") Long roomId);

    /** 방별 인원 수: [roomId, count] */
    @Query("select rm.room.id, count(rm) from RoomMember rm where rm.room.id in :roomIds group by rm.room.id")
    List<Object[]> countByRoomIds(@Param("roomIds") Collection<Long> roomIds);

    /** 새 메시지가 오면 이 방을 숨겼던 참여자 모두에게 다시 보이게 */
    @Modifying
    @Query("update RoomMember rm set rm.hidden = false where rm.room.id = :roomId and rm.hidden = true")
    int unhideAll(@Param("roomId") Long roomId);

    @Modifying(clearAutomatically = true)
    @Query("delete from RoomMember rm where rm.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}

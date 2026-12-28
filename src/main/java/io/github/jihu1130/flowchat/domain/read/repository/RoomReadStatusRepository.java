package io.github.jihu1130.flowchat.domain.read.repository;

import io.github.jihu1130.flowchat.domain.read.entity.RoomReadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RoomReadStatusRepository extends JpaRepository<RoomReadStatus, Long> {

    Optional<RoomReadStatus> findByMemberIdAndRoomId(Long memberId, Long roomId);

    /** 방의 모든 읽음 위치 (읽음 표시용) */
    @Query("select r from RoomReadStatus r join fetch r.member where r.room.id = :roomId")
    List<RoomReadStatus> findByRoomIdWithMember(@Param("roomId") Long roomId);

    /**
     * 회원의 방별 안 읽은 메시지 수 (쿼리 1번).
     * 내가 참여한 방(단체방 참여자 + 내 1:1 방)에서, 남이 보낸 메시지 중
     * 내가 읽은 위치(없으면 0)보다 뒤에 있는 것만 셈. 삭제됐거나 내가 "나에게서 삭제"한 메시지, 참여 전 대화는 빼고 셈.
     * 결과: [roomId, count] 목록 (안 읽은 게 없는 방은 빠짐)
     */
    @Query("""
            select m.room.id, count(m)
            from ChatMessage m
            join m.room room
            left join room.memberA ma
            left join room.memberB mb
            left join RoomReadStatus r on r.room = m.room and r.member.id = :memberId
            where m.sender.id <> :memberId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :memberId)
              and not exists (select 1 from RoomMember rv where rv.room = m.room and rv.member.id = :memberId and rv.historyStartId >= m.id)
              and m.id > coalesce(r.lastReadMessageId, 0)
              and ((room.type = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Type.GROUP
                    and exists (select 1 from RoomMember rm where rm.room = room and rm.member.id = :memberId))
                   or ma.id = :memberId or mb.id = :memberId)
            group by m.room.id
            """)
    List<Object[]> countUnreadByRoom(@Param("memberId") Long memberId);

    /**
     * 방별로 나를 멘션한 안 읽은 메시지 수: [roomId, count]. 멘션은 참여자에게만 생기므로 방 참여 확인은 생략.
     * 삭제됐거나 내가 "나에게서 삭제"한 메시지는 빼고 셈
     */
    @Query("""
            select m.room.id, count(m)
            from ChatMessage m
            join m.mentions mm
            left join RoomReadStatus r on r.room = m.room and r.member.id = :memberId
            where mm.id = :memberId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :memberId)
              and not exists (select 1 from RoomMember rv where rv.room = m.room and rv.member.id = :memberId and rv.historyStartId >= m.id)
              and m.id > coalesce(r.lastReadMessageId, 0)
            group by m.room.id
            """)
    List<Object[]> countUnreadMentionsByRoom(@Param("memberId") Long memberId);

    /** usernames 중 이 메시지를 아직 안 읽은 사람 (보낸 사람 제외) = 메시지가 수정·삭제되면 안 읽은 수가 달라질 수 있는 사람 */
    @Query("""
            select me.username
            from Member me
            left join RoomReadStatus r on r.member = me and r.room.id = :roomId
            where me.username in :usernames
              and me.id <> :senderId
              and coalesce(r.lastReadMessageId, 0) < :messageId
              and not exists (select 1 from RoomMember rv where rv.room.id = :roomId and rv.member = me and rv.historyStartId >= :messageId)
            """)
    List<String> findUsernamesNotRead(@Param("roomId") Long roomId, @Param("messageId") Long messageId,
                                      @Param("senderId") Long senderId, @Param("usernames") Collection<String> usernames);

    /** 한 방의 회원별 안 읽은 메시지 수: [username, count]. 세는 기준은 countUnreadByRoom과 같음 (0인 사람은 빠짐) */
    @Query("""
            select me.username, count(m)
            from Member me
            join ChatMessage m on m.room.id = :roomId and m.sender.id <> me.id and m.deleted = false
            left join RoomReadStatus r on r.member = me and r.room.id = :roomId
            where me.username in :usernames
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member = me)
              and not exists (select 1 from RoomMember rv where rv.room = m.room and rv.member = me and rv.historyStartId >= m.id)
              and m.id > coalesce(r.lastReadMessageId, 0)
            group by me.username
            """)
    List<Object[]> countUnreadByMember(@Param("roomId") Long roomId, @Param("usernames") Collection<String> usernames);

    /** 한 방의 회원별 "나를 멘션한 안 읽은 메시지" 수: [username, count]. 세는 기준은 countUnreadMentionsByRoom과 같음 */
    @Query("""
            select me.username, count(m)
            from ChatMessage m
            join m.mentions me
            left join RoomReadStatus r on r.member = me and r.room = m.room
            where m.room.id = :roomId
              and m.deleted = false
              and me.username in :usernames
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member = me)
              and not exists (select 1 from RoomMember rv where rv.room = m.room and rv.member = me and rv.historyStartId >= m.id)
              and m.id > coalesce(r.lastReadMessageId, 0)
            group by me.username
            """)
    List<Object[]> countUnreadMentionsByMember(@Param("roomId") Long roomId, @Param("usernames") Collection<String> usernames);

    /** 방 삭제 시 그 방의 읽음 기록 삭제 */
    @Modifying(clearAutomatically = true)
    @Query("delete from RoomReadStatus r where r.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}

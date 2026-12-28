package io.github.jihu1130.flowchat.domain.message.repository;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /**
     * 방의 메시지를 오래된 순으로 조회.
     * join fetch: 보낸 사람(Member)을 한 번의 쿼리로 같이 가져와 N+1 문제 방지
     */
    @Query("""
            select m from ChatMessage m
            join fetch m.sender
            where m.room.id = :roomId
            order by m.sentAt asc, m.id asc
            """)
    List<ChatMessage> findAllByRoomIdWithSender(@Param("roomId") Long roomId);

    /**
     * 방의 최신 메시지 N개 (최신순). 개수는 Pageable로 지정.
     * id는 저장 순서대로 증가하므로 id 순서 = 보낸 순서.
     * 화면에 보일 메시지만: 모두에게서 삭제된 메시지, viewer가 "나에게서 삭제"한 메시지는 빠짐.
     * startId까지는 viewer에게 보이지 않는 참여 전 대화 (RoomAccessService.historyStart, 아래 조회들도 같음)
     */
    @Query("""
            select m from ChatMessage m
            join fetch m.sender
            where m.room.id = :roomId and m.id > :startId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :viewerId)
            order by m.id desc
            """)
    List<ChatMessage> findLatest(@Param("roomId") Long roomId, @Param("viewerId") Long viewerId,
                                 @Param("startId") long startId, Pageable pageable);

    /** 방마다 viewer에게 보이는 마지막 메시지 id (메시지가 없는 방은 빠짐) */
    @Query("""
            select max(m.id) from ChatMessage m
            where m.room.id in :roomIds
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :viewerId)
              and not exists (select 1 from RoomMember rv where rv.room = m.room and rv.member.id = :viewerId and rv.historyStartId >= m.id)
            group by m.room.id
            """)
    List<Long> findLastVisibleIds(@Param("roomIds") Collection<Long> roomIds, @Param("viewerId") Long viewerId);

    @Query("select m from ChatMessage m join fetch m.sender where m.id in :ids")
    List<ChatMessage> findAllByIdWithSender(@Param("ids") Collection<Long> ids);

    /** beforeId보다 오래된 메시지 N개 (최신순) — 위로 스크롤할 때 이전 메시지 불러오기 (보일 메시지만) */
    @Query("""
            select m from ChatMessage m
            join fetch m.sender
            where m.room.id = :roomId and m.id > :startId and m.id < :beforeId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :viewerId)
            order by m.id desc
            """)
    List<ChatMessage> findBefore(@Param("roomId") Long roomId, @Param("beforeId") Long beforeId,
                                 @Param("viewerId") Long viewerId, @Param("startId") long startId, Pageable pageable);

    /** afterId보다 새 메시지 N개 (오래된 순) — 검색 결과로 중간에 들어간 뒤 아래로 스크롤할 때 (보일 메시지만) */
    @Query("""
            select m from ChatMessage m
            join fetch m.sender
            where m.room.id = :roomId and m.id > :startId and m.id > :afterId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :viewerId)
            order by m.id asc
            """)
    List<ChatMessage> findAfter(@Param("roomId") Long roomId, @Param("afterId") Long afterId,
                                @Param("viewerId") Long viewerId, @Param("startId") long startId, Pageable pageable);

    /**
     * 방 안 검색: 글 내용 또는 첨부 파일 이름에 검색어 포함 (대소문자 무시), 최신순.
     * pattern은 서비스에서 %, _ 를 ! 로 이스케이프한 "%검색어%" (escape 문자는 DB마다 해석이 다른 \ 대신 !)
     * 보일 메시지만 (삭제됨·나에게서 삭제 제외)
     */
    @Query("""
            select m from ChatMessage m
            join fetch m.sender
            where m.room.id = :roomId and m.id > :startId and m.id < :beforeId
              and m.deleted = false
              and not exists (select 1 from HiddenMessage h where h.message = m and h.member.id = :viewerId)
              and (lower(m.content) like lower(:pattern) escape '!'
                   or lower(m.attachment.originalName) like lower(:pattern) escape '!')
            order by m.id desc
            """)
    List<ChatMessage> search(@Param("roomId") Long roomId, @Param("pattern") String pattern,
                             @Param("beforeId") Long beforeId, @Param("viewerId") Long viewerId,
                             @Param("startId") long startId, Pageable pageable);

    /** 방의 마지막 메시지 id (삭제된 메시지 포함, 없으면 0) */
    @Query("select coalesce(max(m.id), 0) from ChatMessage m where m.room.id = :roomId")
    long findLastId(@Param("roomId") Long roomId);

    /** 방의 첨부 파일 저장 이름들 (방 삭제 시 디스크 파일도 지우기 위해) */
    @Query("select m.attachment.storedName from ChatMessage m where m.room.id = :roomId and m.attachment.storedName is not null")
    List<String> findAttachmentNamesByRoomId(@Param("roomId") Long roomId);

    /** 방 삭제 전에 그 방 메시지들의 멘션 기록 삭제 (message_mention이 메시지를 참조하므로 메시지보다 먼저) */
    @Modifying(clearAutomatically = true)
    @Query(value = "delete from message_mention where message_id in (select id from chat_message where room_id = :roomId)",
            nativeQuery = true)
    int deleteMentionsByRoomId(@Param("roomId") Long roomId);

    /** 방 삭제 전에 그 방의 메시지를 한 번의 delete 쿼리로 모두 삭제 */
    @Modifying(clearAutomatically = true)
    @Query("delete from ChatMessage m where m.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}

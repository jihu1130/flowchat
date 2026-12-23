package io.github.jihu1130.flowchat.domain.message.repository;

import io.github.jihu1130.flowchat.domain.message.entity.HiddenMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HiddenMessageRepository extends JpaRepository<HiddenMessage, Long> {

    boolean existsByMemberIdAndMessageId(Long memberId, Long messageId);

    /** 방 삭제 전에 그 방 메시지들의 "나에게서 삭제" 기록 삭제 (메시지를 참조하므로 먼저) */
    @Modifying(clearAutomatically = true)
    @Query("delete from HiddenMessage h where h.message.id in (select m.id from ChatMessage m where m.room.id = :roomId)")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}

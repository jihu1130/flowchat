package io.github.jihu1130.flowchat.domain.message.repository;

import io.github.jihu1130.flowchat.domain.message.entity.HiddenMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface HiddenMessageRepository extends JpaRepository<HiddenMessage, Long> {

    boolean existsByMemberIdAndMessageId(Long memberId, Long messageId);

    /**
     * 이 메시지의 "나에게서 삭제" 기록을 모두 지움 → 숨겼던 사람들에게 다시 보임 (보낸 사람이 수정했을 때).
     * 수정한 메시지 응답을 바로 만들어야 하므로 영속성 컨텍스트는 비우지 않음
     */
    @Modifying
    @Query("delete from HiddenMessage h where h.message.id = :messageId")
    int deleteAllByMessageId(@Param("messageId") Long messageId);

    /** 방 삭제 전에 그 방 메시지들의 "나에게서 삭제" 기록 삭제 (메시지를 참조하므로 먼저) */
    @Modifying(clearAutomatically = true)
    @Query("delete from HiddenMessage h where h.message.id in (select m.id from ChatMessage m where m.room.id = :roomId)")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}

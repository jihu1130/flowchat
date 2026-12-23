package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.message.dto.MessageCreatedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService.RoomInfo;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * 새 메시지 알림 보내기 (글 메시지: STOMP, 파일 메시지: REST 업로드 — 둘 다 같은 방식).
 * 1) 그 방을 보고 있는 사람들: /topic/rooms/{roomId} 로 메시지 전체
 * 2) 방 목록의 안 읽은 수: 공개 방은 /topic/rooms, 1:1 방은 두 참여자의 /user/queue/rooms 로 가벼운 알림
 *    (1:1 방의 존재/활동은 다른 사람에게 알리지 않음)
 */
@Component
@RequiredArgsConstructor
public class MessageBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;

    public void created(RoomInfo room, MessageResponse saved) {
        messagingTemplate.convertAndSend("/topic/rooms/" + saved.roomId(), saved);
        MessageCreatedEvent notice = MessageCreatedEvent.of(saved);
        if (room.direct()) {
            room.participantUsernames().forEach(u ->
                    messagingTemplate.convertAndSendToUser(u, ChatRoomApiController.USER_ROOM_QUEUE, notice));
        } else {
            messagingTemplate.convertAndSend(ChatRoomApiController.ROOM_LIST_TOPIC, notice);
        }
    }
}

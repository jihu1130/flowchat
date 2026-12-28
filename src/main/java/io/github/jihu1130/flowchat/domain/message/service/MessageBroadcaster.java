package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.message.dto.MessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageCreatedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService.RoomInfo;
import io.github.jihu1130.flowchat.global.config.RoomSubscriptionGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;

/**
 * 메시지 알림 보내기.
 * 새 메시지 (글 메시지: STOMP, 파일 메시지: REST 업로드 — 둘 다 같은 방식).
 * 1) 그 방을 보고 있는 사람들: /topic/rooms/{roomId} 로 메시지 전체 (구독은 참여자만 가능)
 * 2) 방 목록의 안 읽은 수: 방 참여자 각자의 /user/queue/rooms 로 가벼운 알림
 *    (참여하지 않은 사람에게는 방의 존재/활동을 알리지 않음)
 */
@Component
@RequiredArgsConstructor
public class MessageBroadcaster {

    private final SimpMessagingTemplate messagingTemplate;
    private final ReadStatusService readStatusService;
    private final LastMessageService lastMessageService;
    private final RoomAccessService roomAccessService;
    private final RoomSubscriptionGuard subscriptionGuard;

    public void created(RoomInfo room, MessageResponse saved) {
        messagingTemplate.convertAndSend("/topic/rooms/" + saved.roomId(), saved);
        MessageCreatedEvent notice = MessageCreatedEvent.of(saved);
        room.participantUsernames().forEach(u ->
                messagingTemplate.convertAndSendToUser(u, ChatRoomApiController.USER_ROOM_QUEUE, notice));
    }

    /**
     * 수정·삭제 알림. 1) 그 방을 보고 있는 사람들에게 바뀐 메시지 (참여하기 전 메시지면 그 사람은 빼고)
     * 2) 아직 안 읽은 참여자 각자에게 새 안 읽은 수·멘션 수 (다른 방을 보고 있어도 목록 배지가 맞게)
     * 3) 마지막 메시지가 바뀐 참여자 각자에게 새 마지막 메시지
     */
    public void changed(RoomInfo room, MessageChangedEvent event) {
        MessageResponse message = event.message();
        String topic = "/topic/rooms/" + message.roomId();
        roomAccessService.messageAudience(message.roomId(), message.id()).ifPresentOrElse(
                canSee -> messagingTemplate.convertAndSend(topic, event, subscriptionGuard.onlyTo(canSee)),
                () -> messagingTemplate.convertAndSend(topic, event));
        readStatusService.unreadAfterChange(message.roomId(), message.id(), message.senderId(), room.participantUsernames())
                .forEach((username, unread) ->
                        messagingTemplate.convertAndSendToUser(username, ChatRoomApiController.USER_ROOM_QUEUE, unread));
        lastMessageChanged(message.roomId(), message.id(), room.participantUsernames());
    }

    /** "나에게서 삭제": 나에게만 새 마지막 메시지 (내 다른 탭도 맞게) */
    public void hiddenForMe(Long roomId, Long messageId, String username) {
        lastMessageChanged(roomId, messageId, List.of(username));
    }

    private void lastMessageChanged(Long roomId, Long messageId, Collection<String> usernames) {
        lastMessageService.afterChange(roomId, messageId, usernames).forEach((username, event) ->
                messagingTemplate.convertAndSendToUser(username, ChatRoomApiController.USER_ROOM_QUEUE, event));
    }
}

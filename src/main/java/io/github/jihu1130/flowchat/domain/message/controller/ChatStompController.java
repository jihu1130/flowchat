package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageCreatedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/**
 * WebSocket(STOMP) 메시지 처리.
 * 클라이언트: SEND /app/chat.send → 권한 확인 → 저장 → /topic/rooms/{roomId} 구독자 전원에게 전달
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class ChatStompController {

    private final ChatMessageService chatMessageService;
    private final RoomAccessService roomAccessService;
    private final SimpMessagingTemplate messagingTemplate;

    @MessageMapping("/chat.send")
    public void send(ChatSendRequest request, Principal principal) {
        // 로그인한 사용자만 전송 가능 (skip-login 모드에서는 principal이 없음)
        if (principal == null) {
            throw new IllegalStateException("로그인이 필요합니다");
        }
        // 1:1 방은 참여자만 보낼 수 있음
        var room = roomAccessService.requireAccess(request.roomId(), principal.getName());

        MessageResponse saved = chatMessageService.send(principal.getName(), request);
        messagingTemplate.convertAndSend("/topic/rooms/" + saved.roomId(), saved);

        // 다른 방을 보고 있는 사람들의 안 읽은 수 갱신용 알림
        // 1:1 방은 두 참여자에게만 (다른 사람에게는 방 존재/활동을 알리지 않음)
        MessageCreatedEvent notice = MessageCreatedEvent.of(saved);
        if (room.direct()) {
            room.participantUsernames().forEach(u ->
                    messagingTemplate.convertAndSendToUser(u, ChatRoomApiController.USER_ROOM_QUEUE, notice));
        } else {
            messagingTemplate.convertAndSend(ChatRoomApiController.ROOM_LIST_TOPIC, notice);
        }
    }

    /** 전송 중 오류(빈 메시지, 없는 방 등)는 로그만 남기고 연결은 유지 */
    @MessageExceptionHandler
    public void handleError(Exception e) {
        log.warn("채팅 메시지 처리 실패: {}", e.getMessage());
    }
}

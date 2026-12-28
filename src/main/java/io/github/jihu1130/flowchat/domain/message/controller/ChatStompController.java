package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.dto.SendFailedEvent;
import io.github.jihu1130.flowchat.domain.room.service.SendBlockedException;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.message.service.MessageBroadcaster;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SendToUser;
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
    private final MessageBroadcaster messageBroadcaster;

    @MessageMapping("/chat.send")
    public void send(ChatSendRequest request, Principal principal) {
        // 로그인한 사용자만 전송 가능 (skip-login 모드에서는 principal이 없음)
        if (principal == null) {
            throw new IllegalStateException("로그인이 필요합니다");
        }
        // 방 참여자만 보낼 수 있음 (관리자도 참여해야 보낼 수 있음)
        var room = roomAccessService.requireMember(request.roomId(), principal.getName());

        MessageResponse saved = chatMessageService.send(principal.getName(), request);
        messageBroadcaster.created(room, saved);
    }

    /** 1:1 방에서 차단·탈퇴로 보낼 수 없음 → 보낸 화면에 알려 줌 (조용히 사라지지 않게) */
    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public SendFailedEvent handleBlocked(SendBlockedException e) {
        return SendFailedEvent.of(e.getRoomId(), e.getMessage());
    }

    /** 전송 중 오류(빈 메시지, 없는 방 등)는 로그만 남기고 연결은 유지 */
    @MessageExceptionHandler
    public void handleError(Exception e) {
        log.warn("채팅 메시지 처리 실패: {}", e.getMessage());
    }
}

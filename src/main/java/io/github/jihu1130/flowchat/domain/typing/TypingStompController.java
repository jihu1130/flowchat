package io.github.jihu1130.flowchat.domain.typing;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import io.github.jihu1130.flowchat.domain.typing.dto.TypingEvent;
import io.github.jihu1130.flowchat.domain.typing.dto.TypingRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;

import java.security.Principal;

/**
 * "입력 중..." 표시.
 * SEND /app/chat.typing → 방 접근 권한 확인 → /topic/rooms/{roomId}/typing 으로 전달.
 * 보낸 사람은 클라이언트 값이 아닌 로그인 정보로 정함 (사칭 방지). 저장하지 않음.
 */
@Slf4j
@Controller
@RequiredArgsConstructor
public class TypingStompController {

    private final RoomAccessService roomAccessService;
    private final MemberRepository memberRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @MessageMapping("/chat.typing")
    public void typing(TypingRequest request, Principal principal) {
        if (principal == null || request.roomId() == null) {
            return;
        }
        roomAccessService.requireMember(request.roomId(), principal.getName());
        memberRepository.findByUsername(principal.getName()).ifPresent(member ->
                messagingTemplate.convertAndSend("/topic/rooms/" + request.roomId() + "/typing",
                        new TypingEvent(request.roomId(), member.getId(), member.getNickname(), request.typing())));
    }

    @MessageExceptionHandler
    public void handleError(Exception e) {
        log.debug("입력 중 알림 처리 실패: {}", e.getMessage());
    }
}

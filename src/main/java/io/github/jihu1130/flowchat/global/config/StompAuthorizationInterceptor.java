package io.github.jihu1130.flowchat.global.config;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 클라이언트 → 서버 STOMP 프레임 권한 검사.
 *
 * SEND: /app/** 만 허용
 *   + 정지된 회원은 보낼 수 없음 (정지 전에 열어 둔 WebSocket 연결 대비)
 *   → 브로커 경로(/topic, /queue)로 직접 보내면 서버 저장/권한 검사 없이 다른 사람에게 가짜 메시지를
 *     뿌릴 수 있으므로 차단
 * SUBSCRIBE:
 *   - /topic/rooms/{id}, /topic/rooms/{id}/presence, /topic/rooms/{id}/typing, /topic/rooms/{id}/reads → 그 방에 접근할 수 있어야 함 (남의 1:1 방 엿듣기 차단)
 *   - /queue/** 직접 구독 차단 (개인 알림은 /user/queue/** 로만 → 서버가 내 세션으로 연결해 줌)
 * 위반하면 예외 → 클라이언트에 STOMP ERROR 프레임
 */
@Component
@RequiredArgsConstructor
public class StompAuthorizationInterceptor implements ChannelInterceptor {

    private static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/rooms/(\\d+)(/presence|/typing|/reads)?$");

    private final RoomAccessService roomAccessService;
    private final MemberRepository memberRepository;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        String destination = accessor.getDestination();
        Principal user = accessor.getUser();

        if (accessor.getCommand() == StompCommand.SEND) {
            if (destination == null || !destination.startsWith("/app/")) {
                throw new AccessDeniedException("허용되지 않은 전송 경로입니다: " + destination);
            }
            if (user != null && memberRepository.existsByUsernameAndSuspendedTrue(user.getName())) {
                throw new AccessDeniedException("정지된 계정입니다");
            }
        } else if (accessor.getCommand() == StompCommand.SUBSCRIBE && destination != null) {
            if (destination.startsWith("/queue/")) {
                throw new AccessDeniedException("개인 알림은 /user/queue/** 로 구독하세요");
            }
            Matcher m = ROOM_TOPIC.matcher(destination);
            if (m.matches()) {
                Long roomId = Long.valueOf(m.group(1));
                if (!roomAccessService.canAccess(roomId, user == null ? null : user.getName())) {
                    throw new AccessDeniedException("채팅방을 구독할 수 없습니다: " + roomId);
                }
            }
        }
        return message;
    }
}

package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.presence.dto.OnlineMember;
import io.github.jihu1130.flowchat.domain.presence.dto.PresenceResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

import java.security.Principal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * STOMP 구독/해제/연결끊김 이벤트로 방 접속자를 추적하고,
 * 바뀌면 /topic/rooms/{roomId}/presence 로 전체 접속자 목록을 알림.
 *
 * 방 메시지 경로(/topic/rooms/{roomId})를 구독한 것만 "방에 들어옴"으로 봄
 * (방 목록 /topic/rooms, 접속자 /topic/rooms/{id}/presence 구독은 제외)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresenceEventListener {

    private static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/rooms/(\\d+)$");

    private final PresenceRegistry registry;
    private final MemberRepository memberRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String destination = accessor.getDestination();
        Principal user = event.getUser();
        if (destination == null || user == null) {
            return; // 로그인 정보 없음(skip-login 모드 등)은 집계하지 않음
        }
        Matcher m = ROOM_TOPIC.matcher(destination);
        if (!m.matches()) {
            return;
        }

        Long roomId = Long.valueOf(m.group(1));
        memberRepository.findByUsername(user.getName()).ifPresent(member ->
                registry.join(accessor.getSessionId(), accessor.getSubscriptionId(), roomId,
                                new OnlineMember(member.getId(), member.getNickname()))
                        .ifPresent(this::broadcast));
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        registry.leave(accessor.getSessionId(), accessor.getSubscriptionId()).ifPresent(this::broadcast);
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        registry.disconnect(event.getSessionId()).forEach(this::broadcast);
    }

    private void broadcast(PresenceResponse presence) {
        log.debug("presence room={} {} {}", presence.roomId(), presence.event(), presence.member());
        messagingTemplate.convertAndSend("/topic/rooms/" + presence.roomId() + "/presence", presence);
    }
}

package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.presence.dto.PresenceEvent;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.security.Principal;

/**
 * WebSocket 연결/끊김 → 온라인/오프라인.
 * 상태가 바뀌면 그 사람이 참여한 모든 방의 /topic/rooms/{roomId}/presence 로 알림
 * (같은 방 참여자만 받음 — 구독은 참여자만 가능).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresenceEventListener {

    private final OnlineRegistry registry;
    private final MemberRepository memberRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        Principal user = event.getUser();
        String sessionId = SimpMessageHeaderAccessor.getSessionId(event.getMessage().getHeaders());
        if (user == null) {
            return; // 로그인 정보 없음(skip-login 모드)은 집계하지 않음
        }
        if (registry.connect(sessionId, user.getName())) {
            broadcast(user.getName(), true);
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        registry.disconnect(event.getSessionId()).ifPresent(username -> broadcast(username, false));
    }

    private void broadcast(String username, boolean online) {
        memberRepository.findByUsername(username).ifPresent(member -> {
            log.debug("presence {} {}", username, online ? "ONLINE" : "OFFLINE");
            // 내가 숨긴 1:1 방도 상대에게는 보이므로 포함
            chatRoomRepository.findAllParticipating(member.getId()).forEach(room ->
                    messagingTemplate.convertAndSend("/topic/rooms/" + room.getId() + "/presence",
                            new PresenceEvent(online ? "ONLINE" : "OFFLINE", room.getId(), member.getId())));
        });
    }
}

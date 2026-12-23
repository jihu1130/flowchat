package io.github.jihu1130.flowchat.global.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 나가거나 내보내진 방의 실시간 메시지 차단 (스프링 없이 단위 테스트) */
class RoomSubscriptionGuardTest {

    @SuppressWarnings("unchecked")
    private RoomSubscriptionGuard guardWithSession(String username, String sessionId) {
        SimpSession session = mock(SimpSession.class);
        when(session.getId()).thenReturn(sessionId);
        SimpUser user = mock(SimpUser.class);
        when(user.getSessions()).thenReturn(Set.of(session));
        SimpUserRegistry registry = mock(SimpUserRegistry.class);
        when(registry.getUser(username)).thenReturn(user);
        ObjectProvider<SimpUserRegistry> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(registry);
        return new RoomSubscriptionGuard(provider);
    }

    private static Message<byte[]> frame(SimpMessageType type, String destination, String sessionId) {
        SimpMessageHeaderAccessor accessor = SimpMessageHeaderAccessor.create(type);
        accessor.setDestination(destination);
        accessor.setSessionId(sessionId);
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    @DisplayName("내보내진 사람의 세션에는 그 방의 메시지·접속자·입력 중 프레임이 가지 않는다 (다른 방은 그대로)")
    void revokedSession_dropsRoomFrames() {
        RoomSubscriptionGuard guard = guardWithSession("carol", "s1");
        guard.revoke("carol", 7L);

        assertThat(guard.preSend(frame(SimpMessageType.MESSAGE, "/topic/rooms/7", "s1"), null)).isNull();
        assertThat(guard.preSend(frame(SimpMessageType.MESSAGE, "/topic/rooms/7/typing", "s1"), null)).isNull();
        assertThat(guard.preSend(frame(SimpMessageType.MESSAGE, "/topic/rooms/8", "s1"), null)).isNotNull();
        assertThat(guard.preSend(frame(SimpMessageType.MESSAGE, "/topic/rooms/7", "other"), null)).isNotNull();
    }

    @Test
    @DisplayName("다시 참여해 구독이 허용되면 차단이 풀린다")
    void resubscribe_restores() {
        RoomSubscriptionGuard guard = guardWithSession("carol", "s1");
        guard.revoke("carol", 7L);

        guard.preSend(frame(SimpMessageType.SUBSCRIBE, "/topic/rooms/7", "s1"), null);

        assertThat(guard.preSend(frame(SimpMessageType.MESSAGE, "/topic/rooms/7", "s1"), null)).isNotNull();
    }
}

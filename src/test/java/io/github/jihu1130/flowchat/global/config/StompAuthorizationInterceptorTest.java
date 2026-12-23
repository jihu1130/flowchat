package io.github.jihu1130.flowchat.global.config;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;

import java.security.Principal;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** WebSocket 프레임 권한 검사 (스프링 없이 단위 테스트) */
class StompAuthorizationInterceptorTest {

    final RoomAccessService access = mock(RoomAccessService.class);
    final MemberRepository members = mock(MemberRepository.class);
    final StompAuthorizationInterceptor interceptor = new StompAuthorizationInterceptor(access, members);
    final Principal carol = () -> "carol";

    private Message<byte[]> frame(StompCommand command, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setDestination(destination);
        accessor.setUser(carol);
        accessor.setSubscriptionId("sub-0");
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    @DisplayName("SEND는 /app/** 만 허용 — 브로커 경로로 직접 보내 가짜 메시지 뿌리기 차단")
    void send_onlyApp() {
        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SEND, "/app/chat.send"), null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, "/topic/rooms/1"), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, "/user/queue/friends"), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("정지된 회원은 열어 둔 연결로도 메시지를 보낼 수 없다")
    void send_blockedWhenSuspended() {
        when(members.existsByUsernameAndSuspendedTrue("carol")).thenReturn(true);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SEND, "/app/chat.send"), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("방 구독은 접근 가능한 방만 (메시지, 접속자, 입력 중)")
    void subscribe_roomTopics() {
        when(access.canAccess(anyLong(), eq("carol"))).thenReturn(false);
        when(access.canAccess(eq(1L), eq("carol"))).thenReturn(true);

        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/1"), null)).doesNotThrowAnyException();
        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/1/presence"), null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/2"), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/1/typing"), null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/2/typing"), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms/2/presence"), null))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("/queue 직접 구독 차단, /user/queue 와 방 목록은 허용")
    void subscribe_queues() {
        assertThatThrownBy(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/queue/friends-user123"), null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/user/queue/friends"), null)).doesNotThrowAnyException();
        assertThatCode(() -> interceptor.preSend(frame(StompCommand.SUBSCRIBE, "/topic/rooms"), null)).doesNotThrowAnyException();
    }
}

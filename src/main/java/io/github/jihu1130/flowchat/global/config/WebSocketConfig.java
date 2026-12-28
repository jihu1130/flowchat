package io.github.jihu1130.flowchat.global.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import java.util.List;

/**
 * WebSocket(STOMP) 설정. 프론트(static/js/api.js)와의 약속은 API.md 참고.
 *
 * - 접속:        ws://{host}/ws
 * - 보내기:      /app/chat.send  → @MessageMapping("/chat.send") 메서드로 전달
 * - 구독(받기):  /topic/rooms/{roomId} 등 (모두에게) / /user/queue/** (나에게만: 친구 알림, 1:1 방 알림)
 */
@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompAuthorizationInterceptor authorizationInterceptor;
    private final RoomSubscriptionGuard roomSubscriptionGuard;
    private final WebSocketSessionTracker sessionTracker;

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                // 어느 로그인(HTTP 세션)에서 연 연결인지 id만 기록 → 그 로그인만 골라 끊을 수 있게
                .addInterceptors(new HttpSessionHandshakeInterceptor(List.of()))
                // 같은 출처(현재 서버)에서 연 페이지만 허용. 다른 도메인 프론트를 쓰면 여기 추가.
                .setAllowedOriginPatterns("http://localhost:*");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 서버 → 클라이언트 경로 (메모리 기반 간단 브로커). /queue 는 사용자별 개인 알림용
        registry.enableSimpleBroker("/topic", "/queue");
        // 클라이언트 → 서버 요청 경로 접두사
        registry.setApplicationDestinationPrefixes("/app");
        // convertAndSendToUser(username, "/queue/x") → 그 사용자의 /user/queue/x 구독으로 전달
        registry.setUserDestinationPrefix("/user");
    }

    /** 열린 연결을 기억해 두었다가 로그인을 끊을 때 함께 닫음 */
    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(sessionTracker);
    }

    /** 클라이언트가 보내는 SEND/SUBSCRIBE 권한 검사 (통과한 SUBSCRIBE는 나간 방 차단도 해제) */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(authorizationInterceptor, roomSubscriptionGuard);
    }

    /** 서버가 보내는 프레임: 나가거나 내보내진 방의 실시간 메시지는 버림 */
    @Override
    public void configureClientOutboundChannel(ChannelRegistration registration) {
        registration.interceptors(roomSubscriptionGuard);
    }
}

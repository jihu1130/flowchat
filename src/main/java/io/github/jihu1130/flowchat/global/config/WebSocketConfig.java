package io.github.jihu1130.flowchat.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * WebSocket(STOMP) 설정. 프론트(static/js/api.js)와의 약속은 API.md 참고.
 *
 * - 접속:        ws://{host}/ws
 * - 보내기:      /app/chat.send  → @MessageMapping("/chat.send") 메서드로 전달
 * - 구독(받기):  /topic/rooms/{roomId}
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                // 같은 출처(현재 서버)에서 연 페이지만 허용. 다른 도메인 프론트를 쓰면 여기 추가.
                .setAllowedOriginPatterns("http://localhost:*");
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 서버 → 클라이언트 브로드캐스트 경로 (메모리 기반 간단 브로커)
        registry.enableSimpleBroker("/topic");
        // 클라이언트 → 서버 요청 경로 접두사
        registry.setApplicationDestinationPrefixes("/app");
    }
}

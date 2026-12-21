package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.presence.dto.PresenceResponse;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.NoSuchElementException;

@RestController
@RequiredArgsConstructor
public class PresenceApiController {

    private final PresenceRegistry registry;
    private final ChatRoomRepository chatRoomRepository;

    /** 방에 들어갈 때 현재 접속자 목록 (이후 변화는 /topic/rooms/{roomId}/presence 로 받음) */
    @GetMapping("/api/rooms/{roomId}/online")
    public PresenceResponse online(@PathVariable Long roomId) {
        if (!chatRoomRepository.existsById(roomId)) {
            throw new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
        }
        return registry.snapshot(roomId);
    }
}

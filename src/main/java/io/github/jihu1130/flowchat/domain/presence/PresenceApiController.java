package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.presence.dto.PresenceResponse;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PresenceApiController {

    private final PresenceRegistry registry;
    private final RoomAccessService roomAccessService;

    /** 방에 들어갈 때 현재 접속자 목록 (이후 변화는 /topic/rooms/{roomId}/presence 로 받음). 1:1 방은 참여자만 */
    @GetMapping("/api/rooms/{roomId}/online")
    public PresenceResponse online(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, user == null ? null : user.getUsername());
        return registry.snapshot(roomId);
    }
}

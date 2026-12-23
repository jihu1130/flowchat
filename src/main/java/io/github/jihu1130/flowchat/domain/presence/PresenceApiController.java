package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.presence.dto.PresenceMember;
import io.github.jihu1130.flowchat.domain.presence.dto.RoomPresenceResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class PresenceApiController {

    private final OnlineRegistry registry;
    private final RoomAccessService roomAccessService;
    private final ChatRoomService chatRoomService;

    /**
     * 방 참여자의 온라인/오프라인 (이후 변화는 /topic/rooms/{roomId}/presence 로 받음).
     * 온라인 = 앱을 어디서든 열어 둔 상태 (이 방을 보고 있는지와 무관). 참여자만 조회 가능
     */
    @GetMapping("/api/rooms/{roomId}/presence")
    public RoomPresenceResponse presence(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, user == null ? null : user.getUsername());
        List<PresenceMember> members = chatRoomService.members(roomId).stream()
                .map(m -> new PresenceMember(m.id(), m.username(), m.nickname(), m.profileImageUrl(),
                        registry.isOnline(m.username())))
                .sorted(Comparator.comparing(PresenceMember::online).reversed()
                        .thenComparing(PresenceMember::nickname))
                .toList();
        long online = members.stream().filter(PresenceMember::online).count();
        return new RoomPresenceResponse(roomId, online, members.size(), members);
    }
}

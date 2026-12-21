package io.github.jihu1130.flowchat.domain.room.controller;

import io.github.jihu1130.flowchat.domain.room.dto.DirectRoomRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 방 목록 알림 경로
 * - 공개 방 생성/삭제: /topic/rooms (모두)
 * - 1:1 방 생성/삭제: /user/queue/rooms (두 참여자에게만 — 다른 사람은 방이 있는지도 모름)
 */
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class ChatRoomApiController {

    public static final String ROOM_LIST_TOPIC = "/topic/rooms";
    public static final String USER_ROOM_QUEUE = "/queue/rooms";

    private final ChatRoomService chatRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    /** 방 목록 (최신순): 공개 방 + 내 1:1 방, 방마다 내 안 읽은 메시지 수 포함 */
    @GetMapping
    public List<RoomResponse> list(@AuthenticationPrincipal UserDetails user) {
        return user == null ? chatRoomService.findAll() : chatRoomService.findAll(user.getUsername());
    }

    /** 공개 채팅방 만들기 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(@Valid @RequestBody RoomCreateRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        RoomResponse room = chatRoomService.create(request, requireLogin(user));
        messagingTemplate.convertAndSend(ROOM_LIST_TOPIC, RoomEvent.created(room));
        return room;
    }

    /**
     * 친구와의 1:1 방 열기. 새로 만들면 201, 이미 있으면 200.
     * 새로 만든 경우 상대 목록에도 바로 나타나도록 상대에게만 알림
     */
    @PostMapping("/direct")
    public ResponseEntity<RoomResponse> openDirect(@Valid @RequestBody DirectRoomRequest request,
                                                   @AuthenticationPrincipal UserDetails user) {
        var result = chatRoomService.openDirect(requireLogin(user), request.friendId());
        if (result.created()) {
            messagingTemplate.convertAndSendToUser(result.partnerUsername(), USER_ROOM_QUEUE,
                    RoomEvent.created(result.forPartner()));
        }
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.forMe());
    }

    /** 방 삭제 (공개 방: 만든 사람 / 1:1 방: 두 참여자). 성공 시 204 + 삭제 알림 */
    @DeleteMapping("/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        var deleted = chatRoomService.delete(roomId, requireLogin(user));
        RoomEvent event = RoomEvent.deleted(roomId);
        if (deleted.direct()) {
            deleted.participantUsernames().forEach(u -> messagingTemplate.convertAndSendToUser(u, USER_ROOM_QUEUE, event));
        } else {
            messagingTemplate.convertAndSend(ROOM_LIST_TOPIC, event);
        }
    }

    /** skip-login 모드처럼 로그인 정보가 없으면 거부 */
    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}

package io.github.jihu1130.flowchat.domain.room.controller;

import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class ChatRoomApiController {

    /** 방 목록 변경(생성/삭제) 알림 경로 */
    private static final String ROOM_LIST_TOPIC = "/topic/rooms";

    private final ChatRoomService chatRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    /** 방 목록 (최신순). 로그인했으면 방마다 내 안 읽은 메시지 수 포함 */
    @GetMapping
    public List<RoomResponse> list(@AuthenticationPrincipal UserDetails user) {
        return user == null ? chatRoomService.findAll() : chatRoomService.findAll(user.getUsername());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(@Valid @RequestBody RoomCreateRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        RoomResponse room = chatRoomService.create(request, requireLogin(user));
        // 접속 중인 모든 사용자의 방 목록에 바로 추가되도록 알림
        messagingTemplate.convertAndSend(ROOM_LIST_TOPIC, RoomEvent.created(room));
        return room;
    }

    /** 방 삭제 (만든 사람만). 성공 시 204, 모든 사용자에게 삭제 알림 → 목록에서 제거, 보고 있던 사람은 방 닫힘 */
    @DeleteMapping("/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long roomId, @AuthenticationPrincipal UserDetails user) {
        chatRoomService.delete(roomId, requireLogin(user));
        messagingTemplate.convertAndSend(ROOM_LIST_TOPIC, RoomEvent.deleted(roomId));
    }

    /** skip-login 모드처럼 로그인 정보가 없으면 거부 */
    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}

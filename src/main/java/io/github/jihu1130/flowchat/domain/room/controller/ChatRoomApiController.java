package io.github.jihu1130.flowchat.domain.room.controller;

import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomDeletedEvent;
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

    private final ChatRoomService chatRoomService;
    private final SimpMessagingTemplate messagingTemplate;

    @GetMapping
    public List<RoomResponse> list() {
        return chatRoomService.findAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(@Valid @RequestBody RoomCreateRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        return chatRoomService.create(request, requireLogin(user));
    }

    /** 방 삭제 (만든 사람만). 성공 시 204, 방에 있던 사람들에게 삭제 알림 전송 */
    @DeleteMapping("/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long roomId, @AuthenticationPrincipal UserDetails user) {
        chatRoomService.delete(roomId, requireLogin(user));
        messagingTemplate.convertAndSend("/topic/rooms/" + roomId, RoomDeletedEvent.of(roomId));
    }

    /** skip-login 모드처럼 로그인 정보가 없으면 거부 */
    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}

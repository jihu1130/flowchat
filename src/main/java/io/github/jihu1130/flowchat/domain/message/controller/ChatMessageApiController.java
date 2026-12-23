package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.MessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageEditRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/rooms/{roomId}/messages")
@RequiredArgsConstructor
public class ChatMessageApiController {

    private final ChatMessageService chatMessageService;
    private final RoomAccessService roomAccessService;
    private final SimpMessagingTemplate messagingTemplate;

    /**
     * 방의 메시지 한 페이지 (오래된 순).
     * - 처음 방에 들어갈 때: before 없이 → 최신 size개
     * - 위로 스크롤할 때:   before=지금 화면의 가장 오래된 메시지 id → 그보다 이전 size개
     * 받은 개수가 size보다 적으면 더 이전 메시지가 없다는 뜻
     * 1:1 방은 참여자만 조회 가능 (아니면 404)
     */
    @GetMapping
    public List<MessageResponse> list(@PathVariable("roomId") Long roomId,
                                      @RequestParam(name = "before", required = false) Long before,
                                      @RequestParam(name = "size", defaultValue = "" + ChatMessageService.DEFAULT_PAGE_SIZE) int size,
                                      @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, user == null ? null : user.getUsername());
        return chatMessageService.findByRoom(roomId, before, size);
    }

    /** 내 메시지 수정 → 방에 있는 사람들에게 MESSAGE_UPDATED */
    @PatchMapping("/{messageId}")
    public MessageResponse edit(@PathVariable("roomId") Long roomId, @PathVariable("messageId") Long messageId,
                                @RequestBody MessageEditRequest request,
                                @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        roomAccessService.requireAccess(roomId, username);
        MessageResponse updated = chatMessageService.edit(username, roomId, messageId, request.content());
        messagingTemplate.convertAndSend("/topic/rooms/" + roomId, MessageChangedEvent.updated(updated));
        return updated;
    }

    /** 메시지 삭제 (내 메시지, 관리자는 공개 방의 모든 메시지) → 방에 있는 사람들에게 MESSAGE_DELETED ("삭제된 메시지입니다"로 표시) */
    @DeleteMapping("/{messageId}")
    public MessageResponse delete(@PathVariable("roomId") Long roomId, @PathVariable("messageId") Long messageId,
                                  @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        roomAccessService.requireAccess(roomId, username);
        MessageResponse deleted = chatMessageService.delete(username, roomId, messageId);
        messagingTemplate.convertAndSend("/topic/rooms/" + roomId, MessageChangedEvent.deleted(deleted));
        return deleted;
    }

    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}

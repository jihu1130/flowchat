package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ChatMessageApiController {

    private final ChatMessageService chatMessageService;
    private final RoomAccessService roomAccessService;

    /**
     * 방의 메시지 한 페이지 (오래된 순).
     * - 처음 방에 들어갈 때: before 없이 → 최신 size개
     * - 위로 스크롤할 때:   before=지금 화면의 가장 오래된 메시지 id → 그보다 이전 size개
     * 받은 개수가 size보다 적으면 더 이전 메시지가 없다는 뜻
     * 1:1 방은 참여자만 조회 가능 (아니면 404)
     */
    @GetMapping("/api/rooms/{roomId}/messages")
    public List<MessageResponse> list(@PathVariable Long roomId,
                                      @RequestParam(required = false) Long before,
                                      @RequestParam(defaultValue = "" + ChatMessageService.DEFAULT_PAGE_SIZE) int size,
                                      @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, user == null ? null : user.getUsername());
        return chatMessageService.findByRoom(roomId, before, size);
    }
}

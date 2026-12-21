package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class ChatMessageApiController {

    private final ChatMessageService chatMessageService;

    /** 방에 들어갈 때 이전 대화 불러오기 */
    @GetMapping("/api/rooms/{roomId}/messages")
    public List<MessageResponse> list(@PathVariable Long roomId) {
        return chatMessageService.findByRoom(roomId);
    }
}

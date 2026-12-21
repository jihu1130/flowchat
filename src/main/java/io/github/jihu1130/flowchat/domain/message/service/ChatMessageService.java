package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatMessageService {

    private static final int MAX_LENGTH = 1000;

    private final ChatMessageRepository chatMessageRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final MemberRepository memberRepository;

    /** 방의 이전 메시지 (오래된 순) */
    public List<MessageResponse> findByRoom(Long roomId) {
        if (!chatRoomRepository.existsById(roomId)) {
            throw new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
        }
        return chatMessageRepository.findAllByRoomIdWithSender(roomId).stream()
                .map(MessageResponse::from)
                .toList();
    }

    /** 메시지 저장 후 브로드캐스트할 응답 반환. username은 로그인 정보에서 꺼낸 값 */
    @Transactional
    public MessageResponse send(String username, ChatSendRequest request) {
        String content = request.content() == null ? "" : request.content().trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("빈 메시지는 보낼 수 없습니다");
        }
        if (content.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + MAX_LENGTH + "자 이하여야 합니다");
        }

        ChatRoom room = chatRoomRepository.findById(request.roomId())
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + request.roomId()));
        Member sender = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));

        ChatMessage saved = chatMessageRepository.save(ChatMessage.create(room, sender, content));
        return MessageResponse.from(saved);
    }
}

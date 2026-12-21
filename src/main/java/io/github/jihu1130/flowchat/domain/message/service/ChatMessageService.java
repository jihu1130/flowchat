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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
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

    public static final int DEFAULT_PAGE_SIZE = 50;
    public static final int MAX_PAGE_SIZE = 100;

    /** 방의 최신 메시지 DEFAULT_PAGE_SIZE개 (오래된 순) */
    public List<MessageResponse> findByRoom(Long roomId) {
        return findByRoom(roomId, null, DEFAULT_PAGE_SIZE);
    }

    /**
     * 방의 메시지 한 페이지 (화면에 바로 쓰도록 오래된 순으로 반환).
     * @param beforeId null이면 최신 메시지부터, 값이 있으면 그 id보다 오래된 메시지
     * @param size     가져올 개수 (1 ~ MAX_PAGE_SIZE)
     */
    public List<MessageResponse> findByRoom(Long roomId, Long beforeId, int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size는 1~" + MAX_PAGE_SIZE + " 사이여야 합니다");
        }
        if (!chatRoomRepository.existsById(roomId)) {
            throw new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
        }

        Pageable limit = PageRequest.of(0, size);
        List<ChatMessage> page = new ArrayList<>((beforeId == null)
                ? chatMessageRepository.findLatest(roomId, limit)
                : chatMessageRepository.findBefore(roomId, beforeId, limit));

        // DB에서는 최신순으로 N개를 잘라 오고, 화면 표시용으로 오래된 순으로 뒤집음
        Collections.reverse(page);
        return page.stream()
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

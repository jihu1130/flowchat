package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.entity.Attachment;
import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;
import io.github.jihu1130.flowchat.domain.message.entity.HiddenMessage;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.repository.HiddenMessageRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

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
    private final AttachmentStorage attachmentStorage;
    private final HiddenMessageRepository hiddenMessageRepository;

    public static final int DEFAULT_PAGE_SIZE = 50;
    public static final int MAX_PAGE_SIZE = 100;

    /** 방의 최신 메시지 DEFAULT_PAGE_SIZE개 (오래된 순, 로그인 정보 없이 보는 경우) */
    public List<MessageResponse> findByRoom(Long roomId) {
        return findByRoom(roomId, null, DEFAULT_PAGE_SIZE, null);
    }

    public List<MessageResponse> findByRoom(Long roomId, Long beforeId, int size) {
        return findByRoom(roomId, beforeId, size, null);
    }

    /**
     * 방의 메시지 한 페이지 (화면에 바로 쓰도록 오래된 순으로 반환).
     * @param beforeId null이면 최신 메시지부터, 값이 있으면 그 id보다 오래된 메시지
     * @param size     가져올 개수 (1 ~ MAX_PAGE_SIZE)
     * @param viewerUsername 보는 사람 — 이 사람이 "나에게서 삭제"한 메시지는 빠짐 (null이면 삭제된 메시지만 빠짐)
     */
    public List<MessageResponse> findByRoom(Long roomId, Long beforeId, int size, String viewerUsername) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size는 1~" + MAX_PAGE_SIZE + " 사이여야 합니다");
        }
        if (!chatRoomRepository.existsById(roomId)) {
            throw new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
        }

        Long viewerId = viewerUsername == null ? null
                : memberRepository.findByUsername(viewerUsername).map(Member::getId).orElse(null);
        Pageable limit = PageRequest.of(0, size);
        List<ChatMessage> page = new ArrayList<>((beforeId == null)
                ? chatMessageRepository.findLatest(roomId, viewerId, limit)
                : chatMessageRepository.findBefore(roomId, beforeId, viewerId, limit));

        // DB에서는 최신순으로 N개를 잘라 오고, 화면 표시용으로 오래된 순으로 뒤집음
        Collections.reverse(page);
        return page.stream()
                .map(MessageResponse::from)
                .toList();
    }

    /** 메시지 저장 후 브로드캐스트할 응답 반환. username은 로그인 정보에서 꺼낸 값 */
    @Transactional
    public MessageResponse send(String username, ChatSendRequest request) {
        String content = validContent(request.content());

        ChatRoom room = chatRoomRepository.findById(request.roomId())
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + request.roomId()));
        Member sender = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));

        ChatMessage saved = chatMessageRepository.save(ChatMessage.create(room, sender, content));
        return MessageResponse.from(saved);
    }

    /**
     * 파일 메시지 보내기 (사진은 IMAGE로 바로 보이고, 그 밖의 파일은 FILE로 다운로드).
     * 방 접근 권한은 컨트롤러에서 먼저 확인. caption: 함께 보낼 글 (없어도 됨, 1000자 이하)
     */
    @Transactional
    public MessageResponse sendAttachment(String username, Long roomId, MultipartFile file, String caption) {
        String text = caption == null ? "" : caption.trim();
        if (text.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + MAX_LENGTH + "자 이하여야 합니다");
        }
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));
        Member sender = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));

        Attachment attachment = attachmentStorage.save(file);
        try {
            ChatMessage saved = chatMessageRepository.save(ChatMessage.createWithAttachment(room, sender, text, attachment));
            return MessageResponse.from(saved);
        } catch (RuntimeException e) {
            attachmentStorage.delete(attachment.getStoredName()); // DB 저장 실패 시 파일도 정리
            throw e;
        }
    }

    /** 첨부 파일 내려받기용 정보. 삭제됐거나 첨부가 없으면 404 */
    public Attachment findAttachment(Long roomId, Long messageId) {
        ChatMessage message = findInRoom(roomId, messageId);
        if (message.isDeleted() || !message.hasAttachment()) {
            throw new NoSuchElementException("첨부 파일이 없습니다");
        }
        return message.getAttachment();
    }

    /**
     * 내 메시지 수정.
     * @throws NoSuchElementException 없는 메시지 / 다른 방의 메시지 (404)
     * @throws AccessDeniedException  내가 보낸 메시지가 아님 (403)
     * @throws IllegalArgumentException 빈 내용, 1000자 초과, 삭제된 메시지 (400)
     */
    @Transactional
    public MessageResponse edit(String username, Long roomId, Long messageId, String newContent) {
        ChatMessage message = findMine(username, roomId, messageId);
        message.edit(validContent(newContent));
        return MessageResponse.from(message);
    }

    /**
     * 모두에게서 삭제: 내 메시지, 또는 관리자는 공개 방의 모든 메시지 (이미 삭제된 메시지면 그대로 반환).
     * 삭제된 메시지는 목록에서 빠져 누구에게도 보이지 않음.
     * 방에 들어갈 수 있는지는 컨트롤러에서 먼저 확인하므로 관리자도 남의 1:1 방 메시지는 지울 수 없음
     */
    @Transactional
    public MessageResponse delete(String username, Long roomId, Long messageId) {
        ChatMessage message = findDeletable(username, roomId, messageId);
        if (!message.isDeleted()) {
            String stored = message.delete();
            if (stored != null) {
                attachmentStorage.deleteAfterCommit(List.of(stored));
            }
        }
        return MessageResponse.from(message);
    }

    /**
     * 나에게서 삭제: 내 화면에서만 숨김 (남이 보낸 메시지도 가능, 다른 사람에게는 그대로 보임).
     * 방 접근 권한은 컨트롤러에서 먼저 확인. 이미 숨긴 메시지면 그대로 성공.
     */
    @Transactional
    public void hideForMe(String username, Long roomId, Long messageId) {
        Member me = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
        ChatMessage message = findInRoom(roomId, messageId);
        if (!hiddenMessageRepository.existsByMemberIdAndMessageId(me.getId(), message.getId())) {
            hiddenMessageRepository.save(new HiddenMessage(me, message));
        }
    }

    private ChatMessage findDeletable(String username, Long roomId, Long messageId) {
        Member me = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
        ChatMessage message = findInRoom(roomId, messageId);
        boolean moderator = me.isAdmin() && !message.getRoom().isDirect();
        if (!message.isSentBy(me.getId()) && !moderator) {
            throw new AccessDeniedException("내가 보낸 메시지만 수정·삭제할 수 있습니다");
        }
        return message;
    }

    private ChatMessage findInRoom(Long roomId, Long messageId) {
        return chatMessageRepository.findById(messageId)
                .filter(m -> m.getRoom().getId().equals(roomId)) // 주소의 방과 메시지의 방이 같아야 함
                .orElseThrow(() -> new NoSuchElementException("메시지를 찾을 수 없습니다: " + messageId));
    }

    private ChatMessage findMine(String username, Long roomId, Long messageId) {
        Member me = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
        ChatMessage message = findInRoom(roomId, messageId);
        if (!message.isSentBy(me.getId())) {
            throw new AccessDeniedException("내가 보낸 메시지만 수정·삭제할 수 있습니다");
        }
        return message;
    }

    private static String validContent(String raw) {
        String content = raw == null ? "" : raw.trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("빈 메시지는 보낼 수 없습니다");
        }
        if (content.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("메시지는 " + MAX_LENGTH + "자 이하여야 합니다");
        }
        return content;
    }
}

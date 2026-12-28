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
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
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
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Set;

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
    private final RoomMemberRepository roomMemberRepository;
    private final RoomAccessService roomAccessService;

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
        Long viewerId = viewerId(viewerUsername);
        long startId = historyStart(roomId, viewerId);
        Pageable limit = PageRequest.of(0, size);
        List<ChatMessage> page = new ArrayList<>((beforeId == null)
                ? chatMessageRepository.findLatest(roomId, viewerId, startId, limit)
                : chatMessageRepository.findBefore(roomId, beforeId, viewerId, startId, limit));

        // DB에서는 최신순으로 N개를 잘라 오고, 화면 표시용으로 오래된 순으로 뒤집음
        Collections.reverse(page);
        return page.stream()
                .map(MessageResponse::from)
                .toList();
    }

    /**
     * afterId보다 새 메시지 한 페이지 (오래된 순). 검색 결과로 대화 중간에 들어간 뒤 아래로 스크롤할 때.
     * 받은 개수가 size보다 적으면 최신 메시지까지 다 온 것
     */
    public List<MessageResponse> findAfter(Long roomId, Long afterId, int size, String viewerUsername) {
        checkPage(size);
        Long viewerId = viewerId(viewerUsername);
        return chatMessageRepository.findAfter(roomId, afterId, viewerId, historyStart(roomId, viewerId),
                        PageRequest.of(0, size)).stream()
                .map(MessageResponse::from)
                .toList();
    }

    /**
     * 특정 메시지 앞뒤 (오래된 순): 그 메시지 + 이전 size/2개 + 이후 size/2개 정도.
     * 검색 결과를 눌러 그 자리로 이동할 때. 그 메시지가 안 보이는 메시지(삭제·다른 방·나에게서 삭제·참여 전)면 404
     */
    public List<MessageResponse> findAround(Long roomId, Long messageId, int size, String viewerUsername) {
        checkPage(size);
        Long viewerId = viewerId(viewerUsername);
        long startId = historyStart(roomId, viewerId);
        int half = Math.max(1, size / 2);
        // messageId 포함해서 그 이전 (최신순으로 받아 뒤집기)
        List<ChatMessage> older = new ArrayList<>(
                chatMessageRepository.findBefore(roomId, messageId + 1, viewerId, startId, PageRequest.of(0, half + 1)));
        if (older.isEmpty() || !older.get(0).getId().equals(messageId)) {
            throw new NoSuchElementException("메시지를 찾을 수 없습니다: " + messageId);
        }
        Collections.reverse(older);
        List<ChatMessage> newer = chatMessageRepository.findAfter(roomId, messageId, viewerId, startId, PageRequest.of(0, half));
        List<ChatMessage> all = new ArrayList<>(older);
        all.addAll(newer);
        return all.stream().map(MessageResponse::from).toList();
    }

    public static final int MAX_SEARCH_LENGTH = 100;

    /**
     * 방 안 검색: 글 내용 또는 첨부 파일 이름에 검색어가 들어간 메시지 (대소문자 무시), 최신순 한 페이지.
     * 더 이전 결과는 beforeId = 받은 결과 중 가장 오래된 id. 보일 메시지만 (삭제됨·나에게서 삭제 제외)
     * @throws IllegalArgumentException 빈 검색어, 100자 초과 (400)
     */
    public List<MessageResponse> search(Long roomId, String query, Long beforeId, int size, String viewerUsername) {
        checkPage(size);
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            throw new IllegalArgumentException("검색어를 입력하세요");
        }
        if (q.length() > MAX_SEARCH_LENGTH) {
            throw new IllegalArgumentException("검색어는 " + MAX_SEARCH_LENGTH + "자 이하여야 합니다");
        }
        // % _ 는 LIKE 와일드카드라 그대로 쓰면 "모든 메시지"가 걸리므로 글자 그대로 찾도록 이스케이프
        String pattern = "%" + q.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        Long viewerId = viewerId(viewerUsername);
        return chatMessageRepository.search(roomId, pattern, beforeId == null ? Long.MAX_VALUE : beforeId,
                        viewerId, historyStart(roomId, viewerId), PageRequest.of(0, size)).stream()
                .map(MessageResponse::from)
                .toList();
    }

    /**
     * 글의 @아이디 중 실제로 멘션할 회원: 그 방 참여자(1:1 방은 두 사람, 단체방은 참여자)이고 보낸 사람 본인이 아닌 사람.
     * 참여자가 아닌 아이디는 무시 (다른 방 사람에게 알림이 가지 않게)
     */
    private List<Member> resolveMentions(ChatRoom room, Member sender, String content) {
        Set<String> names = MentionParser.usernames(content);
        if (names.isEmpty()) {
            return List.of();
        }
        List<Member> participants = room.isDirect()
                ? List.of(room.getMemberA(), room.getMemberB())
                : roomMemberRepository.findByRoomIdWithMember(room.getId()).stream().map(rm -> rm.getMember()).toList();
        return participants.stream()
                .filter(m -> !m.getId().equals(sender.getId()))
                .filter(m -> names.contains(m.getUsername().toLowerCase(Locale.ROOT)))
                .toList();
    }

    /** X로 숨겼던 사람들 목록에 방이 다시 보이게 (1:1 방: 두 사람, 단체방: 숨긴 참여자 전원) */
    private void revealHidden(ChatRoom room) {
        if (room.isDirect()) {
            room.unhideAll();
        } else {
            roomMemberRepository.unhideAll(room.getId());
        }
    }

    private void checkPage(int size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size는 1~" + MAX_PAGE_SIZE + " 사이여야 합니다");
        }
    }

    /** 이 사람에게 보이지 않는 마지막 메시지 id (참여 전 대화). 없는 방이면 404 */
    private long historyStart(Long roomId, Long viewerId) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));
        return roomAccessService.historyStart(room, viewerId);
    }

    private Long viewerId(String viewerUsername) {
        return viewerUsername == null ? null
                : memberRepository.findByUsername(viewerUsername).map(Member::getId).orElse(null);
    }

    /** 메시지 저장 후 브로드캐스트할 응답 반환. username은 로그인 정보에서 꺼낸 값 */
    @Transactional
    public MessageResponse send(String username, ChatSendRequest request) {
        String content = validContent(request.content());

        ChatRoom room = chatRoomRepository.findById(request.roomId())
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + request.roomId()));
        Member sender = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));

        revealHidden(room); // 방을 숨겼던 사람에게도 새 메시지가 오면 다시 보이게
        ChatMessage message = ChatMessage.create(room, sender, content);
        message.replaceMentions(resolveMentions(room, sender, content));
        ChatMessage saved = chatMessageRepository.save(message);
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
            revealHidden(room); // 숨긴 방도 새 메시지가 오면 다시 보이게
            ChatMessage message = ChatMessage.createWithAttachment(room, sender, text, attachment);
            message.replaceMentions(resolveMentions(room, sender, text)); // 설명 글의 멘션
            ChatMessage saved = chatMessageRepository.save(message);
            return MessageResponse.from(saved);
        } catch (RuntimeException e) {
            attachmentStorage.delete(attachment.getStoredName()); // DB 저장 실패 시 파일도 정리
            throw e;
        }
    }

    /** 첨부 파일 내려받기용 정보. 삭제됐거나, 첨부가 없거나, 참여 전 메시지면 404 */
    public Attachment findAttachment(String username, Long roomId, Long messageId) {
        ChatMessage message = findInRoom(viewerId(username), roomId, messageId);
        if (message.isDeleted() || !message.hasAttachment()) {
            throw new NoSuchElementException("첨부 파일이 없습니다");
        }
        return message.getAttachment();
    }

    /**
     * 내 메시지 수정. 고치면 멘션을 다시 계산하고, 이 메시지를 "나에게서 삭제"했던 사람에게도 다시 보이게 됨.
     * @throws NoSuchElementException 없는 메시지 / 다른 방의 메시지 (404)
     * @throws AccessDeniedException  내가 보낸 메시지가 아님 (403)
     * @throws IllegalArgumentException 빈 내용, 1000자 초과, 삭제된 메시지 (400)
     */
    @Transactional
    public MessageResponse edit(String username, Long roomId, Long messageId, String newContent) {
        ChatMessage message = findMine(username, roomId, messageId);
        String content = validContent(newContent);
        message.edit(content);
        message.replaceMentions(resolveMentions(message.getRoom(), message.getSender(), content)); // 고친 글 기준으로 다시
        // 고친 글은 새 내용이므로, 이 메시지를 "나에게서 삭제"했던 사람에게도 다시 보이게
        hiddenMessageRepository.deleteAllByMessageId(message.getId());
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
        ChatMessage message = findInRoom(me.getId(), roomId, messageId);
        if (!hiddenMessageRepository.existsByMemberIdAndMessageId(me.getId(), message.getId())) {
            hiddenMessageRepository.save(new HiddenMessage(me, message));
        }
    }

    private ChatMessage findDeletable(String username, Long roomId, Long messageId) {
        Member me = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
        ChatMessage message = findInRoom(me.getId(), roomId, messageId);
        boolean moderator = me.isAdmin() && !message.getRoom().isDirect();
        if (!message.isSentBy(me.getId()) && !moderator) {
            throw new AccessDeniedException("내가 보낸 메시지만 수정·삭제할 수 있습니다");
        }
        return message;
    }

    /** 이 사람에게 보이는 그 방의 메시지 (참여 전 메시지는 없는 메시지처럼) */
    private ChatMessage findInRoom(Long viewerId, Long roomId, Long messageId) {
        return chatMessageRepository.findById(messageId)
                .filter(m -> m.getRoom().getId().equals(roomId)) // 주소의 방과 메시지의 방이 같아야 함
                .filter(m -> m.getId() > roomAccessService.historyStart(m.getRoom(), viewerId))
                .orElseThrow(() -> new NoSuchElementException("메시지를 찾을 수 없습니다: " + messageId));
    }

    private ChatMessage findMine(String username, Long roomId, Long messageId) {
        Member me = memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
        ChatMessage message = findInRoom(me.getId(), roomId, messageId);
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

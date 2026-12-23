package io.github.jihu1130.flowchat.domain.message.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "chat_message",
        // 방별로 id 순 조회/페이징을 빠르게 (findLatest, findBefore)
        indexes = @Index(name = "idx_message_room_id", columnList = "room_id, id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 어느 방의 메시지인지 (방 1개 : 메시지 N개) */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    /** 보낸 회원 (회원 1명 : 메시지 N개) */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private Member sender;

    @Column(nullable = false, length = 1000)
    private String content;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime sentAt;

    /** 마지막으로 수정한 시각 (수정한 적 없으면 null) */
    private LocalDateTime editedAt;

    /** 삭제 여부. 삭제해도 행은 남겨 대화 흐름을 유지하고, 내용은 지움 (기존 데이터는 false) */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean deleted = false;

    /** 첨부 파일 (없으면 null). content는 첨부와 함께 보낸 설명 글 (없으면 빈 문자열) */
    @Embedded
    private Attachment attachment;

    /**
     * 이 메시지에서 멘션(@아이디)된 회원들 (그 방 참여자만, 보낸 사람 제외). message_mention 표에 저장.
     * 여러 메시지를 한꺼번에 그릴 때 회원을 메시지마다 따로 조회하지 않도록 묶어서 가져옴(BatchSize)
     */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "message_mention",
            joinColumns = @JoinColumn(name = "message_id"),
            inverseJoinColumns = @JoinColumn(name = "member_id"))
    @BatchSize(size = 100)
    private Set<Member> mentions = new LinkedHashSet<>();

    private ChatMessage(ChatRoom room, Member sender, String content) {
        this.room = room;
        this.sender = sender;
        this.content = content;
    }

    public static ChatMessage create(ChatRoom room, Member sender, String content) {
        return new ChatMessage(room, sender, content);
    }

    /** 파일 메시지. content는 함께 보낸 설명 (없으면 빈 문자열) */
    public static ChatMessage createWithAttachment(ChatRoom room, Member sender, String content, Attachment attachment) {
        ChatMessage m = new ChatMessage(room, sender, content == null ? "" : content);
        m.attachment = attachment;
        return m;
    }

    public boolean hasAttachment() {
        return attachment != null && attachment.getStoredName() != null;
    }

    public boolean isSentBy(Long memberId) {
        return sender.getId().equals(memberId);
    }

    public void edit(String newContent) {
        if (deleted) {
            throw new IllegalArgumentException("삭제된 메시지는 수정할 수 없습니다");
        }
        if (hasAttachment()) {
            throw new IllegalArgumentException("파일 메시지는 수정할 수 없습니다");
        }
        this.content = newContent;
        this.editedAt = LocalDateTime.now();
    }

    /**
     * 내용과 첨부를 지우고 삭제 표시 (원래 내용은 서버에도 남기지 않음).
     * @return 지워야 할 첨부 파일 저장 이름 (없으면 null) → 호출한 쪽에서 디스크 파일 삭제
     */
    public String delete() {
        String stored = hasAttachment() ? attachment.getStoredName() : null;
        this.deleted = true;
        this.content = "";
        this.attachment = null;
        this.mentions.clear();
        return stored;
    }

    /** 멘션된 회원을 새로 정함 (보낼 때, 수정할 때) */
    public void replaceMentions(Collection<Member> members) {
        this.mentions.clear();
        this.mentions.addAll(members);
    }

    public boolean mentions(Long memberId) {
        return mentions.stream().anyMatch(m -> m.getId().equals(memberId));
    }
}

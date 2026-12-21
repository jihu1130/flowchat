package io.github.jihu1130.flowchat.domain.message.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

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

    private ChatMessage(ChatRoom room, Member sender, String content) {
        this.room = room;
        this.sender = sender;
        this.content = content;
    }

    public static ChatMessage create(ChatRoom room, Member sender, String content) {
        return new ChatMessage(room, sender, content);
    }

    public boolean isSentBy(Long memberId) {
        return sender.getId().equals(memberId);
    }

    public void edit(String newContent) {
        if (deleted) {
            throw new IllegalArgumentException("삭제된 메시지는 수정할 수 없습니다");
        }
        this.content = newContent;
        this.editedAt = LocalDateTime.now();
    }

    /** 내용을 지우고 삭제 표시 (원래 내용은 서버에도 남기지 않음) */
    public void delete() {
        this.deleted = true;
        this.content = "";
    }
}

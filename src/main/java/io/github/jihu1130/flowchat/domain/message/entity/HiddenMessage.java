package io.github.jihu1130.flowchat.domain.message.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * "나에게서 삭제": 이 회원의 화면에서만 숨긴 메시지 (다른 사람에게는 그대로 보임).
 * 남이 보낸 메시지도 숨길 수 있음. 같은 메시지를 두 번 숨기지 않도록 (회원, 메시지) 유일.
 */
@Entity
@Table(name = "hidden_message",
        uniqueConstraints = @UniqueConstraint(name = "uk_hidden_member_message", columnNames = {"member_id", "message_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HiddenMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "message_id", nullable = false)
    private ChatMessage message;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime hiddenAt;

    public HiddenMessage(Member member, ChatMessage message) {
        this.member = member;
        this.message = message;
    }
}

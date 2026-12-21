package io.github.jihu1130.flowchat.domain.friend.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 친구 관계 1건 (두 회원 사이에 최대 1행).
 * PENDING: requester가 addressee에게 요청한 상태 / ACCEPTED: 서로 친구
 */
@Entity
@Table(name = "friendship",
        uniqueConstraints = @UniqueConstraint(name = "uk_friendship_pair", columnNames = {"requester_id", "addressee_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Friendship {

    public enum Status { PENDING, ACCEPTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 요청을 보낸 회원 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requester_id", nullable = false)
    private Member requester;

    /** 요청을 받은 회원 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "addressee_id", nullable = false)
    private Member addressee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Status status;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private Friendship(Member requester, Member addressee) {
        this.requester = requester;
        this.addressee = addressee;
        this.status = Status.PENDING;
    }

    public static Friendship request(Member requester, Member addressee) {
        return new Friendship(requester, addressee);
    }

    public void accept() {
        this.status = Status.ACCEPTED;
    }

    public boolean isPending() {
        return status == Status.PENDING;
    }

    public boolean isAccepted() {
        return status == Status.ACCEPTED;
    }

    /** 이 관계에서 memberId의 상대 회원 */
    public Member other(Long memberId) {
        return requester.getId().equals(memberId) ? addressee : requester;
    }
}

package io.github.jihu1130.flowchat.domain.room.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 방에서 내보내져 스스로는 다시 참여할 수 없는 사람. 방장이 풀어 주거나 다시 초대하면 지워짐.
 * 비공개 방에서 내보낸 것도 기록 → 그 방이 공개로 바뀌어도 참여할 수 없게
 */
@Entity
@Table(name = "room_ban",
        uniqueConstraints = @UniqueConstraint(name = "uk_room_ban", columnNames = {"room_id", "member_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomBan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /**
     * 비공개일 때 내보냈는지. 그렇다면 방이 비공개인 동안에는 방장이 아닌 참여자도 다시 초대할 수 있음.
     * 이 칸이 생기기 전의 기록은 모두 공개 방에서 내보낸 것이라 false
     */
    @ColumnDefault("false")
    @Column(nullable = false, updatable = false)
    private boolean kickedWhilePrivate = false;

    public RoomBan(ChatRoom room, Member member) {
        this.room = room;
        this.member = member;
        this.kickedWhilePrivate = !room.isPublicGroup();
    }

    /** 지금 방장이 아닌 참여자도 이 사람을 다시 초대할 수 있는지 */
    public boolean anyMemberCanInvite() {
        return kickedWhilePrivate && !room.isPublicGroup();
    }
}

package io.github.jihu1130.flowchat.domain.room.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/** 단체방 참여자 (방 1개 : 참여자 N명). 같은 방에 같은 회원은 한 번만 */
@Entity
@Table(name = "room_member",
        uniqueConstraints = @UniqueConstraint(name = "uk_room_member", columnNames = {"room_id", "member_id"}),
        indexes = @Index(name = "idx_room_member_member", columnList = "member_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomMember {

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
    private LocalDateTime joinedAt;

    public RoomMember(ChatRoom room, Member member) {
        this.room = room;
        this.member = member;
    }
}

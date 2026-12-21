package io.github.jihu1130.flowchat.domain.read.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 회원이 방에서 어디까지 읽었는지 (회원 1명 x 방 1개 = 1행).
 * lastReadMessageId 보다 id가 큰, 남이 보낸 메시지 = 안 읽은 메시지
 */
@Entity
@Table(name = "room_read_status",
        uniqueConstraints = @UniqueConstraint(name = "uk_read_member_room", columnNames = {"member_id", "room_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoomReadStatus {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", nullable = false)
    private Member member;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    @Column(nullable = false)
    private Long lastReadMessageId;

    private RoomReadStatus(Member member, ChatRoom room, Long lastReadMessageId) {
        this.member = member;
        this.room = room;
        this.lastReadMessageId = lastReadMessageId;
    }

    public static RoomReadStatus create(Member member, ChatRoom room, Long lastReadMessageId) {
        return new RoomReadStatus(member, room, lastReadMessageId);
    }

    /** 읽은 위치는 앞으로만 이동 (늦게 도착한 예전 요청이 되돌리지 못하게) */
    public void readUpTo(Long messageId) {
        if (messageId > lastReadMessageId) {
            this.lastReadMessageId = messageId;
        }
    }
}

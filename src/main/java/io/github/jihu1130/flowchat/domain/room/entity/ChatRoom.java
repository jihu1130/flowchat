package io.github.jihu1130.flowchat.domain.room.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 채팅방.
 * - GROUP: 공개 채팅방. 누구나 보고 참여, 만든 사람(owner)만 삭제
 * - DIRECT: 친구와의 1:1 비공개 방. 두 참여자(memberA, memberB)만 접근/삭제.
 *   같은 두 사람 사이에는 하나만 존재 (directKey = "작은id:큰id", unique)
 */
@Entity
@Table(name = "chat_room")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom {

    public enum Type { GROUP, DIRECT }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String name;

    /** 기존 데이터는 공개 방으로 (컬럼 추가 시 기본값) */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, columnDefinition = "varchar(10) default 'GROUP'")
    private Type type = Type.GROUP;

    /** 방을 만든 회원 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private Member owner;

    /** 1:1 방 참여자 (GROUP이면 null) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_a_id")
    private Member memberA;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_b_id")
    private Member memberB;

    /** 1:1 방 중복 방지 키 (GROUP이면 null) */
    @Column(unique = true, length = 41)
    private String directKey;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private ChatRoom(String name, Member owner) {
        this.name = name;
        this.owner = owner;
    }

    /** 공개 채팅방 */
    public static ChatRoom create(String name, Member owner) {
        return new ChatRoom(name, owner);
    }

    /** 1:1 방 (creator가 opener) */
    public static ChatRoom createDirect(Member creator, Member other) {
        ChatRoom room = new ChatRoom("1:1", creator);
        room.type = Type.DIRECT;
        room.memberA = creator;
        room.memberB = other;
        room.directKey = directKey(creator.getId(), other.getId());
        return room;
    }

    public static String directKey(Long a, Long b) {
        return Math.min(a, b) + ":" + Math.max(a, b);
    }

    public boolean isDirect() {
        return type == Type.DIRECT;
    }

    /** 이 회원이 방을 보고 참여할 수 있는지 */
    public boolean isAccessibleBy(Long memberId) {
        if (!isDirect()) {
            return true;
        }
        return memberA.getId().equals(memberId) || memberB.getId().equals(memberId);
    }

    /** 삭제 권한: 공개 방은 만든 사람, 1:1 방은 두 참여자 */
    public boolean isDeletableBy(Long memberId) {
        return isDirect() ? isAccessibleBy(memberId) : owner.getId().equals(memberId);
    }

    /** 1:1 방에서 viewer의 상대 (GROUP이면 null) */
    public Member partnerOf(Long viewerId) {
        if (!isDirect()) {
            return null;
        }
        return memberA.getId().equals(viewerId) ? memberB : memberA;
    }

    public boolean isOwnedBy(Member member) {
        return owner.getId().equals(member.getId());
    }
}

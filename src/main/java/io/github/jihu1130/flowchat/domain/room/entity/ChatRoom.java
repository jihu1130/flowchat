package io.github.jihu1130.flowchat.domain.room.entity;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 채팅방.
 * - GROUP: 단체방. 참여자(RoomMember)만 메시지를 보고 쓸 수 있음
 *   - PUBLIC(공개): "둘러보기"에 이름·인원이 보이고, 누구나 [참여]할 수 있음
 *   - PRIVATE(비공개): 참여자가 초대한 사람만. 다른 사람에게는 방이 있는지도 보이지 않음
 * - DIRECT: 친구와의 1:1 방. 두 참여자(memberA, memberB)만 접근/삭제.
 *   같은 두 사람 사이에는 하나만 존재 (directKey = "작은id:큰id", unique)
 */
@Entity
@Table(name = "chat_room")
@DynamicUpdate // 바뀐 칸만 저장 → 이름 바꾸기와 비공개 전환이 겹쳐도 서로 되돌리지 않게
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom {

    public enum Type { GROUP, DIRECT }

    public enum Visibility { PUBLIC, PRIVATE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30)
    private String name;

    /** 기존 데이터는 단체방으로 (컬럼 추가 시 기본값) */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10, columnDefinition = "varchar(10) default 'GROUP'")
    private Type type = Type.GROUP;

    /** 단체방 공개 여부. 기존 방은 공개 방으로 (1:1 방에는 의미 없음) */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @ColumnDefault("'PUBLIC'")
    @Column(nullable = false, length = 10)
    private Visibility visibility = Visibility.PUBLIC;

    /**
     * 비공개였다가 공개로 바뀔 때의 마지막 메시지 id. 이 id까지는 참여하지 않은 관리자에게 보이지 않음
     * (비공개일 때 나눈 대화). 처음부터 공개였으면 0
     */
    @ColumnDefault("0")
    @Column(nullable = false)
    private long publicSinceMessageId = 0;

    /** 방장 (처음엔 만든 회원, 방장이 나가면 가장 먼저 들어온 참여자에게 넘어감) */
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

    /**
     * 1:1 방을 각자 목록에서 숨겼는지 (X 버튼). 숨겨도 방·메시지는 그대로이고 상대 목록에는 계속 보임.
     * 새 메시지가 오거나 다시 열면 풀림. 기존 방은 숨기지 않은 상태(false)
     */
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean hiddenByA = false;

    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean hiddenByB = false;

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

    /** 단체방 (만든 사람을 참여자로 넣는 것은 서비스에서) */
    public static ChatRoom create(String name, Member owner, Visibility visibility) {
        ChatRoom room = new ChatRoom(name, owner);
        room.visibility = visibility == null ? Visibility.PRIVATE : visibility;
        return room;
    }

    /** 1:1 방 (creator가 opener) */
    public static ChatRoom createDirect(Member creator, Member other) {
        ChatRoom room = new ChatRoom("1:1", creator);
        room.type = Type.DIRECT;
        room.visibility = Visibility.PRIVATE;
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

    /** 공개 단체방인지 (둘러보기·참여 가능) */
    public boolean isPublicGroup() {
        return !isDirect() && visibility == Visibility.PUBLIC;
    }

    /** 1:1 방의 두 참여자 중 한 명인지 (단체방은 RoomMember로 판단) */
    public boolean isDirectParticipant(Long memberId) {
        return isDirect() && (memberA.getId().equals(memberId) || memberB.getId().equals(memberId));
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

    public void rename(String newName) {
        this.name = newName;
    }

    /** @param lastMessageId 지금 이 방의 마지막 메시지 id (공개로 바꿀 때만 씀) */
    public void changeVisibility(Visibility newVisibility, long lastMessageId) {
        if (visibility != Visibility.PUBLIC && newVisibility == Visibility.PUBLIC) {
            publicSinceMessageId = lastMessageId;
        }
        this.visibility = newVisibility;
    }

    public void changeOwner(Member newOwner) {
        this.owner = newOwner;
    }

    /** 1:1 방을 이 참여자 목록에서만 숨김 (참여자가 아니면 아무 일도 안 함) */
    public void hideFor(Long memberId) {
        if (!isDirect()) {
            return;
        }
        if (memberA.getId().equals(memberId)) hiddenByA = true;
        if (memberB.getId().equals(memberId)) hiddenByB = true;
    }

    public void unhideFor(Long memberId) {
        if (!isDirect()) {
            return;
        }
        if (memberA.getId().equals(memberId)) hiddenByA = false;
        if (memberB.getId().equals(memberId)) hiddenByB = false;
    }

    /** 새 메시지가 오면 두 사람 모두 목록에 다시 보이게 */
    public void unhideAll() {
        hiddenByA = false;
        hiddenByB = false;
    }

    public boolean isHiddenFor(Long memberId) {
        return isDirect() && ((memberA.getId().equals(memberId) && hiddenByA) || (memberB.getId().equals(memberId) && hiddenByB));
    }
}

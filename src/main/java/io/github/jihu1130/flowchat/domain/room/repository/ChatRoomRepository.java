package io.github.jihu1130.flowchat.domain.room.repository;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    long countByType(ChatRoom.Type type);

    long countByTypeAndVisibility(ChatRoom.Type type, ChatRoom.Visibility visibility);

    /** 전체 방 (최신순) — 테스트/관리용. 화면 목록은 findMine 사용 */
    List<ChatRoom> findAllByOrderByCreatedAtDesc();

    /** 공개 단체방만 (로그인 정보가 없는 개발용 skip-login 모드) */
    List<ChatRoom> findByTypeAndVisibilityOrderByCreatedAtDesc(ChatRoom.Type type, ChatRoom.Visibility visibility);

    List<ChatRoom> findByType(ChatRoom.Type type);

    /** 내 채팅 목록: 내가 참여한 단체방 + 내 1:1 방 중 내가 숨기지 않은 것 (최신순) */
    @Query("""
            select r from ChatRoom r
            left join fetch r.memberA ma
            left join fetch r.memberB mb
            where (r.type = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Type.GROUP
                   and exists (select 1 from RoomMember rm where rm.room = r and rm.member.id = :memberId and rm.hidden = false))
               or (ma.id = :memberId and r.hiddenByA = false)
               or (mb.id = :memberId and r.hiddenByB = false)
            order by r.createdAt desc, r.id desc
            """)
    List<ChatRoom> findMine(@Param("memberId") Long memberId);

    /** 내가 참여한 모든 방 (숨긴 1:1 방 포함) — 온라인 알림처럼 상대 화면에 보내야 하는 경우 */
    @Query("""
            select r from ChatRoom r
            left join r.memberA ma
            left join r.memberB mb
            where (r.type = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Type.GROUP
                   and exists (select 1 from RoomMember rm where rm.room = r and rm.member.id = :memberId))
               or ma.id = :memberId or mb.id = :memberId
            """)
    List<ChatRoom> findAllParticipating(@Param("memberId") Long memberId);

    /** 둘러보기: 내가 아직 참여하지 않은 공개 방 (이름 검색, 최신순). 내보내진 방은 참여할 수 없으므로 빠짐 */
    @Query("""
            select r from ChatRoom r
            join fetch r.owner
            where r.type = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Type.GROUP
              and r.visibility = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Visibility.PUBLIC
              and lower(r.name) like lower(concat('%', :query, '%'))
              and not exists (select 1 from RoomMember rm where rm.room = r and rm.member.id = :memberId)
              and not exists (select 1 from RoomBan b where b.room = r and b.member.id = :memberId)
            order by r.createdAt desc, r.id desc
            """)
    List<ChatRoom> findJoinablePublic(@Param("memberId") Long memberId, @Param("query") String query, Pageable pageable);

    Optional<ChatRoom> findByDirectKey(String directKey);
}

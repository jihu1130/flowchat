package io.github.jihu1130.flowchat.domain.room.repository;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    long countByType(ChatRoom.Type type);

    /** 전체 방 (최신순) — 테스트/관리용. 화면 목록은 findVisible 사용 */
    List<ChatRoom> findAllByOrderByCreatedAtDesc();

    /** 공개 방만 (로그인 정보가 없을 때) */
    List<ChatRoom> findByTypeOrderByCreatedAtDesc(ChatRoom.Type type);

    /** 이 회원에게 보이는 방: 공개 방 전부 + 내가 참여한 1:1 방 (최신순) */
    @Query("""
            select r from ChatRoom r
            left join fetch r.memberA ma
            left join fetch r.memberB mb
            where r.type = io.github.jihu1130.flowchat.domain.room.entity.ChatRoom.Type.GROUP
               or ma.id = :memberId or mb.id = :memberId
            order by r.createdAt desc, r.id desc
            """)
    List<ChatRoom> findVisible(@Param("memberId") Long memberId);

    Optional<ChatRoom> findByDirectKey(String directKey);
}

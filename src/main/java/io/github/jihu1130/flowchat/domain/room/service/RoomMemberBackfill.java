package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.entity.RoomMember;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 참여자 기능이 생기기 전에 만든 단체방(참여자 0명)을 한 번 채워 줌.
 * 방장 + 그 방에 메시지를 보냈거나 읽은 기록이 있는 사람 = 참여자.
 * 참여자가 이미 있는 방은 건드리지 않음 → 여러 번 실행해도 안전.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoomMemberBackfill implements ApplicationRunner {

    private final ChatRoomRepository chatRoomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final EntityManager em;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int filled = 0;
        for (ChatRoom room : chatRoomRepository.findByType(ChatRoom.Type.GROUP)) {
            if (roomMemberRepository.countByRoomId(room.getId()) > 0) {
                continue;
            }
            Set<Member> members = new LinkedHashSet<>();
            members.add(room.getOwner());
            members.addAll(em.createQuery(
                    "select distinct m.sender from ChatMessage m where m.room.id = :roomId", Member.class)
                    .setParameter("roomId", room.getId()).getResultList());
            members.addAll(em.createQuery(
                    "select distinct r.member from RoomReadStatus r where r.room.id = :roomId", Member.class)
                    .setParameter("roomId", room.getId()).getResultList());
            members.forEach(m -> roomMemberRepository.save(new RoomMember(room, m)));
            filled++;
        }
        if (filled > 0) {
            log.info("기존 단체방 {}개에 참여자 채움 (방장 + 메시지를 보냈거나 읽은 사람)", filled);
        }
    }
}

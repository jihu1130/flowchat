package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * 방 접근 권한 검사 한 곳에 모음.
 * 메시지 조회/전송, 접속자, 읽음 처리, WebSocket 구독이 모두 이걸 거침.
 *
 * 권한이 없는 1:1 방은 "없는 방"과 같은 404로 응답 → 방이 존재하는지조차 알 수 없게
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomAccessService {

    /** 접근 확인된 방 요약 (트랜잭션 밖에서도 안전하게 쓰도록 필요한 값만 담음) */
    public record RoomInfo(Long roomId, boolean direct, List<String> participantUsernames) {
    }

    private final ChatRoomRepository chatRoomRepository;
    private final MemberRepository memberRepository;

    /** 접근 가능한 방이면 요약을 돌려주고, 아니면 NoSuchElementException(404) */
    public RoomInfo requireAccess(Long roomId, String username) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> notFound(roomId));
        if (!room.isDirect()) {
            return new RoomInfo(room.getId(), false, List.of());
        }
        Member member = username == null ? null : memberRepository.findByUsername(username).orElse(null);
        if (member == null || !room.isAccessibleBy(member.getId())) {
            throw notFound(roomId);
        }
        return new RoomInfo(room.getId(), true,
                List.of(room.getMemberA().getUsername(), room.getMemberB().getUsername()));
    }

    public boolean canAccess(Long roomId, String username) {
        try {
            requireAccess(roomId, username);
            return true;
        } catch (NoSuchElementException e) {
            return false;
        }
    }

    private static NoSuchElementException notFound(Long roomId) {
        return new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
    }
}

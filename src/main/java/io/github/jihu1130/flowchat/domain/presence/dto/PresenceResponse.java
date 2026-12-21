package io.github.jihu1130.flowchat.domain.presence.dto;

import java.util.List;

/**
 * 방 접속자 정보. GET /api/rooms/{id}/online 응답이자 /topic/rooms/{id}/presence 알림.
 *
 * @param version 방마다 1씩 증가. 프론트는 더 큰 version만 반영 (REST와 알림 도착 순서가 뒤바뀌어도 안전)
 * @param members 지금 접속 중인 회원 (같은 사람이 여러 탭이어도 1명)
 * @param event   알림일 때 무슨 변화인지: JOIN / LEAVE (REST 조회는 null)
 * @param member  JOIN/LEAVE 한 회원 (REST 조회는 null)
 */
public record PresenceResponse(Long roomId, long version, List<OnlineMember> members,
                               String event, OnlineMember member) {
}

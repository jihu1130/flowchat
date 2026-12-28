package io.github.jihu1130.flowchat.domain.friend.dto;

import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDateTime;
import java.util.List;

/** 친구 기능 요청/응답 DTO 모음 */
public final class FriendDtos {

    private FriendDtos() {
    }

    /** 나와 상대의 관계 */
    public enum Relation { ME, NONE, FRIEND, SENT, RECEIVED, BLOCKED }

    /** POST /api/friends/requests */
    public record FriendRequestCreate(@NotBlank(message = "아이디를 입력하세요") String username) {
    }

    /** 아이디 검색 결과: 상대 정보 + 나와의 관계 (+ 대기 중 요청 id) */
    public record MemberSearchResponse(MemberSummary member, Relation relation, Long requestId) {
    }

    /** 대기 중 친구 요청 1건 (member = 상대) */
    public record FriendRequestResponse(Long requestId, MemberSummary member, LocalDateTime createdAt) {
    }

    /** GET /api/friends/requests */
    public record FriendRequestsResponse(List<FriendRequestResponse> received, List<FriendRequestResponse> sent) {
    }

    /**
     * 친구 관련 실시간 알림 → /user/queue/friends (당사자에게만)
     * type: REQUEST_RECEIVED / REQUEST_ACCEPTED / REQUEST_REJECTED / REQUEST_CANCELED / FRIEND_REMOVED
     *       BLOCKED / UNBLOCKED (차단·해제한 본인에게만, 다른 탭용. member = 차단한 상대)
     * member: 이 일을 한 상대
     */
    public record FriendEvent(String type, MemberSummary member) {
    }
}

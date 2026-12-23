package io.github.jihu1130.flowchat.domain.room.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** POST /api/rooms/{roomId}/members — 내 친구들을 방에 초대 */
public record InviteRequest(
        @NotEmpty(message = "초대할 친구를 선택하세요")
        @Size(max = 50, message = "한 번에 50명까지 초대할 수 있습니다")
        List<Long> friendIds
) {
}

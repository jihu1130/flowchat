package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * POST /api/rooms
 * visibility: PUBLIC(공개) / PRIVATE(비공개, 기본값)
 * inviteIds: 만들면서 바로 초대할 친구 id들 (없어도 됨)
 */
public record RoomCreateRequest(
        @NotBlank(message = "방 이름을 입력하세요")
        @Size(max = 30, message = "방 이름은 30자 이하여야 합니다")
        String name,
        ChatRoom.Visibility visibility,
        @Size(max = 50, message = "한 번에 50명까지 초대할 수 있습니다")
        List<Long> inviteIds
) {
    /** 이름만으로 만드는 비공개 방 (테스트 등에서 사용) */
    public RoomCreateRequest(String name) {
        this(name, ChatRoom.Visibility.PRIVATE, List.of());
    }

    public static RoomCreateRequest publicRoom(String name) {
        return new RoomCreateRequest(name, ChatRoom.Visibility.PUBLIC, List.of());
    }
}

package io.github.jihu1130.flowchat.domain.admin.dto;

/** 관리 화면 상단 통계 */
public record AdminStatsResponse(long members, long admins, long suspended,
                                 long publicRooms, long privateRooms, long directRooms, long messages) {
}

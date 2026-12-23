package io.github.jihu1130.flowchat.domain.admin.dto;

import java.util.List;

/** 관리자 회원 목록 한 페이지. page는 0부터 */
public record AdminMemberPage(List<AdminMemberResponse> content, int page, int size,
                              long totalElements, int totalPages) {

    public static AdminMemberPage of(List<AdminMemberResponse> all, int page, int size) {
        int totalPages = Math.max(1, (all.size() + size - 1) / size);
        int p = Math.min(Math.max(page, 0), totalPages - 1);
        int from = p * size;
        return new AdminMemberPage(all.subList(from, Math.min(from + size, all.size())), p, size, all.size(), totalPages);
    }
}

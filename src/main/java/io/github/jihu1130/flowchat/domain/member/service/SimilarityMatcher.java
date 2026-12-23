package io.github.jihu1130.flowchat.domain.member.service;

import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;

/**
 * 검색어와 문자열(아이디/닉네임)이 얼마나 비슷한지 판정. 대소문자 무시.
 *
 * 비슷한 순서 (위가 더 비슷함):
 *   1. EXACT    완전히 같음            abcd ← abcd
 *   2. PREFIX   검색어로 시작          abcd ← abc  (남은 글자가 적을수록 위)
 *   3. CONTAINS 검색어를 포함          xabcd ← abc (앞쪽에 있을수록 위)
 *   4. SIMILAR  오타 허용 (몇 글자 다름) abcd ← abd (다른 글자 수가 적을수록 위)
 *
 * SIMILAR는 "검색어 ↔ 문자열의 일부분" 편집 거리(글자 추가/삭제/변경 횟수)로 판단.
 * 허용하는 거리는 검색어 길이에 비례: 1~2자 0, 3~4자 1, 5~7자 2, 8자 이상 3.
 */
public final class SimilarityMatcher {

    private SimilarityMatcher() {
    }

    public enum Tier { EXACT, PREFIX, CONTAINS, SIMILAR }

    /**
     * 비교 결과. 작을수록 더 비슷함 (COMPARATOR 기준).
     * distance: 일부분과의 편집 거리, position: CONTAINS는 시작 위치 / SIMILAR는 아이디 전체와의 편집 거리
     */
    public record Match(Tier tier, int distance, int position, int lengthDiff) {
    }

    public static final Comparator<Match> COMPARATOR = Comparator
            .comparing(Match::tier)
            .thenComparingInt(Match::distance)
            .thenComparingInt(Match::position)
            .thenComparingInt(Match::lengthDiff);

    /** 비슷하지 않으면 empty */
    public static Optional<Match> match(String query, String target) {
        if (query == null || target == null) {
            return Optional.empty();
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        String t = target.toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return Optional.empty();
        }
        int lengthDiff = Math.abs(t.length() - q.length());
        if (t.equals(q)) {
            return Optional.of(new Match(Tier.EXACT, 0, 0, 0));
        }
        if (t.startsWith(q)) {
            return Optional.of(new Match(Tier.PREFIX, 0, 0, lengthDiff));
        }
        int index = t.indexOf(q);
        if (index >= 0) {
            return Optional.of(new Match(Tier.CONTAINS, 0, index, lengthDiff));
        }
        int maxDistance = allowedDistance(q.length());
        if (maxDistance == 0) {
            return Optional.empty();
        }
        int best = substringDistance(q, t);
        if (best > maxDistance) {
            return Optional.empty();
        }
        // 같은 거리라면 아이디 전체가 검색어와 덜 다른 쪽이 먼저 (abd: abcd → admin 순)
        return Optional.of(new Match(Tier.SIMILAR, best, editDistance(q, t), lengthDiff));
    }

    static int allowedDistance(int queryLength) {
        if (queryLength <= 2) return 0;
        if (queryLength <= 4) return 1;
        if (queryLength <= 7) return 2;
        return 3;
    }

    /**
     * 검색어 q를 t의 "어느 부분"과 맞춰 볼 때의 최소 편집 거리 (Sellers 알고리즘).
     * 일반 편집 거리와 달리 t의 앞뒤 남는 글자는 세지 않음 → 긴 아이디 안의 비슷한 부분도 찾음.
     */
    static int substringDistance(String q, String t) {
        return distance(q, t, true);
    }

    /** 일반 편집 거리 (문자열 전체끼리) */
    static int editDistance(String q, String t) {
        return distance(q, t, false);
    }

    /** freeEnds=true면 t의 앞뒤 남는 글자는 비용 없음 (Sellers), false면 일반 Levenshtein */
    private static int distance(String q, String t, boolean freeEnds) {
        int[] prev = new int[q.length() + 1];
        int[] cur = new int[q.length() + 1];
        for (int i = 0; i <= q.length(); i++) {
            prev[i] = i;
        }
        int best = prev[q.length()];
        for (int j = 1; j <= t.length(); j++) {
            cur[0] = freeEnds ? 0 : j; // freeEnds: t의 어디서 시작해도 비용 없음
            for (int i = 1; i <= q.length(); i++) {
                int cost = q.charAt(i - 1) == t.charAt(j - 1) ? 0 : 1;
                cur[i] = Math.min(Math.min(cur[i - 1] + 1, prev[i] + 1), prev[i - 1] + cost);
            }
            best = freeEnds ? Math.min(best, cur[q.length()]) : cur[q.length()];
            int[] tmp = prev;
            prev = cur;
            cur = tmp;
        }
        return best;
    }
}

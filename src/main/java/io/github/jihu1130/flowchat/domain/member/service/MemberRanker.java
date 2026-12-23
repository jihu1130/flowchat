package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.service.SimilarityMatcher.Match;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 회원 목록을 검색어와 비슷한 순서로 정렬 (친구 검색, 관리자 회원 검색 공용).
 * 비슷하지 않은 회원은 빠짐. 비슷한 정도가 같으면 아이디 순.
 *
 * 비교는 메모리에서 함 (회원 수가 많아지면 DB 전문 검색/색인으로 바꾸는 게 좋음).
 */
public final class MemberRanker {

    private MemberRanker() {
    }

    private record Ranked(Member member, Match match) {
    }

    /** @param includeNickname true면 닉네임도 비교해서 더 비슷한 쪽으로 판정 */
    public static List<Member> rank(Collection<Member> members, String query, boolean includeNickname) {
        return members.stream()
                .map(m -> bestMatch(m, query, includeNickname).map(match -> new Ranked(m, match)))
                .flatMap(Optional::stream)
                .sorted(Comparator.comparing(Ranked::match, SimilarityMatcher.COMPARATOR)
                        .thenComparing(r -> r.member().getUsername()))
                .map(Ranked::member)
                .toList();
    }

    private static Optional<Match> bestMatch(Member m, String query, boolean includeNickname) {
        Stream<Optional<Match>> candidates = includeNickname
                ? Stream.of(SimilarityMatcher.match(query, m.getUsername()), SimilarityMatcher.match(query, m.getNickname()))
                : Stream.of(SimilarityMatcher.match(query, m.getUsername()));
        return candidates.flatMap(Optional::stream).min(SimilarityMatcher.COMPARATOR);
    }
}

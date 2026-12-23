package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.member.service.SimilarityMatcher;
import io.github.jihu1130.flowchat.domain.member.service.SimilarityMatcher.Match;
import io.github.jihu1130.flowchat.domain.member.service.SimilarityMatcher.Tier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 아이디 비슷한 정도 판정 (스프링 없이 단위 테스트) */
class SimilarityMatcherTest {

    private static Match m(String query, String target) {
        return SimilarityMatcher.match(query, target).orElseThrow();
    }

    @Test
    @DisplayName("같음 / 앞부분 / 포함 / 오타를 구분한다 (대소문자 무시)")
    void tiers() {
        assertThat(m("abcd", "ABCD").tier()).isEqualTo(Tier.EXACT);
        assertThat(m("abc", "abcd").tier()).isEqualTo(Tier.PREFIX);
        assertThat(m("bcd", "abcd").tier()).isEqualTo(Tier.CONTAINS);
        assertThat(m("abd", "abcd").tier()).isEqualTo(Tier.SIMILAR);
        assertThat(m("abd", "abcd").distance()).isEqualTo(1);
    }

    @Test
    @DisplayName("긴 아이디 안의 비슷한 부분도 찾는다 (abd → abcdefgh)")
    void similarInsideLongerId() {
        assertThat(SimilarityMatcher.match("abd", "abcdefgh")).isPresent();
        assertThat(SimilarityMatcher.match("jihu", "my_jhu99")).isPresent(); // 한 글자 빠짐
    }

    @Test
    @DisplayName("너무 다르면 제외, 1~2자 검색어는 오타를 허용하지 않는다")
    void rejectsUnrelated() {
        assertThat(SimilarityMatcher.match("abd", "xyz")).isEmpty();
        assertThat(SimilarityMatcher.match("ab", "ax")).isEmpty();
        assertThat(SimilarityMatcher.match("ab", "xaby")).isPresent(); // 포함은 됨
        assertThat(SimilarityMatcher.match("  ", "abc")).isEmpty();
    }

    @Test
    @DisplayName("더 비슷할수록 앞: 같음 < 앞부분(짧은 것 먼저) < 포함 < 오타")
    void ordering() {
        var c = SimilarityMatcher.COMPARATOR;
        assertThat(c.compare(m("abc", "abc"), m("abc", "abcd"))).isNegative();
        assertThat(c.compare(m("abc", "abcd"), m("abc", "abcdef"))).isNegative();
        assertThat(c.compare(m("abc", "abcdef"), m("abc", "xabc"))).isNegative();
        assertThat(c.compare(m("abc", "xabc"), m("abc", "abxd"))).isNegative();
    }
}

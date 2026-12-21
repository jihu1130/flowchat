package io.github.jihu1130.flowchat.domain.friend;

import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.Relation;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class FriendServiceTest {

    @Autowired FriendService friendService;
    @Autowired MemberService memberService;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
    }

    private Long requestIdReceivedBy(String username) {
        return friendService.requests(username).received().get(0).requestId();
    }

    @Test
    @DisplayName("요청 → 상대의 받은 요청 / 나의 보낸 요청에 보이고, 상대에게 REQUEST_RECEIVED 알림")
    void sendRequest() {
        var notice = friendService.sendRequest("alice", "bob");

        assertThat(notice.toUsername()).isEqualTo("bob");
        assertThat(notice.event().type()).isEqualTo("REQUEST_RECEIVED");
        assertThat(friendService.requests("bob").received()).extracting(r -> r.member().username()).containsExactly("alice");
        assertThat(friendService.requests("alice").sent()).extracting(r -> r.member().username()).containsExactly("bob");
        assertThat(friendService.friends("alice")).isEmpty();
    }

    @Test
    @DisplayName("수락하면 서로 친구가 되고, 요청한 사람에게 REQUEST_ACCEPTED 알림")
    void accept() {
        friendService.sendRequest("alice", "bob");

        var notice = friendService.accept("bob", requestIdReceivedBy("bob"));

        assertThat(notice.toUsername()).isEqualTo("alice");
        assertThat(notice.event().type()).isEqualTo("REQUEST_ACCEPTED");
        assertThat(friendService.friends("alice")).extracting(MemberSummary::username).containsExactly("bob");
        assertThat(friendService.friends("bob")).extracting(MemberSummary::username).containsExactly("alice");
        assertThat(friendService.requests("bob").received()).isEmpty();
    }

    @Test
    @DisplayName("요청을 받은 사람만 수락할 수 있다 (보낸 사람/제3자 불가)")
    void accept_onlyAddressee() {
        friendService.sendRequest("alice", "bob");
        Long requestId = requestIdReceivedBy("bob");

        assertThatThrownBy(() -> friendService.accept("alice", requestId)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> friendService.accept("carol", requestId)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("서로 요청하면(상대가 이미 요청해 둔 상태) 바로 친구가 된다")
    void mutualRequest_autoAccept() {
        friendService.sendRequest("alice", "bob");

        var notice = friendService.sendRequest("bob", "alice");

        assertThat(notice.event().type()).isEqualTo("REQUEST_ACCEPTED");
        assertThat(friendService.friends("alice")).extracting(MemberSummary::username).containsExactly("bob");
    }

    @Test
    @DisplayName("거절(받은 사람) / 취소(보낸 사람)하면 요청이 사라진다. 제3자는 불가")
    void decline() {
        friendService.sendRequest("alice", "bob");
        Long id1 = requestIdReceivedBy("bob");
        assertThatThrownBy(() -> friendService.decline("carol", id1)).isInstanceOf(AccessDeniedException.class);

        assertThat(friendService.decline("bob", id1).event().type()).isEqualTo("REQUEST_REJECTED");
        assertThat(friendService.requests("alice").sent()).isEmpty();

        friendService.sendRequest("alice", "bob");
        assertThat(friendService.decline("alice", requestIdReceivedBy("bob")).event().type()).isEqualTo("REQUEST_CANCELED");
        assertThat(friendService.requests("bob").received()).isEmpty();
    }

    @Test
    @DisplayName("자기 자신, 이미 친구, 중복 요청, 없는 아이디는 거부")
    void sendRequest_invalid() {
        assertThatThrownBy(() -> friendService.sendRequest("alice", "alice")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> friendService.sendRequest("alice", "nobody")).isInstanceOf(NoSuchElementException.class);

        friendService.sendRequest("alice", "bob");
        assertThatThrownBy(() -> friendService.sendRequest("alice", "bob"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("이미 친구 요청을 보냈습니다");

        friendService.accept("bob", requestIdReceivedBy("bob"));
        assertThatThrownBy(() -> friendService.sendRequest("bob", "alice"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("이미 친구입니다");
    }

    @Test
    @DisplayName("친구 삭제하면 양쪽 목록에서 사라지고 상대에게 FRIEND_REMOVED")
    void remove() {
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", requestIdReceivedBy("bob"));
        Long bobId = memberService.getMe("bob").id();

        var notice = friendService.remove("alice", bobId);

        assertThat(notice.toUsername()).isEqualTo("bob");
        assertThat(notice.event().type()).isEqualTo("FRIEND_REMOVED");
        assertThat(friendService.friends("alice")).isEmpty();
        assertThat(friendService.friends("bob")).isEmpty();
    }

    @Test
    @DisplayName("검색 결과에 나와의 관계가 표시된다")
    void search_relation() {
        assertThat(friendService.search("alice", "alice").relation()).isEqualTo(Relation.ME);
        assertThat(friendService.search("alice", "bob").relation()).isEqualTo(Relation.NONE);

        friendService.sendRequest("alice", "bob");
        assertThat(friendService.search("alice", "bob").relation()).isEqualTo(Relation.SENT);
        assertThat(friendService.search("bob", "alice").relation()).isEqualTo(Relation.RECEIVED);
        assertThat(friendService.search("bob", "alice").requestId()).isNotNull();

        friendService.accept("bob", requestIdReceivedBy("bob"));
        assertThat(friendService.search("alice", "bob").relation()).isEqualTo(Relation.FRIEND);

        assertThatThrownBy(() -> friendService.search("alice", "nobody")).isInstanceOf(NoSuchElementException.class);
    }
}

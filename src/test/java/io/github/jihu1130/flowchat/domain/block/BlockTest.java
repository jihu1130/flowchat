package io.github.jihu1130.flowchat.domain.block;

import io.github.jihu1130.flowchat.domain.block.service.BlockService;
import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.MemberSearchResponse;
import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.Relation;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import io.github.jihu1130.flowchat.domain.room.service.SendBlockedException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 사용자 차단: alice가 bob을 차단 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BlockTest {

    @Autowired MockMvc mvc;
    @Autowired BlockService blockService;
    @Autowired FriendService friendService;
    @Autowired MemberService memberService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired RoomAccessService roomAccessService;

    Long aliceId;
    Long bobId;
    Long dm;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bobby", "밥", "password123"));
        aliceId = memberService.getMe("alice").id();
        bobId = memberService.getMe("bobby").id();
        friendService.sendRequest("alice", "bobby");
        friendService.accept("bobby", friendService.requests("bobby").received().get(0).requestId());
        dm = chatRoomService.openDirect("alice", bobId).forMe().id();
    }

    private String sendDisabled(String username) {
        return chatRoomService.findAll(username).stream().filter(r -> r.id().equals(dm)).findFirst().orElseThrow().sendDisabled();
    }

    @Test
    @DisplayName("차단하면 친구가 끊기고, 둘 다 1:1 방에 보낼 수 없다. 상대에게는 차단 사실이 드러나지 않는다")
    void block() {
        var notices = blockService.block("alice", bobId);

        assertThat(notices).extracting(n -> n.toUsername() + ":" + n.event().type())
                .containsExactly("bobby:FRIEND_REMOVED", "alice:BLOCKED");
        assertThat(friendService.areFriends(aliceId, bobId)).isFalse();
        assertThat(blockService.blocked("alice")).extracting(MemberSummary::username).containsExactly("bobby");
        assertThatThrownBy(() -> roomAccessService.requireMember(dm, "alice")).isInstanceOf(SendBlockedException.class);
        assertThatThrownBy(() -> roomAccessService.requireMember(dm, "bobby")).isInstanceOf(SendBlockedException.class)
                .hasMessageNotContaining("차단");
        assertThat(roomAccessService.canAccess(dm, "bobby")).isTrue(); // 지난 대화는 볼 수 있음
        assertThat(sendDisabled("alice")).isEqualTo("BLOCKED_BY_ME");
        assertThat(sendDisabled("bobby")).isNull();
        assertThat(blockService.block("alice", bobId)).isEmpty(); // 두 번 눌러도 그대로
    }

    @Test
    @DisplayName("차단 중에는 서로 친구 요청 불가. 검색: 나를 차단한 사람은 안 나오고, 내가 차단한 사람은 BLOCKED")
    void friendAndSearch() {
        blockService.block("alice", bobId);

        assertThatThrownBy(() -> friendService.sendRequest("alice", "bobby")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> friendService.sendRequest("bobby", "alice")).isInstanceOf(NoSuchElementException.class);
        assertThat(friendService.search("alice", "bobby")).extracting(MemberSearchResponse::relation).containsExactly(Relation.BLOCKED);
        assertThat(friendService.search("bobby", "alice")).isEmpty();
    }

    @Test
    @DisplayName("해제하면 다시 보낼 수 있지만 친구는 다시 요청해야 한다")
    void unblock() {
        blockService.block("alice", bobId);
        blockService.unblock("alice", bobId);

        assertThatCode(() -> roomAccessService.requireMember(dm, "bobby")).doesNotThrowAnyException();
        assertThat(sendDisabled("alice")).isNull();
        assertThat(friendService.areFriends(aliceId, bobId)).isFalse();
        assertThat(blockService.unblock("alice", bobId)).isEmpty();
    }

    @Test
    @DisplayName("단체방은 그대로 쓸 수 있다")
    void groupUnaffected() {
        Long group = chatRoomService.create(RoomCreateRequest.publicRoom("모임"), "alice").room().id();
        chatRoomService.join(group, "bobby");
        blockService.block("alice", bobId);

        assertThatCode(() -> roomAccessService.requireMember(group, "bobby")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("API: 차단 204·목록·해제, 나 자신 400·없는 회원 404, 차단당하면 예전 메시지 수정도 403(삭제는 가능)")
    void api() throws Exception {
        Long message = chatMessageService.send("bobby", new ChatSendRequest(dm, "예전 글")).id();
        mvc.perform(block(aliceId)).andExpect(status().isBadRequest());
        mvc.perform(block(999_999L)).andExpect(status().isNotFound());
        mvc.perform(block(bobId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/blocks").with(user("alice"))).andExpect(jsonPath("$[0].username").value("bobby"));

        String url = "/api/rooms/" + dm + "/messages/" + message;
        mvc.perform(patch(url).with(user("bobby")).contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"새 글\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/rooms/" + dm + "/messages/attachments").file("file", "x".getBytes()).with(user("bobby")))
                .andExpect(status().isForbidden());
        mvc.perform(delete(url).with(user("bobby"))).andExpect(status().isOk());

        mvc.perform(delete("/api/blocks/" + bobId).with(user("alice"))).andExpect(status().isNoContent());
        assertThat(blockService.blocked("alice")).isEqualTo(List.of());
    }

    private org.springframework.test.web.servlet.RequestBuilder block(Long id) {
        return post("/api/blocks").with(user("alice")).contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":" + id + "}");
    }
}

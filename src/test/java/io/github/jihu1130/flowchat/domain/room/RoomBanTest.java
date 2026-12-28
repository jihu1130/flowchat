package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.member.service.WithdrawalService;
import io.github.jihu1130.flowchat.domain.room.dto.PublicRoomResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 공개 방에서 내보낸 사람의 재참여 막기: 방장 alice가 carol을 내보냄. bobby는 다른 참여자. 모두 carol과 친구 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomBanTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatRoomRepository chatRoomRepository;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @Autowired WithdrawalService withdrawalService;

    Long room;
    Long carolId;

    @BeforeEach
    void setUp() {
        for (String name : new String[]{"alice", "bobby", "carol"}) {
            memberService.signup(new SignupRequest(name, name, "password123"));
        }
        carolId = memberService.getMe("carol").id();
        for (String friend : new String[]{"alice", "bobby"}) {
            friendService.sendRequest("carol", friend);
            friendService.accept(friend, friendService.requests(friend).received().get(0).requestId());
        }
        friendService.sendRequest("alice", "bobby");
        friendService.accept("bobby", friendService.requests("bobby").received().get(0).requestId());
        room = chatRoomService.create(RoomCreateRequest.publicRoom("공개"), "alice").room().id();
        chatRoomService.join(room, "bobby");
        chatRoomService.join(room, "carol");
        chatRoomService.kick(room, "alice", carolId);
    }

    @Test
    @DisplayName("내보내면 다시 참여할 수 없고 둘러보기에도 안 나온다. 스스로 나간 사람은 다시 참여할 수 있다")
    void cannotRejoin() {
        assertThatThrownBy(() -> chatRoomService.join(room, "carol")).isInstanceOf(AccessDeniedException.class);
        assertThat(chatRoomService.browse("carol", "")).extracting(PublicRoomResponse::id).doesNotContain(room);

        chatRoomService.leave(room, "bobby");
        assertThat(chatRoomService.join(room, "bobby").added()).containsExactly("bobby");
    }

    @Test
    @DisplayName("다른 참여자는 다시 초대할 수 없고, 방장이 초대하면 풀린다 (그 뒤 나갔다 들어와도 됨)")
    void onlyOwnerInvites() {
        assertThatThrownBy(() -> chatRoomService.invite(room, "bobby", List.of(carolId))).isInstanceOf(AccessDeniedException.class);

        assertThat(chatRoomService.invite(room, "alice", List.of(carolId)).added()).containsExactly("carol");
        assertThat(chatRoomService.bans(room, "alice")).isEmpty();
        chatRoomService.leave(room, "carol");
        assertThat(chatRoomService.join(room, "carol").added()).containsExactly("carol");
    }

    @Test
    @DisplayName("비공개 방에서 내보낸 사람은 비공개인 동안 다른 참여자도 다시 초대할 수 있고, 초대하면 기록이 지워진다")
    void privateRoom_anyMemberInvites() {
        Long secret = privateRoomWithoutCarol();

        assertThat(chatRoomService.invite(secret, "bobby", List.of(carolId)).added()).containsExactly("carol");
        assertThat(chatRoomService.bans(secret, "alice")).isEmpty();
        chatRoomService.leave(secret, "carol");
        chatRoomService.changeVisibility(secret, "alice", ChatRoom.Visibility.PUBLIC);
        assertThat(chatRoomService.join(secret, "carol").added()).containsExactly("carol"); // 스스로 나간 것이므로 막히지 않음
    }

    @Test
    @DisplayName("비공개 방에서 내보낸 사람은 공개로 바뀐 뒤 참여할 수 없고 방장만 초대·해제할 수 있다")
    void kickedWhilePrivate_thenPublic() {
        Long secret = privateRoomWithoutCarol();
        chatRoomService.changeVisibility(secret, "alice", ChatRoom.Visibility.PUBLIC);

        assertThatThrownBy(() -> chatRoomService.join(secret, "carol")).isInstanceOf(AccessDeniedException.class);
        assertThat(chatRoomService.browse("carol", "비공개")).isEmpty();
        assertThatThrownBy(() -> chatRoomService.invite(secret, "bobby", List.of(carolId))).isInstanceOf(AccessDeniedException.class);
        assertThat(chatRoomService.bans(secret, "alice")).extracting(MemberSummary::id).containsExactly(carolId);

        chatRoomService.unban(secret, "alice", carolId);
        assertThat(chatRoomService.join(secret, "carol").added()).containsExactly("carol");
    }

    @Test
    @DisplayName("공개 방에서 내보낸 사람은 비공개로 바꿔도 여전히 방장만 초대할 수 있다")
    void kickedWhilePublic_thenPrivate() {
        chatRoomService.changeVisibility(room, "alice", ChatRoom.Visibility.PRIVATE);

        assertThatThrownBy(() -> chatRoomService.invite(room, "bobby", List.of(carolId))).isInstanceOf(AccessDeniedException.class);
        assertThat(chatRoomService.invite(room, "alice", List.of(carolId)).added()).containsExactly("carol");
    }

    /** 비공개 방 (방장 alice, 참여자 bobby)에서 carol을 내보낸 상태 */
    private Long privateRoomWithoutCarol() {
        Long secret = chatRoomService.create(new RoomCreateRequest("비공개"), "alice").room().id();
        Long bobbyId = memberService.getMe("bobby").id();
        chatRoomService.invite(secret, "alice", List.of(carolId, bobbyId));
        chatRoomService.kick(secret, "alice", carolId);
        return secret;
    }

    @Test
    @DisplayName("API: 목록·해제는 방장만. 풀면 다시 참여할 수 있고, 또 내보내면 다시 막힌다")
    void api() throws Exception {
        String bans = "/api/rooms/" + room + "/bans";
        mvc.perform(post("/api/rooms/" + room + "/join").with(user("carol"))).andExpect(status().isForbidden());
        mvc.perform(get(bans).with(user("bobby"))).andExpect(status().isForbidden());
        mvc.perform(delete(bans + "/" + carolId).with(user("carol"))).andExpect(status().isForbidden());
        mvc.perform(get(bans).with(user("alice"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].username").value("carol"));

        mvc.perform(delete(bans + "/" + carolId).with(user("alice"))).andExpect(status().isNoContent());
        mvc.perform(delete(bans + "/" + carolId).with(user("alice"))).andExpect(status().isNoContent()); // 두 번 눌러도 그대로
        mvc.perform(post("/api/rooms/" + room + "/join").with(user("carol"))).andExpect(status().isOk());

        chatRoomService.kick(room, "alice", carolId);
        assertThat(chatRoomService.bans(room, "alice")).extracting(MemberSummary::id).containsExactly(carolId);
    }

    @Test
    @DisplayName("내보낸 기록이 있어도 방 삭제가 되고, 내보내진 사람이 탈퇴하면 기록도 사라진다")
    void cleanup() {
        withdrawalService.withdraw("carol", "password123");
        assertThat(chatRoomService.bans(room, "alice")).isEmpty();

        chatRoomService.kick(room, "alice", memberService.getMe("bobby").id());
        chatRoomService.delete(room, "alice");
        chatRoomRepository.flush();
        assertThat(chatRoomRepository.existsById(room)).isFalse();
    }
}

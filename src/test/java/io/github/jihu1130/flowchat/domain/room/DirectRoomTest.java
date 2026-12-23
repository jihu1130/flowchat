package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 1:1 방: 친구만 열 수 있고, 두 참여자 외에는 보이지도/읽히지도/쓰이지도 않아야 함 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DirectRoomTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired RoomAccessService roomAccessService;
    @Autowired ReadStatusService readStatusService;
    @Autowired FriendService friendService;
    @Autowired MemberService memberService;

    Long aliceId;
    Long bobId;
    Long carolId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        aliceId = memberService.getMe("alice").id();
        bobId = memberService.getMe("bob").id();
        carolId = memberService.getMe("carol").id();
        // alice ↔ bob 친구
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
    }

    private Long openAliceBob() {
        return chatRoomService.openDirect("alice", bobId).forMe().id();
    }

    @Test
    @DisplayName("친구와 1:1 방을 열면 각자 기준 상대가 partner로 보이고, 다시 열면 같은 방")
    void openDirect() {
        var first = chatRoomService.openDirect("alice", bobId);
        assertThat(first.created()).isTrue();
        assertThat(first.forMe().type()).isEqualTo("DIRECT");
        assertThat(first.forMe().partner().username()).isEqualTo("bob");
        assertThat(first.forPartner().partner().username()).isEqualTo("alice");

        var again = chatRoomService.openDirect("bob", aliceId); // 반대쪽에서 열어도
        assertThat(again.created()).isFalse();
        assertThat(again.forMe().id()).isEqualTo(first.forMe().id());
    }

    @Test
    @DisplayName("친구가 아니면 1:1 방을 열 수 없다")
    void openDirect_notFriend() {
        assertThatThrownBy(() -> chatRoomService.openDirect("alice", carolId)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chatRoomService.openDirect("alice", aliceId)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("방 목록: 1:1 방은 두 참여자에게만, 공개 방은 참여한 사람에게만 (skip-login 목록엔 공개 방)")
    void visibility() {
        Long dm = openAliceBob();
        Long group = chatRoomService.create(RoomCreateRequest.publicRoom("공개방"), "carol").room().id();
        chatRoomService.join(group, "alice");

        assertThat(chatRoomService.findAll("alice")).extracting(RoomResponse::id).contains(dm, group);
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(dm).doesNotContain(group);
        assertThat(chatRoomService.findAll("carol")).extracting(RoomResponse::id).contains(group).doesNotContain(dm);
        assertThat(chatRoomService.findAll()).extracting(RoomResponse::id).contains(group).doesNotContain(dm);
    }

    @Test
    @DisplayName("접근 검사: 제3자에게 1:1 방은 '없는 방'(404)")
    void access() {
        Long dm = openAliceBob();

        assertThat(roomAccessService.canAccess(dm, "alice")).isTrue();
        assertThat(roomAccessService.canAccess(dm, "bob")).isTrue();
        assertThat(roomAccessService.canAccess(dm, "carol")).isFalse();
        assertThat(roomAccessService.canAccess(dm, null)).isFalse();
        assertThatThrownBy(() -> readStatusService.markRead("carol", dm, 1L)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("안 읽은 수: 남의 1:1 방 메시지는 세지 않는다")
    void unread_excludesOthersDirect() {
        Long dm = openAliceBob();
        chatMessageService.send("alice", new ChatSendRequest(dm, "비밀 이야기"));

        assertThat(readStatusService.unreadCounts("bob")).containsEntry(dm, 1L);
        assertThat(readStatusService.unreadCounts("carol")).doesNotContainKey(dm);
    }

    @Test
    @DisplayName("1:1 방 X: 누른 사람 목록에서만 숨기고, 상대 목록·메시지·접근은 그대로. 제3자는 404")
    void hideDirect() {
        Long dm = openAliceBob();
        chatMessageService.send("alice", new ChatSendRequest(dm, "안녕"));
        assertThatThrownBy(() -> chatRoomService.delete(dm, "carol")).isInstanceOf(NoSuchElementException.class);

        var hidden = chatRoomService.delete(dm, "bob");
        assertThat(hidden.hiddenOnly()).isTrue();
        assertThat(hidden.participantUsernames()).containsExactly("bob"); // 알림은 나에게만

        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).doesNotContain(dm);
        assertThat(chatRoomService.findAll("alice")).extracting(RoomResponse::id).contains(dm);
        assertThat(roomAccessService.canAccess(dm, "alice")).isTrue();
        assertThat(roomAccessService.canAccess(dm, "bob")).isTrue(); // 숨겼을 뿐 방은 그대로
        assertThat(chatMessageService.findByRoom(dm, null, 50, "bob")).hasSize(1); // 메시지도 그대로
    }

    @Test
    @DisplayName("숨긴 1:1 방은 새 메시지가 오거나(누가 보내든) 친구 목록에서 다시 열면 다시 보인다")
    void hiddenDirect_reappears() {
        Long dm = openAliceBob();
        chatRoomService.delete(dm, "bob");

        chatMessageService.send("alice", new ChatSendRequest(dm, "다시 연락해요"));
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(dm);

        chatRoomService.delete(dm, "bob");
        chatRoomService.openDirect("bob", aliceId); // bob이 친구 목록에서 다시 열기
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(dm);

        // 둘 다 숨겨도 방은 남아 있고, 다시 열면 같은 방
        chatRoomService.delete(dm, "alice");
        chatRoomService.delete(dm, "bob");
        assertThat(chatRoomService.openDirect("alice", bobId).forMe().id()).isEqualTo(dm);
    }

    @Test
    @DisplayName("API: 제3자는 1:1 방 메시지/접속자/읽음/삭제 모두 404, 참여자는 정상")
    void api_outsiderGets404() throws Exception {
        Long dm = openAliceBob();
        Long msgId = chatMessageService.send("alice", new ChatSendRequest(dm, "안녕")).id();

        mvc.perform(get("/api/rooms/" + dm + "/messages").with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/rooms/" + dm + "/presence").with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(put("/api/rooms/" + dm + "/read").with(user("carol"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"messageId\":" + msgId + "}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/rooms/" + dm).with(user("carol"))).andExpect(status().isNotFound());

        mvc.perform(get("/api/rooms/" + dm + "/messages").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].content").value("안녕"));
    }

    @Test
    @DisplayName("API: POST /api/rooms/direct — 새 방 201, 기존 방 200, 친구 아니면 403")
    void api_openDirect() throws Exception {
        mvc.perform(post("/api/rooms/direct").with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"friendId\":" + bobId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("DIRECT"))
                .andExpect(jsonPath("$.partner.username").value("bob"));

        mvc.perform(post("/api/rooms/direct").with(user("bob"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"friendId\":" + aliceId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partner.username").value("alice"));

        mvc.perform(post("/api/rooms/direct").with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"friendId\":" + carolId + "}"))
                .andExpect(status().isForbidden());
    }
}

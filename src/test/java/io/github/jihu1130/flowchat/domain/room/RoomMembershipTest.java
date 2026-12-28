package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.presence.OnlineRegistry;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.PublicRoomResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomMemberResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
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

import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 단체방 공개/비공개, 둘러보기·참여, 초대, 나가기, 내보내기 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomMembershipTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired RoomAccessService roomAccessService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired ReadStatusService readStatusService;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @Autowired ChatRoomRepository chatRoomRepository;
    @Autowired OnlineRegistry onlineRegistry;

    Long bobId;
    Long carolId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        bobId = memberService.getMe("bob").id();
        carolId = memberService.getMe("carol").id();
        // alice ↔ bob 친구 (carol은 아무와도 친구 아님)
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
    }

    private Long privateRoom(String name) {
        return chatRoomService.create(new RoomCreateRequest(name), "alice").room().id();
    }

    private Long publicRoom(String name) {
        return chatRoomService.create(RoomCreateRequest.publicRoom(name), "alice").room().id();
    }

    // ---------- 비공개 방 ----------

    @Test
    @DisplayName("비공개 방: 초대받지 않은 사람에게는 목록·둘러보기·접근 모두 '없는 방'")
    void privateRoom_invisible() {
        Long room = privateRoom("우리끼리");

        assertThat(chatRoomService.findAll("carol")).extracting(RoomResponse::id).doesNotContain(room);
        assertThat(chatRoomService.browse("carol", "")).extracting(PublicRoomResponse::id).doesNotContain(room);
        assertThatThrownBy(() -> roomAccessService.requireAccess(room, "carol")).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> chatRoomService.join(room, "carol")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("만들 때 친구를 함께 초대할 수 있고, 친구가 아니면 초대할 수 없다")
    void create_withInvites() {
        var created = chatRoomService.create(
                new RoomCreateRequest("스터디", ChatRoom.Visibility.PRIVATE, List.of(bobId)), "alice");

        assertThat(created.invitedUsernames()).containsExactly("bob");
        assertThat(created.room().memberCount()).isEqualTo(2);
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(created.room().id());

        assertThatThrownBy(() -> chatRoomService.create(
                new RoomCreateRequest("x", ChatRoom.Visibility.PRIVATE, List.of(carolId)), "alice"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("초대: 참여자가 자기 친구를 초대. 이미 참여한 사람은 건너뛰고, 참여자가 아니면 초대할 수 없다")
    void invite() {
        Long room = privateRoom("우리끼리");

        var change = chatRoomService.invite(room, "alice", List.of(bobId, bobId));
        assertThat(change.added()).containsExactly("bob");
        assertThat(chatRoomService.invite(room, "alice", List.of(bobId)).added()).isEmpty();
        assertThat(roomAccessService.canAccess(room, "bob")).isTrue();

        assertThatThrownBy(() -> chatRoomService.invite(room, "carol", List.of(bobId)))
                .isInstanceOf(NoSuchElementException.class);
    }

    // ---------- 공개 방 ----------

    @Test
    @DisplayName("공개 방: 둘러보기에 이름·인원만 보이고, 참여 전에는 메시지를 볼 수 없다(403)")
    void publicRoom_browseThenJoin() {
        Long room = publicRoom("자유채팅");
        chatMessageService.send("alice", new ChatSendRequest(room, "안녕"));

        assertThat(chatRoomService.findAll("carol")).extracting(RoomResponse::id).doesNotContain(room);
        assertThat(chatRoomService.browse("carol", "자유")).singleElement()
                .satisfies(r -> {
                    assertThat(r.id()).isEqualTo(room);
                    assertThat(r.memberCount()).isEqualTo(1);
                    assertThat(r.ownerNickname()).isEqualTo("앨리스");
                });
        assertThat(chatRoomService.browse("carol", "없는이름")).isEmpty();
        assertThatThrownBy(() -> roomAccessService.requireAccess(room, "carol")).isInstanceOf(AccessDeniedException.class);

        var joined = chatRoomService.join(room, "carol");
        assertThat(joined.memberCount()).isEqualTo(2);
        assertThat(roomAccessService.canAccess(room, "carol")).isTrue();
        assertThat(chatRoomService.findAll("carol")).extracting(RoomResponse::id).contains(room);
        assertThat(chatRoomService.browse("carol", "")).extracting(PublicRoomResponse::id).doesNotContain(room);
        assertThat(chatRoomService.join(room, "carol").added()).isEmpty(); // 두 번 참여해도 그대로
    }

    @Test
    @DisplayName("안 읽은 수는 참여한 방에서 참여한 뒤의 메시지만 센다")
    void unread_onlyJoined() {
        Long room = publicRoom("자유채팅");
        chatMessageService.send("alice", new ChatSendRequest(room, "1"));

        assertThat(readStatusService.unreadCounts("carol")).doesNotContainKey(room);
        chatRoomService.join(room, "carol");
        assertThat(readStatusService.unreadCounts("carol")).doesNotContainKey(room);
        chatMessageService.send("alice", new ChatSendRequest(room, "2"));
        assertThat(readStatusService.unreadCounts("carol")).containsEntry(room, 1L);
    }

    @Test
    @DisplayName("관리자는 공개 방을 참여 없이 볼 수 있지만 메시지를 보내려면 참여해야 하고, 비공개 방은 볼 수 없다")
    void admin_publicOnly() {
        Long pub = publicRoom("공개");
        Long priv = privateRoom("비공개");

        assertThat(roomAccessService.canAccess(pub, "admin")).isTrue();
        assertThatThrownBy(() -> roomAccessService.requireMember(pub, "admin")).isInstanceOf(AccessDeniedException.class);
        assertThat(roomAccessService.canAccess(priv, "admin")).isFalse();
    }

    // ---------- 나가기 / 내보내기 ----------

    @Test
    @DisplayName("방장이 나가면 가장 먼저 들어온 참여자가 방장, 마지막 사람이 나가면 방 삭제")
    void leave() {
        Long room = publicRoom("자유채팅");
        chatRoomService.join(room, "bob");
        chatRoomService.join(room, "carol");

        var change = chatRoomService.leave(room, "alice");
        assertThat(change.ownerId()).isEqualTo(bobId);
        assertThat(change.remaining()).containsExactlyInAnyOrder("bob", "carol");
        assertThat(roomAccessService.canAccess(room, "alice")).isFalse();

        chatRoomService.leave(room, "bob");
        var last = chatRoomService.leave(room, "carol");
        assertThat(last.roomDeleted()).isTrue();
        assertThat(chatRoomRepository.existsById(room)).isFalse();
    }

    @Test
    @DisplayName("내보내기: 방장만, 나 자신은 불가, 내보내진 사람은 더 이상 접근할 수 없다")
    void kick() {
        Long room = publicRoom("자유채팅");
        chatRoomService.join(room, "bob");
        chatRoomService.join(room, "carol");

        assertThatThrownBy(() -> chatRoomService.kick(room, "bob", carolId)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chatRoomService.kick(room, "alice", memberService.getMe("alice").id()))
                .isInstanceOf(IllegalArgumentException.class);

        var change = chatRoomService.kick(room, "alice", carolId);
        assertThat(change.removed()).isEqualTo("carol");
        assertThat(roomAccessService.canAccess(room, "carol")).isFalse();
        assertThat(chatRoomService.members(room)).extracting(RoomMemberResponse::username).containsExactly("alice", "bob");
    }

    // ---------- API ----------

    @Test
    @DisplayName("API: 만들기(공개 범위), 둘러보기, 참여, 참여자 목록, 나가기")
    void api() throws Exception {
        mvc.perform(post("/api/rooms").with(user("alice")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"공개방\",\"visibility\":\"PUBLIC\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.visibility").value("PUBLIC"))
                .andExpect(jsonPath("$.memberCount").value(1));
        Long room = chatRoomService.findAll("alice").get(0).id();

        mvc.perform(get("/api/rooms/public").with(user("carol")))
                .andExpect(jsonPath("$[0].name").value("공개방"));
        mvc.perform(get("/api/rooms/" + room + "/messages").with(user("carol")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/rooms/" + room + "/join").with(user("carol")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(2));
        mvc.perform(get("/api/rooms/" + room + "/members").with(user("carol")))
                .andExpect(jsonPath("$[0].username").value("alice"))
                .andExpect(jsonPath("$[0].owner").value(true));
        mvc.perform(post("/api/rooms/" + room + "/leave").with(user("carol")))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/rooms/" + room + "/messages").with(user("carol")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("API: 비공개 방은 만든 뒤 친구 초대, 초대받지 않은 사람은 404")
    void api_private() throws Exception {
        Long room = privateRoom("우리끼리");
        mvc.perform(post("/api/rooms/" + room + "/members").with(user("alice")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"friendIds\":[" + bobId + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberCount").value(2));
        mvc.perform(get("/api/rooms/" + room + "/messages").with(user("bob"))).andExpect(status().isOk());
        mvc.perform(get("/api/rooms/" + room + "/messages").with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/rooms/" + room + "/join").with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/rooms/" + room + "/members/" + bobId).with(user("carol"))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("API: 읽음 위치는 참여자만 볼 수 있다 (비공개 방 바깥 사람은 404)")
    void reads_api() throws Exception {
        Long room = privateRoom("우리끼리");
        chatRoomService.invite(room, "alice", List.of(bobId));
        mvc.perform(get("/api/rooms/" + room + "/reads").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/rooms/" + room + "/reads").with(user("carol")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("API: 방 참여자의 온라인/오프라인 — 온라인 먼저, 온라인 수와 전체 수")
    void presence_api() throws Exception {
        Long room = publicRoom("자유채팅");
        chatRoomService.join(room, "bob");
        chatRoomService.join(room, "carol");
        onlineRegistry.connect("s-bob", "bob"); // bob만 앱을 열어 둔 상태

        mvc.perform(get("/api/rooms/" + room + "/presence").with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onlineCount").value(1))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.members[0].username").value("bob"))
                .andExpect(jsonPath("$.members[0].online").value(true))
                .andExpect(jsonPath("$.members[1].online").value(false));
        onlineRegistry.disconnect("s-bob");

        Long priv = privateRoom("비공개");
        mvc.perform(get("/api/rooms/" + priv + "/presence").with(user("carol")))
                .andExpect(status().isNotFound());
    }

    // ---------- 숨기기 (X) ----------

    @Test
    @DisplayName("단체방 X: 내 목록에서만 빠지고 참여·인원·접근은 그대로, 다른 사람 목록에도 그대로")
    void hideGroup() {
        Long room = publicRoom("자유채팅");
        chatRoomService.join(room, "bob");

        var hidden = chatRoomService.hide(room, "bob");
        assertThat(hidden.username()).isEqualTo("bob");

        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).doesNotContain(room);
        assertThat(chatRoomService.findAll("alice")).extracting(RoomResponse::id).contains(room);
        assertThat(roomAccessService.canAccess(room, "bob")).isTrue();
        assertThat(chatRoomService.members(room)).extracting(RoomMemberResponse::username).contains("bob");
        assertThat(chatRoomService.findAll("alice").get(0).memberCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("숨긴 단체방은 새 메시지가 오거나, 다시 초대받거나, 공개 방에 다시 참여하면 다시 보인다")
    void hiddenGroup_reappears() {
        Long room = privateRoom("우리끼리");
        chatRoomService.invite(room, "alice", List.of(bobId));

        chatRoomService.hide(room, "bob");
        chatMessageService.send("alice", new ChatSendRequest(room, "회의 언제?"));
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(room);

        chatRoomService.hide(room, "bob");
        assertThat(chatRoomService.invite(room, "alice", List.of(bobId)).added()).containsExactly("bob"); // 다시 보이게 된 사람
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).contains(room);

        Long pub = publicRoom("공개");
        chatRoomService.join(pub, "carol");
        chatRoomService.hide(pub, "carol");
        chatRoomService.join(pub, "carol");
        assertThat(chatRoomService.findAll("carol")).extracting(RoomResponse::id).contains(pub);
    }

    @Test
    @DisplayName("API: POST /hide — 1:1 방·단체방 모두 204, 참여하지 않은 방은 404")
    void hide_api() throws Exception {
        Long room = privateRoom("우리끼리");
        mvc.perform(post("/api/rooms/" + room + "/hide").with(user("alice"))).andExpect(status().isNoContent());
        mvc.perform(post("/api/rooms/" + room + "/hide").with(user("carol"))).andExpect(status().isNotFound());

        Long dm = chatRoomService.openDirect("alice", bobId).forMe().id();
        mvc.perform(post("/api/rooms/" + dm + "/hide").with(user("bob"))).andExpect(status().isNoContent());
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).doesNotContain(dm);
        assertThat(chatRoomService.findAll("alice")).extracting(RoomResponse::id).contains(dm).doesNotContain(room); // alice는 room을 숨겼음
    }
}

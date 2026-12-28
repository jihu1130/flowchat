package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.message.service.LastMessageService;
import io.github.jihu1130.flowchat.domain.read.dto.ReadPosition;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.PublicRoomResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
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
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 공개·비공개 전환과 참여 전 대화 숨기기.
 * 비공개 방: 방장 alice, 참여자 bobby. "옛 글"이 있음. carol은 나중에 들어옴. admin은 관리자
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomVisibilityTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired LastMessageService lastMessageService;
    @Autowired ReadStatusService readStatusService;
    @Autowired RoomAccessService roomAccessService;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @MockitoBean SimpMessagingTemplate messagingTemplate;

    Long room;
    Long old;
    Long oldFile;
    Long carolId;

    @BeforeEach
    void setUp() {
        for (String name : new String[]{"alice", "bobby", "carol"}) {
            memberService.signup(new SignupRequest(name, name, "password123"));
        }
        carolId = memberService.getMe("carol").id();
        for (String friend : new String[]{"bobby", "carol"}) {
            friendService.sendRequest("alice", friend);
            friendService.accept(friend, friendService.requests(friend).received().get(0).requestId());
        }
        room = chatRoomService.create(new RoomCreateRequest("비밀 모임"), "alice").room().id();
        chatRoomService.invite(room, "alice", List.of(memberService.getMe("bobby").id()));
        old = send("alice", "옛 글 @bobby");
        oldFile = chatMessageService.sendAttachment("alice", room,
                new MockMultipartFile("file", "옛파일.txt", "text/plain", "x".getBytes()), null).id();
    }

    private Long send(String from, String text) {
        return chatMessageService.send(from, new ChatSendRequest(room, text)).id();
    }

    private List<Long> seenBy(String username) {
        return chatMessageService.findByRoom(room, null, 50, username).stream().map(MessageResponse::id).toList();
    }

    private ResultActions change(String username, String visibility) throws Exception {
        return mvc.perform(put("/api/rooms/" + room + "/visibility").with(user(username))
                .contentType(MediaType.APPLICATION_JSON).content("{\"visibility\":\"" + visibility + "\"}"));
    }

    private void openAndJoin(String username) throws Exception {
        change("alice", "PUBLIC").andExpect(status().isOk());
        chatRoomService.join(room, username);
    }

    @Test
    @DisplayName("방장이 공개로 바꾸면 둘러보기에 나오고, 비공개로 바꾸면 빠지고 참여할 수 없다. 바뀔 때만 참여자에게 알린다")
    void switching() throws Exception {
        change("bobby", "PUBLIC").andExpect(status().isForbidden());
        change("carol", "PUBLIC").andExpect(status().isNotFound()); // 비공개 방은 있는지도 알리지 않음
        change("alice", "아무거나").andExpect(status().isBadRequest());
        assertThat(chatRoomService.browse("carol", "비밀")).isEmpty();

        change("alice", "PUBLIC").andExpect(status().isOk()).andExpect(jsonPath("$.visibility").value("PUBLIC"));
        change("alice", "PUBLIC").andExpect(status().isOk()); // 이미 공개 → 알리지 않음
        assertThat(chatRoomService.browse("carol", "비밀")).extracting(PublicRoomResponse::id).containsExactly(room);
        Long aliceId = memberService.getMe("alice").id();
        verify(messagingTemplate, times(1)).convertAndSendToUser("bobby", "/queue/rooms", RoomEvent.visibilityChanged(room, "PUBLIC", aliceId));
        verify(messagingTemplate, never()).convertAndSendToUser(eq("carol"), any(), any());

        change("alice", "PRIVATE").andExpect(status().isOk());
        assertThat(chatRoomService.browse("carol", "비밀")).isEmpty();
        mvc.perform(post("/api/rooms/" + room + "/join").with(user("carol"))).andExpect(status().isNotFound());
        assertThat(seenBy("bobby")).containsExactly(old, oldFile); // 참여자는 그대로
    }

    @Test
    @DisplayName("1:1 방은 바꿀 수 없다")
    void directRoom() throws Exception {
        room = chatRoomService.openDirect("alice", carolId).forMe().id();
        change("alice", "PUBLIC").andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("새 참여자에게 참여 전 대화는 목록·이동·검색·첨부·나에게서 삭제 어디서도 없는 메시지다")
    void hiddenEverywhere() throws Exception {
        openAndJoin("carol");
        Long fresh = send("alice", "새 글");

        assertThat(seenBy("carol")).containsExactly(fresh);
        assertThat(seenBy("bobby")).containsExactly(old, oldFile, fresh);

        String base = "/api/rooms/" + room + "/messages";
        mvc.perform(get(base + "?before=" + fresh).with(user("carol"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(base + "?after=0").with(user("carol"))).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(base + "?around=" + old).with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(get(base + "/search?query=글").with(user("carol")))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(fresh));
        mvc.perform(get(base + "/search?query=옛파일").with(user("carol"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(base + "/" + oldFile + "/attachment").with(user("carol"))).andExpect(status().isNotFound());
        mvc.perform(get(base + "/" + oldFile + "/attachment").with(user("bobby"))).andExpect(status().isOk());
        mvc.perform(delete(base + "/" + old + "/for-me").with(user("carol"))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("안 읽은 수·마지막 메시지·읽음 위치도 참여한 뒤부터 센다")
    void countsFromJoin() throws Exception {
        openAndJoin("carol");
        RoomResponse mine = chatRoomService.findAll("carol").get(0);
        assertThat(mine.unreadCount()).isZero();
        assertThat(mine.lastMessage()).isNull();
        assertThat(readStatusService.readPositions(room, Set.of("carol")))
                .containsExactly(new ReadPosition(room, carolId, oldFile)); // 옛 메시지의 "안 읽은 사람"에 들지 않음

        Long fresh = send("alice", "@carol 어서 와");
        mine = chatRoomService.findAll("carol").get(0);
        assertThat(mine.unreadCount()).isEqualTo(1);
        assertThat(mine.mentionCount()).isEqualTo(1);
        assertThat(mine.lastMessage().id()).isEqualTo(fresh);
        assertThat(chatRoomService.findAll("bobby").get(0).unreadCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("옛 메시지를 고치거나 지워도 새 참여자에게는 아무것도 알리지 않는다")
    void changingOldMessage() throws Exception {
        openAndJoin("carol");
        chatMessageService.edit("alice", room, old, "고친 옛 글 @carol @bobby");

        var canSee = roomAccessService.messageAudience(room, old).orElseThrow();
        assertThat(canSee.test("bobby")).isTrue();
        assertThat(canSee.test("carol")).isFalse();
        assertThat(canSee.test("admin")).isFalse(); // 비공개였을 때의 글
        List<String> all = List.of("alice", "bobby", "carol");
        assertThat(readStatusService.unreadAfterChange(room, old, memberService.getMe("alice").id(), all)).containsOnlyKeys("bobby");
        assertThat(chatRoomService.findAll("carol").get(0).mentionCount()).isZero();
        assertThat(lastMessageService.afterChange(room, oldFile, all)).containsOnlyKeys("alice", "bobby");
    }

    @Test
    @DisplayName("참여 뒤의 유일한 글이 지워지면 새 참여자의 마지막 메시지는 옛 글이 아니라 없음이다")
    void lastMessageDeleted() throws Exception {
        openAndJoin("carol");
        Long fresh = send("alice", "새 글");
        assertThat(roomAccessService.messageAudience(room, fresh)).isEmpty(); // 모두 볼 수 있음
        chatMessageService.delete("alice", room, fresh);

        var changed = lastMessageService.afterChange(room, fresh, List.of("bobby", "carol"));
        assertThat(changed.get("carol")).isEqualTo(LastMessageChangedEvent.of(room, null));
        assertThat(changed.get("bobby").lastMessage().id()).isEqualTo(oldFile);
    }

    @Test
    @DisplayName("비공개 방에 초대된 사람, 나갔다 다시 들어온 사람에게도 그 전 대화는 보이지 않는다")
    void inviteAndRejoin() throws Exception {
        chatRoomService.invite(room, "alice", List.of(carolId));
        assertThat(seenBy("carol")).isEmpty();
        Long mine = send("carol", "안녕");
        assertThat(seenBy("carol")).containsExactly(mine);

        chatRoomService.leave(room, "carol");
        chatRoomService.invite(room, "alice", List.of(carolId));
        assertThat(seenBy("carol")).isEmpty();
    }

    @Test
    @DisplayName("관리자는 공개로 바뀐 뒤의 대화만 볼 수 있고(참여해도 같음), 비공개였을 때의 메시지는 지울 수도 없다")
    void adminSeesOnlyPublicPart() throws Exception {
        change("alice", "PUBLIC").andExpect(status().isOk());
        Long fresh = send("alice", "공개 글");

        assertThat(seenBy("admin")).containsExactly(fresh);
        mvc.perform(delete("/api/rooms/" + room + "/messages/" + old).with(user("admin"))).andExpect(status().isNotFound());
        chatRoomService.join(room, "admin");
        assertThat(seenBy("admin")).containsExactly(fresh);
    }
}

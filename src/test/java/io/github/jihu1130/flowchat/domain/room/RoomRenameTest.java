package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 단체방 이름 바꾸기: PATCH /api/rooms/{id} */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomRenameTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @MockitoBean SimpMessagingTemplate messagingTemplate;

    Long aliceId;
    Long room;

    @BeforeEach
    void setUp() {
        for (String name : new String[]{"alice", "bob", "carol"}) {
            memberService.signup(new SignupRequest(name, name, "password123"));
        }
        aliceId = memberService.getMe("alice").id();
        room = chatRoomService.create(RoomCreateRequest.publicRoom("스터디"), "alice").room().id();
        chatRoomService.join(room, "bob");
    }

    private ResultActions rename(Long roomId, String username, String name) throws Exception {
        return mvc.perform(patch("/api/rooms/" + roomId).with(user(username))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + name + "\"}"));
    }

    private String nameSeenBy(String username) {
        return chatRoomService.findAll(username).stream().filter(r -> r.id().equals(room)).findFirst().orElseThrow().name();
    }

    @Test
    @DisplayName("방장이 바꾸면 앞뒤 공백을 떼고 저장, 참여자에게만 ROOM_RENAMED")
    void ownerRenames() throws Exception {
        rename(room, "alice", "  자바 스터디 ").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("자바 스터디"))
                .andExpect(jsonPath("$.memberCount").value(2));

        assertThat(nameSeenBy("bob")).isEqualTo("자바 스터디");
        RoomEvent event = RoomEvent.renamed(room, "자바 스터디", aliceId);
        verify(messagingTemplate).convertAndSendToUser("alice", ChatRoomApiController.USER_ROOM_QUEUE, event);
        verify(messagingTemplate).convertAndSendToUser("bob", ChatRoomApiController.USER_ROOM_QUEUE, event);
        verify(messagingTemplate, never()).convertAndSendToUser(eq("carol"), anyString(), any());
    }

    @Test
    @DisplayName("방장이 아니면 403, 비공개 방 바깥 사람은 404, 이름은 그대로")
    void othersCannot() throws Exception {
        rename(room, "bob", "바꿈").andExpect(status().isForbidden());
        rename(room, "carol", "바꿈").andExpect(status().isForbidden());
        Long secret = chatRoomService.create(new RoomCreateRequest("비밀"), "alice").room().id();
        rename(secret, "carol", "바꿈").andExpect(status().isNotFound());

        assertThat(nameSeenBy("alice")).isEqualTo("스터디");
        verify(messagingTemplate, never()).convertAndSendToUser(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("빈 이름·30자 초과·1:1 방은 400, 같은 이름이면 200이지만 알리지 않음")
    void validation() throws Exception {
        rename(room, "alice", "   ").andExpect(status().isBadRequest());
        rename(room, "alice", "가".repeat(31)).andExpect(status().isBadRequest());
        rename(room, "alice", "스터디").andExpect(status().isOk());

        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
        Long direct = chatRoomService.openDirect("alice", memberService.getMe("bob").id()).forMe().id();
        rename(direct, "alice", "바꿈").andExpect(status().isBadRequest());

        verify(messagingTemplate, never()).convertAndSendToUser(anyString(), anyString(), any());
    }
}

package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 방 안 메시지 검색 + 검색 결과로 이동(around) + 아래로 이어 보기(after) */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MessageSearchTest {

    @Autowired MockMvc mvc;
    @Autowired ChatMessageService chatMessageService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;

    Long roomId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        roomId = chatRoomService.create(RoomCreateRequest.publicRoom("방"), "alice").room().id();
        chatRoomService.join(roomId, "bob");
    }

    private MessageResponse send(String user, String text) {
        return chatMessageService.send(user, new ChatSendRequest(roomId, text));
    }

    private static List<String> contents(List<MessageResponse> list) {
        return list.stream().map(MessageResponse::content).toList();
    }

    @Test
    @DisplayName("검색: 글 내용에 검색어가 들어간 메시지를 최신순으로 (대소문자 무시)")
    void search_content() {
        send("alice", "내일 회의 몇 시?");
        send("bob", "점심 뭐 먹지");
        send("bob", "회의는 3시에 해요");
        send("alice", "Spring 공부");

        assertThat(contents(chatMessageService.search(roomId, "회의", null, 20, "alice")))
                .containsExactly("회의는 3시에 해요", "내일 회의 몇 시?");
        assertThat(contents(chatMessageService.search(roomId, "spring", null, 20, "alice")))
                .containsExactly("Spring 공부");
        assertThat(chatMessageService.search(roomId, "없는말", null, 20, "alice")).isEmpty();
    }

    @Test
    @DisplayName("검색: %, _ 는 와일드카드가 아니라 글자 그대로 찾는다")
    void search_escapesWildcards() {
        send("alice", "할인 50% 쿠폰");
        send("alice", "아무 말");
        send("alice", "file_name.txt");

        assertThat(contents(chatMessageService.search(roomId, "%", null, 20, "alice"))).containsExactly("할인 50% 쿠폰");
        assertThat(contents(chatMessageService.search(roomId, "_", null, 20, "alice"))).containsExactly("file_name.txt");
    }

    @Test
    @DisplayName("검색: 삭제된 메시지와 나에게서 삭제한 메시지는 나오지 않는다")
    void search_excludesDeletedAndHidden() {
        MessageResponse deleted = send("alice", "비밀 이야기 1");
        MessageResponse hidden = send("alice", "비밀 이야기 2");
        send("alice", "비밀 이야기 3");
        chatMessageService.delete("alice", roomId, deleted.id());
        chatMessageService.hideForMe("bob", roomId, hidden.id());

        assertThat(contents(chatMessageService.search(roomId, "비밀", null, 20, "bob"))).containsExactly("비밀 이야기 3");
        assertThat(contents(chatMessageService.search(roomId, "비밀", null, 20, "alice")))
                .containsExactly("비밀 이야기 3", "비밀 이야기 2");
    }

    @Test
    @DisplayName("검색: before로 이전 결과를 이어서 받는다, 빈 검색어·100자 초과는 400")
    void search_pagingAndValidation() {
        for (int i = 1; i <= 5; i++) {
            send("alice", "사과 " + i);
        }
        List<MessageResponse> first = chatMessageService.search(roomId, "사과", null, 2, "alice");
        assertThat(contents(first)).containsExactly("사과 5", "사과 4");
        List<MessageResponse> next = chatMessageService.search(roomId, "사과", first.get(1).id(), 2, "alice");
        assertThat(contents(next)).containsExactly("사과 3", "사과 2");

        assertThatThrownBy(() -> chatMessageService.search(roomId, "  ", null, 20, "alice"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chatMessageService.search(roomId, "가".repeat(101), null, 20, "alice"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("이동(around): 그 메시지와 앞뒤를 오래된 순으로, 없는 메시지는 404 / 이어 보기(after)")
    void around_and_after() {
        List<MessageResponse> sent = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            sent.add(send("alice", "m" + i));
        }
        Long target = sent.get(4).id(); // m5

        assertThat(contents(chatMessageService.findAround(roomId, target, 4, "alice")))
                .containsExactly("m3", "m4", "m5", "m6", "m7");
        assertThat(contents(chatMessageService.findAfter(roomId, sent.get(6).id(), 2, "alice")))
                .containsExactly("m8", "m9");

        Long otherRoom = chatRoomService.create(new RoomCreateRequest("다른방"), "alice").room().id();
        Long elsewhere = chatMessageService.send("alice", new ChatSendRequest(otherRoom, "다른 방")).id();
        assertThatThrownBy(() -> chatMessageService.findAround(roomId, elsewhere, 4, "alice"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("API: 검색은 파일 이름도 찾고, 참여하지 않은 사람은 403, around와 before를 같이 쓰면 400")
    void api() throws Exception {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};
        mvc.perform(multipart("/api/rooms/" + roomId + "/messages/attachments")
                        .file(new MockMultipartFile("file", "회의록_12월.png", "image/png", png)).with(user("alice")))
                .andExpect(status().isCreated());
        MessageResponse m = send("bob", "안녕");

        mvc.perform(get("/api/rooms/" + roomId + "/messages/search").param("query", "회의록").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].attachment.name").value("회의록_12월.png"));
        mvc.perform(get("/api/rooms/" + roomId + "/messages/search").param("query", "안녕").with(user("carol")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/rooms/" + roomId + "/messages").param("around", m.id().toString()).with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].content").value("안녕"));
        mvc.perform(get("/api/rooms/" + roomId + "/messages")
                        .param("around", m.id().toString()).param("before", m.id().toString()).with(user("bob")))
                .andExpect(status().isBadRequest());
    }
}

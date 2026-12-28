package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.admin.SessionKicker;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** 로그인 끊기: 진짜 서버를 띄우고 로그인 두 개(기기 두 대)와 WebSocket으로 확인 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:signout;MODE=MySQL") // 다른 테스트의 DB와 섞이지 않게
class OtherSessionsSignOutTest {

    @Value("${local.server.port}") int port;
    @Autowired MemberService memberService;
    @Autowired SessionKicker sessionKicker;

    final HttpClient http = HttpClient.newHttpClient();
    String username;

    @BeforeEach
    void setUp() {
        username = "s" + System.nanoTime() % 1_000_000_000L;
        memberService.signup(new SignupRequest(username, "세션", "password123"));
    }

    @Test
    @DisplayName("비밀번호를 바꾸면 다른 로그인은 HTTP·WebSocket 모두 끊기고, 바꾼 쪽은 그대로")
    void changePassword_signsOutOthers() throws Exception {
        String mine = login("password123");
        String other = login("password123");
        Socket mySocket = new Socket(mine);
        Socket otherSocket = new Socket(other);

        assertThat(changePassword(mine, "password123", "newpassword1")).isEqualTo(204);

        assertThat(otherSocket.frames.poll(5, TimeUnit.SECONDS)).contains("SIGNED_OUT").contains("비밀번호가 변경되었습니다");
        assertThat(otherSocket.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1008);
        assertThat(getRooms(other)).isEqualTo(302); // 로그인 화면으로

        assertThat(getRooms(mine)).isEqualTo(200);
        assertThat(mySocket.closed).isNotDone();
        assertThat(mySocket.frames).isEmpty();
    }

    @Test
    @DisplayName("현재 비밀번호가 틀리면 아무 로그인도 끊지 않는다")
    void wrongPassword_keepsAll() throws Exception {
        String mine = login("password123");
        String other = login("password123");

        assertThat(changePassword(mine, "wrong-pw", "newpassword1")).isEqualTo(400);

        assertThat(getRooms(mine)).isEqualTo(200);
        assertThat(getRooms(other)).isEqualTo(200);
    }

    @Test
    @DisplayName("관리자가 끊으면(정지·권한 변경) 모든 로그인의 WebSocket도 서버가 닫는다")
    void kick_closesAll() throws Exception {
        Socket first = new Socket(login("password123"));
        Socket second = new Socket(login("password123"));

        sessionKicker.kick(username, "정지");

        for (Socket s : new Socket[]{first, second}) {
            assertThat(s.frames.poll(5, TimeUnit.SECONDS)).contains("SIGNED_OUT");
            assertThat(s.closed.get(5, TimeUnit.SECONDS)).isEqualTo(1008);
        }
    }

    // ---------- 도우미 ----------

    /** 로그인하고 세션 쿠키를 돌려줌 */
    private String login(String password) throws Exception {
        var page = http.send(request("/login", null).build(), HttpResponse.BodyHandlers.ofString());
        Matcher csrf = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(page.body());
        assertThat(csrf.find()).isTrue();
        String form = "username=" + username + "&password=" + password
                + "&_csrf=" + URLEncoder.encode(csrf.group(1), StandardCharsets.UTF_8);
        var result = http.send(request("/login", cookie(page))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(result.headers().firstValue("Location").orElse("")).endsWith("/chat.html");
        return cookie(result);
    }

    private int changePassword(String cookie, String current, String next) throws Exception {
        String body = "{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}";
        return http.send(request("/api/me/password", cookie).header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private int getRooms(String cookie) throws Exception {
        return http.send(request("/api/rooms", cookie).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder request(String path, String cookie) {
        var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        return cookie == null ? builder : builder.header("Cookie", cookie);
    }

    private static String cookie(HttpResponse<?> response) {
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
    }

    /** STOMP로 접속해 계정 알림을 구독한 화면 하나 */
    private class Socket implements WebSocket.Listener {
        final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
        final CompletableFuture<Integer> closed = new CompletableFuture<>();
        private final StringBuilder buffer = new StringBuilder();

        Socket(String cookie) throws Exception {
            WebSocket ws = http.newWebSocketBuilder().header("Cookie", cookie).subprotocols("v12.stomp")
                    .buildAsync(URI.create("ws://localhost:" + port + "/ws"), this).get(5, TimeUnit.SECONDS);
            ws.sendText("CONNECT\naccept-version:1.2\nheart-beat:0,0\n\n\0", true).get(5, TimeUnit.SECONDS);
            assertThat(frames.poll(5, TimeUnit.SECONDS)).startsWith("CONNECTED");
            ws.sendText("SUBSCRIBE\nid:0\ndestination:/user/queue/account\n\n\0", true).get(5, TimeUnit.SECONDS);
            Thread.sleep(300); // 구독 완료를 알려 주는 응답이 없어 잠깐 기다림
        }

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                frames.add(buffer.toString());
                buffer.setLength(0);
            }
            ws.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            closed.complete(statusCode);
            return null;
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            closed.completeExceptionally(error);
        }
    }
}

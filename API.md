# FlowChat 프론트엔드 ↔ 백엔드 API 약속

프론트엔드(`src/main/resources/static`)는 아래 API가 있다고 가정하고 동작합니다.
백엔드를 이 형태로 구현하면 바로 연결됩니다. (인증 없음, 닉네임은 브라우저에 저장)

## REST

### 채팅방 목록
`GET /api/rooms`
```json
[
  { "id": 1, "name": "자유채팅", "ownerId": 3, "createdAt": "2026-12-21T19:00:00" }
]
```
최신순 정렬. `ownerId`는 방을 만든 회원 id.

### 채팅방 만들기
`POST /api/rooms`
요청: `{ "name": "스터디" }`
응답: `201` + 생성된 방 (위와 같은 형태). 만든 사람은 로그인 정보로 정해짐.

### 채팅방 삭제
`DELETE /api/rooms/{roomId}` → 성공 시 `204`
- 방을 만든 사람(`ownerId`)만 가능. 아니면 `403 { "message": "방을 만든 사람만 삭제할 수 있습니다" }`
- 없는 방이면 `404`
- 방의 메시지도 함께 삭제되고, 그 방 구독자에게 `/topic/rooms/{roomId}` 로
  `{ "type": "ROOM_DELETED", "roomId": 1 }` 이 전송됨 (일반 메시지와 `type` 필드로 구분)

### 이전 메시지 불러오기
`GET /api/rooms/{roomId}/messages`
오래된 순으로 정렬된 배열
```json
[
  { "id": 10, "roomId": 1, "senderId": 3, "sender": "지후", "content": "안녕", "sentAt": "2026-12-21T19:01:00" }
]
```
`senderId`는 보낸 회원 id, `sender`는 닉네임. 프론트는 `senderId`와 `/api/me`의 `id`를 비교해 "내 메시지"를 구분합니다.

### 로그인 사용자
`GET /api/me` → `{ "id": 3, "username": "jihu", "nickname": "지후" }` (로그인 정보 없으면 204)

## WebSocket (STOMP)

- 접속 엔드포인트: `ws://{host}/ws` (SockJS 없이 순수 WebSocket)
- 메시지 보내기: `SEND /app/chat.send`
  ```json
  { "roomId": 1, "content": "안녕" }
  ```
  보낸 사람은 서버가 로그인 정보(Principal)로 정합니다. (요청에 sender를 넣어도 무시)
- 메시지 받기: `SUBSCRIBE /topic/rooms/{roomId}`
  서버는 메시지를 DB에 저장한 뒤, REST의 메시지와 같은 형태(`id`, `sentAt` 포함)로 브로드캐스트합니다.

### 참고: Spring 설정 힌트
- `WebSocketMessageBrokerConfigurer`에서
  `registry.addEndpoint("/ws")`, `enableSimpleBroker("/topic")`, `setApplicationDestinationPrefixes("/app")`
- 컨트롤러: `@MessageMapping("/chat.send")` + `SimpMessagingTemplate.convertAndSend("/topic/rooms/" + roomId, saved)`

## 백엔드 없이 화면만 보기
`http://localhost:8080/?mock` 처럼 주소 뒤에 `?mock`을 붙이면 서버 호출 없이 가짜 데이터로 동작합니다.

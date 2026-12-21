# FlowChat API 명세

모든 API는 **로그인(세션) 필요**합니다. 로그인하지 않으면 `/login` 화면으로 이동합니다.
오류 응답은 `{ "message": "..." }` 형태입니다. (400 잘못된 요청 / 403 권한 없음 / 404 없음)

## REST

### 로그인 사용자
`GET /api/me` → `{ "id": 3, "username": "jihu", "nickname": "지후" }` (로그인 정보 없으면 204)

### 채팅방 목록
`GET /api/rooms`
```json
[
  { "id": 1, "name": "자유채팅", "ownerId": 3, "createdAt": "2026-12-21T19:00:00", "unreadCount": 2 }
]
```
최신순 정렬. `ownerId`는 방을 만든 회원 id.
`unreadCount`는 **요청한 회원 기준** 안 읽은 메시지 수 (남이 보낸 것만, 내가 읽은 위치 이후). 방 생성 알림 등에서는 0.

### 읽음 처리
`PUT /api/rooms/{roomId}/read` 요청: `{ "messageId": 42 }` → `204`
- 이 방에서 `messageId`까지 읽었다고 저장. 읽은 위치는 앞으로만 이동 (더 작은 id를 보내도 무시)
- 프론트는 방에 들어갈 때와, 보고 있는 방에 새 메시지가 올 때(탭이 화면에 보일 때만) 호출

### 채팅방 만들기
`POST /api/rooms`
요청: `{ "name": "스터디" }` (1~30자)
응답: `201` + 생성된 방 (위와 같은 형태). 만든 사람은 로그인 정보로 정해짐.
→ 접속 중인 모든 사용자에게 `ROOM_CREATED` 알림 (아래 WebSocket 참고)

### 채팅방 삭제
`DELETE /api/rooms/{roomId}` → 성공 시 `204`
- 방을 만든 사람(`ownerId`)만 가능. 아니면 `403 { "message": "방을 만든 사람만 삭제할 수 있습니다" }`
- 없는 방이면 `404`
- 방의 메시지도 함께 삭제됨
- 접속 중인 모든 사용자에게 `ROOM_DELETED` 알림 → 목록에서 제거, 그 방을 보던 사용자는 방이 닫힘

### 메시지 불러오기 (페이징)
`GET /api/rooms/{roomId}/messages?before={messageId}&size={n}`

| 파라미터 | 기본값 | 설명 |
|---|---|---|
| `before` | 없음 | 없으면 최신 메시지부터. 있으면 이 id보다 **이전** 메시지 |
| `size` | 50 | 가져올 개수 (1~100, 벗어나면 400) |

- 처음 방에 들어갈 때: `?size=50` → 최신 50개
- 위로 스크롤할 때: `?before={화면의 가장 오래된 메시지 id}&size=50` → 그 이전 50개
- 받은 개수가 `size`보다 적으면 더 이전 메시지가 없음

응답은 항상 오래된 순으로 정렬된 배열
```json
[
  { "id": 10, "roomId": 1, "senderId": 3, "sender": "지후", "content": "안녕", "sentAt": "2026-12-21T19:01:00" }
]
```
`senderId`는 보낸 회원 id, `sender`는 닉네임. 프론트는 `senderId`와 `/api/me`의 `id`를 비교해 "내 메시지"를 구분합니다.

### 방 접속자
`GET /api/rooms/{roomId}/online`
```json
{ "roomId": 1, "version": 7, "members": [ { "id": 3, "nickname": "지후" } ], "event": null, "member": null }
```
- 지금 그 방을 보고 있는(방 메시지를 구독 중인) 회원. 같은 사람이 탭 여러 개여도 1명, 닉네임 순
- `version`은 방마다 변화가 있을 때 1씩 증가. 아래 presence 알림과 비교해 **더 큰 version만** 반영
- 서버 메모리에 보관 (서버 재시작 시 비워지고 재접속하면 다시 채워짐)

## WebSocket (STOMP)

접속 엔드포인트: `ws://{host}/ws` (SockJS 없이 순수 WebSocket, 로그인 세션 쿠키로 인증)

| 방향 | 경로 | 내용 |
|---|---|---|
| SEND | `/app/chat.send` | 메시지 보내기 `{ "roomId": 1, "content": "안녕" }` (1~1000자) |
| SUBSCRIBE | `/topic/rooms/{roomId}` | 그 방의 새 메시지 (REST 메시지와 같은 형태) |
| SUBSCRIBE | `/topic/rooms` | 방 목록 변경 알림 (생성/삭제) + 새 메시지 알림 (안 읽은 수 갱신용) |
| SUBSCRIBE | `/topic/rooms/{roomId}/presence` | 방 접속자 변경 알림 (입장/퇴장) |

- `/topic/rooms/{roomId}` 를 구독하면 "입장", 구독 해제나 연결 끊김은 "퇴장"으로 집계
- 접속자 알림은 위 REST와 같은 형태에 `event`(`JOIN`/`LEAVE`)와 `member`(입장/퇴장한 회원)가 채워짐
  ```json
  { "roomId": 1, "version": 8, "members": [ ... ], "event": "JOIN", "member": { "id": 5, "nickname": "민수" } }
  ```
- 내 입장으로 인한 알림도 놓치지 않도록 presence를 **먼저** 구독한 뒤 방 메시지를 구독

- 메시지의 보낸 사람은 서버가 로그인 정보(Principal)로 정합니다. (요청에 sender를 넣어도 무시)
- 방 목록 변경 알림 형태
  ```json
  { "type": "ROOM_CREATED", "roomId": 5, "room": { "id": 5, "name": "스터디", "ownerId": 3, "createdAt": "..." } }
  { "type": "ROOM_DELETED", "roomId": 5, "room": null }
  { "type": "MESSAGE_CREATED", "roomId": 5, "messageId": 42, "senderId": 3 }
  ```
  `MESSAGE_CREATED`는 내용 없이 "어느 방에 누가 보냈는지"만 알려 줌 → 보고 있지 않은 방의 안 읽은 수를 1 올리는 데 사용

## 백엔드 없이 화면만 보기
`http://localhost:8888/?mock` 처럼 주소 뒤에 `?mock`을 붙이면 서버 호출 없이 가짜 데이터로 동작합니다.

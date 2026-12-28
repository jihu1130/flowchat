# FlowChat API 명세

모든 API는 **로그인(세션) 필요**합니다. 로그인하지 않으면 `/login` 화면으로 이동합니다.
오류 응답은 `{ "message": "..." }` 형태입니다. (400 잘못된 요청 / 403 권한 없음 / 404 없음 / 413 파일 너무 큼)

## 화면 주소

| 주소 | 누가 | 설명 |
|---|---|---|
| `/` (`index.html`) | 누구나 | 소개 페이지 |
| `/login`, `/signup` | 누구나 | 로그인 / 가입. 로그인하면 `/chat.html`로 이동 |
| `/chat`, `/chat.html` | 로그인 | 채팅 화면 (로그인 안 했으면 `/login`으로) |
| `/admin` | 관리자 | 관리자 페이지 |

### 비밀번호 시도 횟수 제한
- 로그인: 같은 아이디·같은 접속 주소에서 연속 5번 틀리면 5분 동안 막힘 → `/login?error&locked` (비밀번호가 맞아도, 없는 아이디여도 같음). 로그인에 성공하면 0으로
- 비밀번호 변경·회원 탈퇴의 비밀번호 확인: 둘을 합쳐 5번 틀리면 5분 동안 `429` + `{ "message" }`

## 내 정보 / 프로필

### 로그인 사용자
`GET /api/me` (로그인 정보 없으면 204 — 로그인 없이도 부를 수 있어 소개 페이지가 로그인 여부 확인에 사용)
```json
{ "id": 3, "username": "jihu", "nickname": "지후", "statusMessage": "공부 중", "profileImageUrl": "/uploads/profile/....png", "role": "USER" }
```
`statusMessage`, `profileImageUrl`은 없으면 `null` (프론트는 이름 첫 글자 아바타 표시). `role`: `USER` / `ADMIN` (ADMIN이면 채팅 화면에 관리자 페이지 `/admin` 링크 표시)

### 닉네임 / 상태 메시지 변경
`PATCH /api/me/profile` 요청: `{ "nickname": "지후", "statusMessage": "공부 중" }` → 바뀐 내 정보
- 닉네임 1~20자 필수, 상태 메시지 0~60자 (빈 값이면 지움). 앞뒤 공백 제거
- 메시지의 보낸 사람 이름은 조회 시점의 닉네임이라, 바꾸면 이전 메시지에도 새 이름이 보임

### 비밀번호 변경
`PUT /api/me/password` 요청: `{ "currentPassword": "...", "newPassword": "..." }` → `204`
- 현재 비밀번호가 틀리면 400, 새 비밀번호는 8자 이상이고 현재와 달라야 함
- 바꾸면 **지금 로그인만 남고** 다른 기기·브라우저의 로그인은 모두 끊김: 그쪽 화면에는 `/user/queue/account` 로 `SIGNED_OUT`, 약 1초 뒤 서버가 WebSocket도 닫음

### 회원 탈퇴
`POST /api/me/withdraw` 요청: `{ "password": "..." }` → `204` (**되돌릴 수 없음**)
- 비밀번호가 틀리거나 관리자 계정이면 400
- 지움: 아이디·닉네임·소개·사진, 친구·친구 요청·차단. 원래 아이디로 다시 가입할 수 있지만 새 계정임
- 단체방에서는 모두 나감 (방장 넘어감, 혼자면 방 삭제). 1:1 방과 보낸 메시지는 상대에게 남고 이름이 "탈퇴한 회원"으로 보임
- 모든 로그인이 끊김 (`SIGNED_OUT`, 지금 화면 포함). 1:1 상대에게는 `PARTNER_WITHDRAWN`

### 프로필 사진
- `POST /api/me/profile-image` (multipart, 필드명 `file`) → 바뀐 내 정보
  - PNG / JPG / GIF / WEBP, 2MB 이하. 확장자가 아니라 **파일 내용(시그니처)** 으로 검사 → SVG·HTML 등 거부
  - 저장 이름은 서버가 만든 무작위 이름. 이전 사진 파일은 삭제
- `DELETE /api/me/profile-image` → 기본 아바타로
- 이미지 주소: `GET /uploads/profile/{파일명}` (로그인 필요)

## 친구

요청 → 수락 방식. 변화가 생기면 상대에게 `/user/queue/friends` 로 실시간 알림 (아래 WebSocket 참고).
회원 정보는 공통으로 `{ "id", "username", "nickname", "statusMessage", "profileImageUrl" }` (= MemberSummary)

| Method | URL | 설명 |
|---|---|---|
| GET | `/api/members/search?query=` | 아이디가 비슷한 순으로 회원 찾기 (최대 20명, 정지된 회원 제외). 없으면 빈 목록 `[]` |
| GET | `/api/friends` | 내 친구 목록 (닉네임 순) |
| GET | `/api/friends/requests` | `{ "received": [...], "sent": [...] }` 대기 중 요청 (각 `{ requestId, member, createdAt }`) |
| POST | `/api/friends/requests` | `{ "username": "bob" }` 친구 요청 → 204. 상대가 이미 나에게 요청했다면 바로 친구 |
| POST | `/api/friends/requests/{requestId}/accept` | 받은 요청 수락 (받은 사람만, 아니면 403) |
| DELETE | `/api/friends/requests/{requestId}` | 받은 요청 거절 / 보낸 요청 취소 (요청 당사자만) |
| DELETE | `/api/friends/{friendId}` | 친구 삭제 |

검색 응답: `[{ "member": {...}, "relation": "NONE|FRIEND|SENT|RECEIVED|ME|BLOCKED", "requestId": 12 }, ...]`

검색 순서 (친구 검색, 관리자 회원 검색 공통, 대소문자 무시): 같음 → 앞부분 → 포함 → 오타 허용 순 (예: `abcd`는 `abc`로도, `abd`로도 찾음 — 더 비슷한 아이디가 먼저).
오타 허용은 검색어 길이에 비례 (1~2자 없음, 3~4자 1글자, 5~7자 2글자, 8자 이상 3글자). 같은 단계 안에서는 아이디 전체가 덜 다른 쪽이 먼저
요청 오류: 자기 자신 / 이미 친구 / 이미 보낸 요청 → 400, 없는 아이디 → 404

### 차단
- `GET /api/blocks` → 내가 차단한 회원 목록 (최근 순, 친구 목록과 같은 모양)
- `POST /api/blocks` 요청: `{ "memberId": 5 }` → `204` (이미 차단했어도 204). 나 자신은 400, 없는 회원은 404
- `DELETE /api/blocks/{memberId}` → `204`. 친구 관계는 돌아오지 않음
- 차단하면: 친구·친구 요청이 없어지고 서로 다시 요청할 수 없음. 1:1 방에서 **둘 다** 메시지 보내기·수정·파일 불가 (403). 지난 대화는 그대로 보임
- 단체방은 그대로 (서로의 메시지가 보임). 온라인·읽음 표시도 그대로
- 검색: 내가 차단한 사람은 `relation: "BLOCKED"`, 나를 차단한 사람은 나오지 않음
- 상대에게 차단됐다고 알리지 않음 (친구였으면 `FRIEND_REMOVED`만 감). 나에게는 `/user/queue/friends` 로 `BLOCKED` / `UNBLOCKED` (`member` = 상대, 다른 탭용)

## 채팅방
방 종류 `type`
- `GROUP`: 단체방. **참여자만** 메시지를 보고 쓸 수 있음. 공개 범위 `visibility`
  - `PRIVATE`(비공개, 기본값): 참여자가 초대한 사람만. 다른 사람에게는 목록·둘러보기·접근 모두 **404** (방이 있는지조차 알 수 없게)
  - `PUBLIC`(공개): 둘러보기에 이름·인원만 보이고 누구나 **참여** 가능. 참여 전에는 메시지/접속자/읽음 **403**
  - 관리자는 공개 방을 참여 없이 볼 수 있음(관리용). 메시지를 보내려면 참여해야 함. 비공개 방은 관리자도 못 봄
- `DIRECT`: 친구와의 1:1 방. **두 참여자에게만** 보이고 읽고 쓸 수 있음 (아니면 404). X(삭제)는 **내 목록에서만 숨김**

### 채팅방 목록
`GET /api/rooms` — **내가 참여한** 단체방 + 내 1:1 방 (**최근 대화 순**: 마지막 메시지 시각, 메시지가 없으면 만든 시각)
```json
[
  { "id": 1, "name": "자유채팅", "type": "GROUP", "visibility": "PUBLIC", "ownerId": 3, "partner": null,
    "memberCount": 12, "createdAt": "2026-12-21T19:00:00", "unreadCount": 2, "mentionCount": 0, "sendDisabled": null,
    "lastMessage": { "id": 42, "senderId": 5, "sender": "민수", "preview": "내일 봐요", "attachmentType": null, "sentAt": "..." } },
  { "id": 7, "name": "1:1", "type": "DIRECT", "visibility": "PRIVATE", "ownerId": 3,
    "partner": { "id": 5, "username": "minsu", "nickname": "민수", "statusMessage": null, "profileImageUrl": null },
    "memberCount": 2, "createdAt": "...", "unreadCount": 0, "mentionCount": 0, "sendDisabled": "BLOCKED_BY_ME", "lastMessage": null }
]
```
- `partner`: 1:1 방에서 **보는 사람 기준** 상대 회원 → 프론트는 이 닉네임을 방 이름으로 표시
- `ownerId`: 방장 (방장이 나가면 가장 먼저 들어온 참여자에게 넘어감)
- `unreadCount`: 요청한 회원 기준 안 읽은 메시지 수 (남이 보낸 것만, 내가 읽은 위치 이후). 알림에 담긴 방은 0
- `lastMessage`: 나에게 보이는 마지막 메시지 (삭제됨·나에게서 삭제 제외, 없으면 null). `preview`는 줄바꿈 없이 최대 100자이고, 설명 없는 파일이면 빈 문자열 → `attachmentType`(`IMAGE`/`FILE`)으로 "사진"/"파일" 표시. 알림에 담긴 방은 null
- `sendDisabled`: 1:1 방에서 보낼 수 없는 이유. `BLOCKED_BY_ME` / `WITHDRAWN`(탈퇴한 상대) / null. 상대가 나를 차단한 경우는 null이고, 보내면 `SEND_FAILED`가 옴

### 단체방 만들기
`POST /api/rooms` 요청: `{ "name": "스터디", "visibility": "PRIVATE", "inviteIds": [5, 8] }` → `201` + 생성된 방
- `name` 1~30자, `visibility` 생략 시 비공개, `inviteIds`(선택): 함께 초대할 **내 친구** id (친구가 아니면 403)
- 만든 사람이 방장이자 첫 참여자. 초대된 친구에게 `/user/queue/rooms` 로 `ROOM_CREATED`

### 단체방 이름 바꾸기
`PATCH /api/rooms/{roomId}` 요청: `{ "name": "자바 스터디" }` → `200` + 방 정보
- **방장만** (아니면 403, 비공개 방 바깥 사람은 404). 1~30자, 1:1 방은 400
- 참여자 모두에게 `/user/queue/rooms` 로 `ROOM_RENAMED` (이름이 그대로면 알리지 않음)

### 공개 / 비공개 바꾸기
`PUT /api/rooms/{roomId}/visibility` 요청: `{ "visibility": "PUBLIC" }` 또는 `"PRIVATE"` → `200` + 방 정보
- **방장만** (아니면 403, 비공개 방 바깥 사람은 404). 1:1 방·잘못된 값은 400. 참여자는 그대로
- 참여자 모두에게 `/user/queue/rooms` 로 `ROOM_VISIBILITY_CHANGED` (이미 그 상태면 알리지 않음)
- 비공개로 바꾸면 둘러보기에서 빠지고 초대로만 들어올 수 있음. 내보낸 기록(`/bans`)은 남음

### 참여 전 대화
- 단체방에 새로 들어온 사람(참여·초대, 나갔다 다시 들어온 경우 포함)에게는 **들어온 뒤의 메시지만** 보임. 메시지 목록·검색·첨부·안 읽은 수·멘션 수·`lastMessage`·실시간 수정/삭제 알림 모두 같고, 그 전 메시지 id를 직접 쓰면 404
- 이 기능 전부터 있던 참여자와 방을 만들 때 함께 초대된 사람은 처음부터 다 보임
- 공개 방을 참여 없이 보는 관리자에게는 비공개였을 때의 대화가 보이지 않음

### 공개 방 둘러보기 / 참여
- `GET /api/rooms/public?query=` → 아직 참여하지 않은 공개 방 (이름 검색, 최신순 최대 50개)
  `[{ "id": 1, "name": "자유채팅", "memberCount": 12, "ownerNickname": "지후", "createdAt": "..." }]` (메시지 내용은 없음)
- `POST /api/rooms/{roomId}/join` → 참여 후 방 정보. 비공개 방·1:1 방은 404, 방장이 나를 내보낸 방은 403 (둘러보기에도 안 나옴). 이미 참여했으면 그대로 200

### 참여자 · 초대 · 내보내기 · 나가기 (단체방)
- `GET /api/rooms/{roomId}/members` → `[{ "id", "username", "nickname", "profileImageUrl", "owner": true, "joinedAt" }]` (들어온 순)
- `POST /api/rooms/{roomId}/members` 요청: `{ "friendIds": [5] }` → 참여자 누구나 **자기 친구**를 초대 (친구가 아니면 403, 이미 참여한 사람은 건너뜀)
- `DELETE /api/rooms/{roomId}/members/{memberId}` → `204` 방장만 (아니면 403, 나 자신은 400)
  - 내보내면 스스로 다시 참여할 수 없음 (비공개 방에서 내보낸 뒤 공개로 바꿔도 같음). 방장이 풀어 주거나 직접 초대하면 다시 들어올 수 있음. 스스로 나간 사람은 해당 없음
  - 다른 참여자가 초대하면 403. 단, 비공개 방에서 내보낸 사람은 방이 비공개인 동안 다른 참여자도 초대할 수 있음 (초대하면 기록이 지워짐)
- `GET /api/rooms/{roomId}/bans` → 다시 참여할 수 없는 사람들 (최근 순, 친구 목록과 같은 모양). 방장만 (아니면 403)
- `DELETE /api/rooms/{roomId}/bans/{memberId}` → `204` 다시 참여할 수 있게 풀기 (방에 넣지는 않음). 방장만
- `PUT /api/rooms/{roomId}/owner` 요청: `{ "memberId": 5 }` → `200` + 방 정보. 방장 넘기기: 방장만 (아니면 403), 참여자에게만 (아니면 404), 나 자신은 400. 모두에게 `MEMBERS_CHANGED`(`ownerId` = 새 방장)
- `POST /api/rooms/{roomId}/leave` → `204`. 방장이 나가면 가장 먼저 들어온 참여자가 방장, **마지막 사람이 나가면 방 삭제**
- 나가거나 내보내진 사람: 목록에서 방이 빠지고(`ROOM_REMOVED`), 열어 둔 화면에도 그 방 실시간 메시지가 더 가지 않음.
  남은 참여자에게는 `MEMBERS_CHANGED`

### 1:1 채팅방 열기
`POST /api/rooms/direct` 요청: `{ "friendId": 5 }`
- 새로 만들면 `201`, 이미 있으면 `200` + 그 방 (같은 두 사람 사이에는 방 하나)
- 친구가 아니면 `403` (단, 이미 있는 방은 친구를 끊은 뒤에도 열림)
- 새로 만든 경우 상대에게만 `/user/queue/rooms` 로 `ROOM_CREATED`

### 목록에서 숨기기 (X 버튼)
`POST /api/rooms/{roomId}/hide` → `204`
- 1:1 방·단체방 **모두** 누른 사람 **목록에서만 숨김**. 방·메시지·참여는 그대로, 다른 사람에게는 변화·알림 없음
  - 단체방은 참여자 그대로라 참여자 수·읽음·온라인 표시도 그대로
- 나에게만 `/user/queue/rooms` 로 `ROOM_REMOVED` (`actorId` = 나) → 내 다른 탭에서도 목록에서 빠짐
- 다시 보이는 때
  - 누가 보내든 그 방에 **새 메시지**가 오면 (`MESSAGE_CREATED`는 숨긴 사람에게도 감 → 목록에 없는 방이면 목록 다시 받기)
  - 1:1 방: 친구 목록에서 `POST /api/rooms/direct`로 다시 열면
  - 단체방: 다시 초대받으면(`ROOM_CREATED`가 옴), 공개 방이면 다시 참여하면
- 참여하지 않은 방: 404

### 채팅방 삭제 (방장, 방 정보 창의 "방 삭제")
`DELETE /api/rooms/{roomId}` → `204`
- **단체방**: 방장 (공개 방은 관리자도)만, 아니면 403. 방의 메시지·첨부·읽음·참여 기록을 모두 삭제하고 참여자들에게 `/user/queue/rooms` 로 `ROOM_DELETED`
- **1:1 방**: `POST /hide`와 같음 (내 목록에서만 숨김). 예전 호출 호환용
- 없거나 볼 수 없는 방: 404

### 읽음 처리
`PUT /api/rooms/{roomId}/read` 요청: `{ "messageId": 42 }` → `204`
- 이 방에서 `messageId`까지 읽었다고 저장. 읽은 위치는 앞으로만 이동 (더 작은 id를 보내도 무시)
- 프론트는 방에 들어갈 때와, 보고 있는 방에 새 메시지가 올 때(탭이 화면에 보일 때만) 호출
- 읽은 위치가 저장되거나 새 참여자가 들어오면 그 방 구독자에게 `/topic/rooms/{roomId}/reads` 로 `{ "roomId", "memberId", "lastReadMessageId" }`

### 읽음 표시
`GET /api/rooms/{roomId}/reads` → 참여자 모두의 읽은 위치 `[{ "roomId": 1, "memberId": 5, "lastReadMessageId": 42 }]` (안 읽었으면 0, 단체방에 나중에 들어온 사람은 적어도 들어온 위치)
- 1:1 방: 상대가 읽은 내 메시지 중 가장 최근 것 아래에 "읽음"
- 단체방: 내 메시지마다 아직 안 읽은 사람 수 (모두 읽으면 사라짐)
- 방에 들어갈 수 있는 사람만 (비공개·1:1 방 바깥 사람은 404)

### 메시지 불러오기 (페이징)
`GET /api/rooms/{roomId}/messages?before={messageId}&size={n}`

| 파라미터 | 기본값 | 설명 |
|---|---|---|
| `before` | 없음 | 없으면 최신 메시지부터. 있으면 이 id보다 **이전** 메시지 |
| `after` | 없음 | 이 id보다 **새** 메시지 (오래된 순으로 size개) |
| `around` | 없음 | 이 메시지와 그 **앞뒤** (이전 size/2개 + 그 메시지 + 이후 size/2개) |
| `size` | 50 | 가져올 개수 (1~100, 벗어나면 400) |

- `before`, `after`, `around`는 하나만 (둘 이상이면 400)
- 처음 방에 들어갈 때: `?size=50` → 최신 50개
- 위로 스크롤할 때: `?before={화면의 가장 오래된 메시지 id}&size=50` → 그 이전 50개
- 받은 개수가 `size`보다 적으면 더 이전 메시지가 없음
- 검색 결과로 이동할 때: `?around={메시지 id}&size=50` → 그 메시지 앞뒤. 그 메시지가 안 보이는 메시지(삭제됨·나에게서 삭제·참여 전·다른 방)면 404
  - 이때는 화면이 대화 중간이므로, 아래로 스크롤하면 `?after={화면의 가장 새 메시지 id}&size=50`. 받은 개수가 `size`보다 적으면 최신까지 다 온 것
- 삭제된 메시지, 내가 "나에게서 삭제"한 메시지는 어떤 방식으로도 나오지 않음

### 메시지 검색
`GET /api/rooms/{roomId}/messages/search?query={검색어}&before={messageId}&size={n}`
- 글 내용 또는 첨부 파일 이름에 검색어가 들어간 메시지 (대소문자 무시), **최신순**. 응답 모양은 메시지 목록과 같음
- `size` 기본 20 (1~100). 더 이전 결과는 `before={받은 결과 중 가장 오래된 id}`
- `%`, `_` 도 글자 그대로 찾음. 빈 검색어·100자 초과는 400
- 삭제된 메시지, 내가 "나에게서 삭제"한 메시지는 나오지 않음. 참여한 방만 (아니면 404/403)
- 결과를 누르면 `GET /messages?around={id}` 로 그 자리 보여 주기

응답은 항상 오래된 순으로 정렬된 배열
```json
[
  { "id": 10, "roomId": 1, "senderId": 3, "sender": "지후", "senderProfileImageUrl": null,
    "content": "안녕", "sentAt": "2026-12-21T19:01:00" }
]
```
`senderId`는 보낸 회원 id, `sender`/`senderProfileImageUrl`은 조회 시점의 프로필. 프론트는 `senderId`와 `/api/me`의 `id`를 비교해 "내 메시지"를 구분합니다.
각 메시지에는 `editedAt`(수정한 적 있으면 시각, 없으면 null)과 `deleted`(삭제됨이면 true, 이때 `content`는 `""`)도 들어 있습니다.

### 사진·파일 보내기
- `POST /api/rooms/{roomId}/messages/attachments` (multipart: `file` 필수, `content` 선택 = 함께 보낼 글) → `201` 저장된 메시지
  - 10MB 이하 (넘으면 400/413). 빈 파일 400. 1:1 방은 참여자만 (아니면 404)
  - 글 메시지와 똑같이 `/topic/rooms/{roomId}` 와 방 목록 알림으로 실시간 전달
- 메시지의 `attachment`: `{ "type": "IMAGE|FILE", "name": "고양이.png", "size": 12345, "url": "/api/rooms/1/messages/42/attachment" }` (첨부 없으면 `null`)
  - IMAGE: 실제 내용이 PNG/JPEG/GIF/WEBP일 때만 (이름이 .png여도 내용이 다르면 FILE)
- `GET {attachment.url}` → 파일. 방에 들어갈 수 있는 사람만 (아니면 404)
  - IMAGE는 `inline`(화면 표시), FILE과 `?download=true`는 `attachment`(다운로드, `application/octet-stream`)
- 파일 메시지는 수정 불가 (400). 삭제하면 서버의 파일도 지움. 방을 삭제하면 그 방의 파일도 모두 지움

### 멘션 (@아이디)
- 메시지 글(파일 메시지는 설명 글)에 `@아이디`를 쓰면 멘션. 따로 보낼 값은 없고 서버가 글에서 찾음
  - 아이디 규칙과 같음: 영문·숫자·`_`·`.` 4~20자, 대소문자 무시. 닉네임은 겹칠 수 있어서 **아이디**로 멘션
  - 앞에 글자가 붙으면 멘션 아님 (`a@b.com` 무시), 문장 끝 마침표는 뺌 (`@alice.` → alice)
  - **그 방 참여자만** 멘션됨 (1:1 방은 상대, 단체방은 참여자). 나 자신, 참여자가 아닌 아이디, 없는 아이디는 무시
- 메시지 응답의 `mentions`: `[{ "id": 5, "username": "minsu", "nickname": "민수" }]` (없으면 `[]`)
  - 프론트는 글 속 `@minsu`를 `@민수`처럼 바꿔 보여 주거나 강조하면 됨. 내가 멘션된 메시지는 따로 강조
- 새 메시지 알림 `MESSAGE_CREATED`에 `mentionedIds: [5]` → 내 id가 있으면 "나를 멘션했어요" 표시·알림
- 방 목록의 `mentionCount`: 그 방에서 나를 멘션한 **안 읽은** 메시지 수 (읽으면 0, 삭제·나에게서 삭제한 메시지는 빠짐)
- 메시지를 고치면 고친 글 기준으로 멘션을 다시 계산 (`MESSAGE_UPDATED`의 메시지에 새 `mentions`), 삭제하면 멘션도 사라짐
- 자동완성 후보는 `GET /api/rooms/{roomId}/members` (참여자 목록)

### 메시지 수정 / 삭제 (내가 보낸 메시지만, 관리자는 공개 방 메시지 삭제 가능)
- `PATCH /api/rooms/{roomId}/messages/{messageId}` 요청: `{ "content": "고친 내용" }` → 바뀐 메시지
  - 1~1000자, 앞뒤 공백 제거. 삭제된 메시지는 수정 불가 (400)
- **모두에게서 삭제** `DELETE /api/rooms/{roomId}/messages/{messageId}` → 삭제된 메시지 (`deleted: true`, `content: ""`)
  - 내 메시지만 (관리자는 공개 방의 모든 메시지). 서버에도 원래 내용을 남기지 않음
  - 삭제된 메시지는 목록에서 **아예 빠짐** ("삭제된 메시지입니다" 같은 자리 표시 없음). 안 읽은 수에서도 빠짐
- **나에게서 삭제** `DELETE /api/rooms/{roomId}/messages/{messageId}/for-me` → `204`
  - 남이 보낸 메시지도 가능. 내 화면에서만 숨기고 다른 사람에게는 그대로 보임 (알림 없음)
  - **보낸 사람이 그 메시지를 수정하면 다시 보임** (고친 내용은 새 글이므로). 방 구독자에게 가는 `MESSAGE_UPDATED`로 알 수 있음 — 화면에 없던 메시지면 제자리에 끼워 넣기. 다시 숨기려면 또 "나에게서 삭제"
  - 숨긴 메시지는 내 메시지 목록·안 읽은 수에서 빠짐. 볼 수 없는 1:1 방이면 404
- 남의 메시지면 403 (관리자는 공개 방의 남의 메시지도 **삭제**만 가능), 없는 메시지·다른 방의 메시지·볼 수 없는 1:1 방이면 404
- 성공하면 그 방의 `/topic/rooms/{roomId}` 구독자에게 `MESSAGE_UPDATED` / `MESSAGE_DELETED` 알림

### 온라인 / 오프라인
`GET /api/rooms/{roomId}/presence`
```json
{ "roomId": 1, "onlineCount": 2, "total": 5,
  "members": [ { "id": 3, "username": "jihu", "nickname": "지후", "profileImageUrl": null, "online": true }, ... ] }
```
- **온라인 = 앱(채팅 화면)을 어디서든 열어 둔 상태** (WebSocket 연결). 이 방을 보고 있는지와는 무관
- 같은 사람이 탭 여러 개여도 1명, 마지막 탭을 닫아야 오프라인
- `members`: 방 참여자 전원 (온라인 먼저, 그다음 닉네임 순). 1:1 방은 두 사람
- 참여자만 조회 가능 (비공개·1:1 방 바깥 사람은 404, 참여 안 한 공개 방은 403)
- 서버 메모리에 보관 (서버 재시작 시 모두 오프라인, 다시 연결하면 온라인)

## 관리자 (ROLE_ADMIN만, 아니면 403)

관리 화면: `GET /admin` (관리자만, 아니면 403). 채팅 화면 왼쪽 위 **관리** 링크로 이동.

관리자 계정은 앱 시작 시 자동 생성됩니다 (아이디 `app.admin.username`, 기본 `admin` / 비밀번호는 `application-secret.yaml`의 `app.admin.password`).

| Method | URL | 설명 |
|---|---|---|
| GET | `/api/admin/stats` | `{ members, admins, suspended, publicRooms, directRooms, messages }` |
| GET | `/api/admin/members?query=&page=0` | 회원 목록 10명씩 (page는 0부터). query 없으면 가입 순, 있으면 아이디/닉네임이 비슷한 순. 응답 `{ content: [{ id, username, nickname, profileImageUrl, role, suspended, createdAt }], page, size, totalElements, totalPages }` |
| PATCH | `/api/admin/members/{id}/role` | `{ "role": "ADMIN" }` → 바뀐 회원. 대상은 로그아웃됨 (다시 로그인해야 새 권한 적용) |
| PATCH | `/api/admin/members/{id}/suspended` | `{ "suspended": true }` → 정지 / `false` → 해제. 정지하면 바로 로그아웃 |

- 내 권한 변경·나 자신 정지·관리자 정지는 400 (관리자를 정지하려면 먼저 USER로)
- 정지된 회원: 로그인하면 `/login?suspended`, 열려 있던 WebSocket으로도 메시지 전송 불가
- 로그아웃된 회원의 화면에는 `/user/queue/account` 로 `{ "type": "SIGNED_OUT", "reason": "..." }` 알림

## WebSocket (STOMP)

접속 엔드포인트: `ws://{host}/ws` (SockJS 없이 순수 WebSocket, 로그인 세션 쿠키로 인증)

| 방향 | 경로 | 내용 |
|---|---|---|
| SEND | `/app/chat.send` | 메시지 보내기 `{ "roomId": 1, "content": "안녕" }` (1~1000자, 1:1 방은 참여자만) |
| SUBSCRIBE | `/topic/rooms/{roomId}` | 그 방의 새 메시지 (REST 메시지와 같은 형태) + 수정/삭제 알림 — 1:1 방은 참여자만 구독 가능 |
| SUBSCRIBE | `/topic/rooms/{roomId}/presence` | 이 방 참여자가 온라인/오프라인이 됨 `{ "type": "ONLINE", "roomId": 1, "memberId": 5 }` — 참여자만 |
| SEND | `/app/chat.typing` | 입력 중 알림 `{"roomId":1,"typing":true}` — 입력하는 동안 3초마다, 멈추거나 전송하면 `typing:false` |
| SUBSCRIBE | `/user/queue/errors` | 보낸 화면에만: 1:1 메시지가 저장되지 않음 (차단·탈퇴) `{ "type": "SEND_FAILED", "roomId": 7, "message": "이 상대에게는 메시지를 보낼 수 없습니다" }` |
| SUBSCRIBE | `/user/queue/account` | 나에게만: 정지/권한 변경, 다른 곳에서 비밀번호 변경으로 로그아웃됨 `{ "type": "SIGNED_OUT", "reason" }` |
| SUBSCRIBE | `/topic/rooms/{roomId}/reads` | 누가 어디까지 읽었는지 `{ "roomId", "memberId", "lastReadMessageId" }` — 참여자만 |
| SUBSCRIBE | `/topic/rooms/{roomId}/typing` | `{"roomId":1,"memberId":7,"nickname":"민수","typing":true}` — 5초간 소식 없으면 멈춘 것으로 간주. 1:1 방은 참여자만 |
| SUBSCRIBE | `/user/queue/rooms` | **나에게만**: 내 목록의 방 생김/삭제/나감, 참여자 변경, 새 메시지 알림 (참여한 방만) |
| SUBSCRIBE | `/user/queue/friends` | **나에게만**: 친구 알림 |

서버가 막는 것 (위반 시 STOMP ERROR 프레임)
- `SEND`는 `/app/**` 만 허용 → 브로커 경로(`/topic/...`)로 직접 보내 저장/권한 검사 없이 가짜 메시지를 뿌리는 것 차단
- 참여하지 않은 방(1:1 방, 단체방 모두)의 `/topic/rooms/{id}`, `/topic/rooms/{id}/presence`, `/topic/rooms/{id}/typing` 구독
- 참여하지 않은 방으로 메시지·입력 중 보내기 (관리자도 참여해야 보낼 수 있음)
- 나가거나 내보내진 뒤에도 남아 있는 옛 구독으로 가는 그 방 프레임 (서버가 보내지 않음, 다시 참여해 구독하면 풀림)
- `/queue/**` 직접 구독 (개인 알림은 `/user/queue/**` 로만)

알림 형태
- 메시지의 보낸 사람은 서버가 로그인 정보(Principal)로 정합니다. (요청에 sender를 넣어도 무시)
- 방 메시지 경로(`/topic/rooms/{roomId}`): 새 메시지는 메시지 객체 그대로(`type` 없음), 수정/삭제는 `type`이 붙은 알림
  ```json
  { "type": "MESSAGE_UPDATED", "message": { ...바뀐 메시지... } }
  { "type": "MESSAGE_DELETED", "message": { ..."deleted": true, "content": ""... } }   ← 화면에서 그 메시지를 빼면 됨
  ```
- 방 목록 알림 (`/user/queue/rooms`, 참여자에게만)
  ```json
  { "type": "ROOM_CREATED", "roomId": 5, "room": { ...방 목록 항목과 같은 형태... } }   ← 만들었거나 초대받았거나 참여함
  { "type": "ROOM_DELETED", "roomId": 5, "room": null }
  { "type": "ROOM_REMOVED", "roomId": 5 }                                  ← 내가 나갔거나 내보내짐
  { "type": "MEMBERS_CHANGED", "roomId": 5, "memberCount": 4, "ownerId": 3 }
  { "type": "ROOM_VISIBILITY_CHANGED", "roomId": 5, "visibility": "PUBLIC", "actorId": 3 }   ← 방장이 공개 여부를 바꿈
  { "type": "ROOM_RENAMED", "roomId": 5, "name": "자바 스터디", "actorId": 3 }        ← 방장이 방 이름을 바꿈
  { "type": "UNREAD_CHANGED", "roomId": 5, "unreadCount": 2, "mentionCount": 0 }   ← 안 읽은 메시지가 수정·삭제됨
  { "type": "MESSAGE_CREATED", "roomId": 5, "messageId": 42, "senderId": 3, "mentionedIds": [7], "lastMessage": { ...목록과 같은 모양... } }
  { "type": "LAST_MESSAGE_CHANGED", "roomId": 5, "lastMessage": { ... } 또는 null }   ← 수정·삭제·나에게서 삭제로 마지막 메시지가 바뀜
  { "type": "PARTNER_WITHDRAWN", "roomId": 7, "room": { ... } }            ← 1:1 상대가 탈퇴함 (room의 partner, sendDisabled만 사용)
  ```
  `MESSAGE_CREATED`는 보고 있지 않은 방의 안 읽은 수를 1 올리고, 목록의 마지막 메시지와 순서를 바꾸는 데 사용 (보낸 사람에게도 감)
  `UNREAD_CHANGED`는 메시지가 수정·삭제됐을 때 그 메시지를 **아직 안 읽은 참여자에게만** 옴. 더하고 빼는 값이 아니라 지금 값이므로 그 방의 `unreadCount`·`mentionCount`를 그대로 바꿔 넣으면 됨. 지금 보고 있는 방이거나 목록에 없는(숨긴) 방이면 무시
- 친구 알림 (`/user/queue/friends`): `{ "type": "...", "member": { ...상대 MemberSummary... } }`
  - `REQUEST_RECEIVED` 요청을 받음 / `REQUEST_ACCEPTED` 내 요청이 수락됨(또는 서로 요청)
  - `REQUEST_REJECTED` 내 요청이 거절됨 / `REQUEST_CANCELED` 받은 요청이 취소됨 / `FRIEND_REMOVED` 친구가 나를 삭제
- 온라인 알림 (`/topic/rooms/{roomId}/presence`): `{ "type": "ONLINE" | "OFFLINE", "roomId", "memberId" }`
  - 누군가 앱을 처음 열거나 마지막 탭을 닫을 때, 그 사람이 참여한 모든 방으로 보냄
  - 방을 볼 때마다 "입장/퇴장"이 생기지 않음 (보는 방과 무관)
  ```json
  { "roomId": 1, "version": 8, "members": [ ... ], "event": "JOIN", "member": { "id": 5, "nickname": "민수" } }
  ```
- `/topic/rooms/{roomId}` 를 구독하면 "입장", 구독 해제나 연결 끊김은 "퇴장"으로 집계
- 방에 들어가면 presence를 구독한 뒤 `GET /presence`로 현재 상태를 받기 (그사이 온 알림은 memberId로 덮어쓰면 됨)

## 백엔드 없이 화면만 보기
`http://localhost:8888/chat.html?mock` 처럼 채팅 화면 주소 뒤에 `?mock`을 붙이면 서버 호출 없이 가짜 데이터로 동작합니다.

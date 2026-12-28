# FlowChat

[![CI](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml/badge.svg)](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml)

Spring Boot + WebSocket(STOMP) + MySQL로 만든 실시간 채팅 웹 애플리케이션입니다.

## 주요 기능

- **회원가입 / 로그인** — Spring Security 폼 로그인, 비밀번호 bcrypt 암호화
- **관리자 계정 자동 생성** — 앱 시작 시 `admin` 계정을 ADMIN 권한으로 생성 (비밀번호는 git에 올라가지 않는 `application-secret.yaml`의 `app.admin.password`에 설정, 없으면 생성 안 함. 이미 있으면 권한만 ADMIN으로)
- **프로필** — 닉네임, 상태 메시지, 프로필 사진(파일 내용으로 이미지 검증), 비밀번호 변경
- **친구** — 비슷한 아이디 검색 → 요청 → 수락, 받은/보낸 요청 관리, 친구 삭제, 실시간 알림
- **1:1 비공개 채팅** — 친구와 두 사람만 보는 방. 참여자가 아니면 REST·WebSocket 모두 차단. X는 내 목록에서만 숨기고(상대는 그대로) 새 메시지가 오거나 다시 열면 돌아옴
- **단체방 (공개/비공개)** — 만들 때 공개 범위를 고르고 나중에 방장이 바꿀 수 있음. 새로 들어온 사람에게는 들어온 뒤의 대화만 보임. 🔒 비공개는 참여자가 초대한 친구만 보고 들어올 수 있고, 🌐 공개는 "둘러보기"에 이름·인원만 보이며 [참여]해야 메시지를 볼 수 있음. 참여자 목록·친구 초대·방 나가기, 방장은 내보내기·삭제 (방장이 나가면 다음 사람이 방장, 마지막 사람이 나가면 방 삭제). 나가거나 내보내진 사람에게는 열어 둔 화면에도 그 방 실시간 메시지가 더 가지 않음
- **실시간 채팅** — WebSocket(STOMP)으로 메시지 송수신, 대화 내용 DB 저장
- **사진·파일 보내기** — 📎 버튼, 붙여넣기(스크린샷), 끌어다 놓기. 10MB 이하. 사진은 말풍선에 바로 보이고 그 밖의 파일은 내려받기 카드. 방에 들어갈 수 있는 사람만 열 수 있음 (사진 여부는 파일 이름이 아닌 실제 내용으로 판별, 그 밖의 파일은 항상 다운로드로만 제공)
- **메시지 수정·삭제** — 수정은 내 메시지만, 인스타 DM처럼 아래 입력창에서 (Enter 저장, Esc 취소, 빈 입력창에서 ↑ 키로 마지막 메시지 수정, 쓰던 글은 보관 후 복원). 삭제는 메뉴에서 **모두에게서 삭제**(내 메시지, 관리자는 공개 방 전체) 또는 **나에게서 삭제**(남의 메시지도 가능, 내 화면에서만). 지운 메시지는 자리 표시 없이 사라지고 다른 사람 화면에도 실시간 반영
- **방 목록 실시간 갱신** — 초대·참여·나가기·삭제가 관계있는 사람의 목록에만 새로고침 없이 반영 (참여하지 않은 방의 활동은 알리지 않음), 보던 방이 삭제되면 바로 닫힘
- **멘션 (@아이디)** — 글에 @아이디를 쓰면 그 방 참여자에게 멘션, 방 목록에 나를 멘션한 안 읽은 메시지 수, 수정하면 다시 계산
- **메시지 검색** — 방 안에서 글·파일 이름으로 찾기 (최신순), 결과를 누르면 그 메시지 앞뒤 대화로 이동
- **이전 대화 나눠 불러오기** — 최근 50개 먼저, 위로 스크롤하면 이전 50개씩 (커서 기반 페이징)
- **온라인 표시** — 방마다 참여자 중 온라인(앱을 열어 둔) 인원, 누르면 전체 인원과 온라인/오프라인 목록 (보고 있는 방과 무관, 여러 탭은 1명)
- **관리자 페이지 (`/admin`)** — 관리자만 접속. 통계, 회원 목록(10명씩 페이지), 비슷한 아이디·닉네임 검색, 관리자 지정/해제, 계정 정지(즉시 로그아웃·로그인 차단). 공개 방은 참여 없이 열람·메시지 삭제·방 삭제 가능 (비공개 방과 남의 1:1 방은 관리자도 볼 수 없음)
- **입력 중 표시** — 같은 방 사람이 입력하면 "OO님이 입력 중..." 표시 (저장하지 않음, 5초간 소식 없으면 사라짐)
- **읽음 표시** — 1:1 방은 상대가 읽은 내 마지막 메시지 아래 "읽음", 단체방은 내 메시지마다 아직 안 읽은 사람 수 (실시간)
- **안 읽은 메시지 수** — 방 목록에 숫자 배지, 브라우저 탭 제목에 전체 개수, 실시간 갱신
- **아이디 검색 순서** — 친구 검색·관리자 검색 모두 같음 → 앞부분 → 포함 → 오타 허용 순 (예: `abcd`는 `abc`로도, `abd`로도 찾음 — 더 비슷한 아이디가 먼저)
- **보낸 사람 위조 방지** — 메시지의 보낸 사람은 클라이언트 값이 아닌 로그인 정보로 결정, 브로커 경로 직접 전송 차단

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Data JPA, Spring Security, Spring WebSocket(STOMP) |
| Database | MySQL 8 (테스트: H2) |
| Frontend | HTML, CSS, JavaScript (Vanilla), Thymeleaf(로그인/가입 화면), STOMP.js |
| Build / 배포 | Gradle, Docker (멀티 스테이지 이미지), Docker Compose (앱 + MySQL), GitHub Actions |

## 프로젝트 구조

```
src/main/java/io/github/jihu1130/flowchat
├─ domain
│  ├─ member     회원가입, 로그인(UserDetailsService), 프로필/사진/비밀번호
│  ├─ friend     친구 검색/요청/수락/삭제
│  ├─ room       단체방(공개/비공개)·1:1 방, 참여자(RoomMember)·초대·나가기, 방 접근 권한(RoomAccessService)
│  ├─ message    메시지 저장/조회(페이징), STOMP 메시지 처리
│  ├─ presence   온라인/오프라인 (WebSocket 연결/끊김)
│  ├─ read       읽음 위치 저장, 안 읽은 메시지 수
│  ├─ typing     입력 중 표시
│  └─ admin      관리자 통계/회원 관리/정지 (세션 끊기)
└─ global
   ├─ config     SecurityConfig, WebSocketConfig(+STOMP 권한 검사), WebMvcConfig
   └─ exception  REST API 공통 예외 처리

Dockerfile, docker-compose.yml, .env.example   Docker 실행 설정
uploads/         업로드 저장 폴더 (profile: 프로필 사진, chat: 채팅 첨부 — 실행 시 자동 생성, git 제외)

src/main/resources
├─ static        소개 페이지(index.html, 누구나), 채팅 화면(chat.html, 로그인 필요), 관리자 페이지(admin.html), css, js
├─ templates     로그인 / 회원가입 화면 (Thymeleaf)
└─ application.yaml
```

## 실행 방법

### Docker로 바로 실행 (JDK·MySQL 설치 없이)

[Docker Desktop](https://www.docker.com/products/docker-desktop/)만 있으면 앱과 MySQL을 한 번에 띄웁니다.

```bash
cp .env.example .env      # Windows PowerShell: Copy-Item .env.example .env
# .env 를 열어 비밀번호 3개(MYSQL_ROOT_PASSWORD, DB_PASSWORD, ADMIN_PASSWORD)를 바꾸기
docker compose up -d --build
```

- http://localhost:8888 접속 → 관리자는 `admin` / `.env`의 `ADMIN_PASSWORD`
- 로그 보기 `docker compose logs -f app`, 끄기 `docker compose down`
- DB와 업로드 파일은 Docker 볼륨(`db-data`, `uploads`)에 남습니다. 모두 지우려면 `docker compose down -v`
- `.env`는 git에 올라가지 않습니다. 비밀번호는 이미지에 들어가지 않고 실행할 때 환경 변수로 전달됩니다
- 관리자 비밀번호는 계정이 처음 만들어질 때만 적용됩니다

### 직접 실행 (개발용)

#### 1. 준비물
- JDK 21 이상
- MySQL 8 (localhost:3306)

#### 2. 비밀 설정 파일 만들기
DB 비밀번호는 git에 올라가지 않는 별도 파일에 둡니다.

```bash
cp src/main/resources/application-secret.example.yaml src/main/resources/application-secret.yaml
```

`application-secret.yaml`을 열어 MySQL 계정 정보와 관리자 계정 비밀번호를 입력합니다.

```yaml
spring:
  datasource:
    username: root
    password: YOUR_DB_PASSWORD

app:
  admin:
    password: YOUR_ADMIN_PASSWORD   # 앱 시작 시 admin 계정 자동 생성
```

> `flowchat` 데이터베이스는 처음 실행할 때 자동으로 생성됩니다.

#### 3. 실행

```bash
./gradlew bootRun        # Windows: gradlew.bat bootRun
```

브라우저에서 http://localhost:8888 접속(소개 페이지) → 회원가입 → 로그인(채팅 화면 `/chat.html`로 이동) → 단체방 만들기(비공개/공개)·공개 방 둘러보기, 또는 친구 탭에서 친구 추가 후 1:1 채팅

#### 개발용 옵션
- `application-secret.yaml`에 `app.security.skip-login: true` → 로그인 화면 없이 접속 (로컬 전용)
- `http://localhost:8888/chat.html?mock` → 서버 API 없이 가짜 데이터로 채팅 화면만 확인 (`/?mock`도 여기로 넘어감)

## 테스트

```bash
./gradlew test        # Windows: gradlew.bat test
```

- 서비스 테스트(회원/프로필/친구/채팅방/1:1 방/메시지/읽음/온라인)와 MockMvc 기반 API·보안 테스트, STOMP 권한 검사 테스트
- H2 메모리 DB를 사용하므로 MySQL 없이 실행 가능
- `main` 브랜치에 푸시하거나 PR을 올리면 GitHub Actions에서 자동 실행: 테스트 → Docker 이미지 빌드 후 MySQL과 함께 띄워 관리자 로그인까지 확인

## API

REST / WebSocket 명세는 [API.md](API.md)를 참고하세요.

| Method | URL | 설명 |
|---|---|---|
| GET | `/api/me` | 로그인 사용자 정보 (프로필 포함) |
| PATCH | `/api/me/profile` | 닉네임 / 상태 메시지 변경 |
| PUT | `/api/me/password` | 비밀번호 변경 |
| POST | `/api/me/withdraw` | 회원 탈퇴 |
| POST / DELETE | `/api/me/profile-image` | 프로필 사진 올리기 / 삭제 |
| GET | `/api/members/search?query=` | 비슷한 아이디 순으로 회원 찾기 (최대 20명) |
| GET | `/api/friends`, `/api/friends/requests` | 친구 목록, 받은/보낸 요청 |
| POST | `/api/friends/requests` | 친구 요청 |
| POST | `/api/friends/requests/{id}/accept` | 요청 수락 |
| DELETE | `/api/friends/requests/{id}`, `/api/friends/{friendId}` | 요청 거절·취소, 친구 삭제 |
| GET / POST | `/api/blocks` | 차단 목록 / 차단 |
| DELETE | `/api/blocks/{memberId}` | 차단 해제 |
| GET | `/api/admin/stats`, `/api/admin/members?query=&page=` | (관리자) 통계, 회원 목록 (10명씩) |
| PATCH | `/api/admin/members/{id}/role`, `/api/admin/members/{id}/suspended` | (관리자) 권한 변경, 정지/해제 |
| GET | `/api/rooms` | 내 채팅 목록 (참여한 단체방 + 내 1:1 방, 최근 대화 순, 안 읽은 수·마지막 메시지 포함) |
| GET | `/api/rooms/public?query=` | 공개 방 둘러보기 (참여 전) |
| POST | `/api/rooms/{roomId}/join`, `/api/rooms/{roomId}/leave` | 공개 방 참여 / 방 나가기 |
| GET / POST | `/api/rooms/{roomId}/members` | 참여자 목록 / 친구 초대 |
| DELETE | `/api/rooms/{roomId}/members/{memberId}` | 내보내기 (방장). 스스로 다시 참여할 수 없음 |
| GET | `/api/rooms/{roomId}/bans` | 다시 참여할 수 없는 사람들 (방장) |
| DELETE | `/api/rooms/{roomId}/bans/{memberId}` | 다시 참여할 수 있게 풀기 (방장) |
| POST | `/api/rooms` | 단체방 만들기 (공개/비공개, 친구 초대 함께) |
| PATCH | `/api/rooms/{roomId}` | 단체방 이름 바꾸기 (방장) |
| PUT | `/api/rooms/{roomId}/visibility` | 공개 / 비공개 바꾸기 (방장) |
| PUT | `/api/rooms/{roomId}/owner` | 방장 넘기기 |
| POST | `/api/rooms/direct` | 친구와 1:1 방 열기 |
| POST | `/api/rooms/{roomId}/hide` | 목록에서 숨기기 (X, 1:1·단체방 모두, 나에게만) |
| DELETE | `/api/rooms/{roomId}` | 단체방 삭제 (방장) |
| GET | `/api/rooms/{roomId}/messages?before=&after=&around=&size=` | 메시지 조회 (페이징, 특정 메시지 앞뒤) |
| GET | `/api/rooms/{roomId}/messages/search?query=` | 방 안 메시지 검색 (글·파일 이름) |
| PATCH / DELETE | `/api/rooms/{roomId}/messages/{messageId}` | 내 메시지 수정 / 모두에게서 삭제 |
| DELETE | `/api/rooms/{roomId}/messages/{messageId}/for-me` | 나에게서 삭제 (남의 메시지도 가능) |
| POST | `/api/rooms/{roomId}/messages/attachments` | 사진·파일 보내기 (multipart `file`, 선택 `content`) |
| GET | `/api/rooms/{roomId}/messages/{messageId}/attachment` | 첨부 열기/내려받기 (`?download=true`) |
| PUT | `/api/rooms/{roomId}/read` | 읽음 처리 |
| GET | `/api/rooms/{roomId}/reads` | 참여자별 읽은 위치 (읽음 표시) |
| GET | `/api/rooms/{roomId}/presence` | 참여자 온라인/오프라인 |
| STOMP SEND | `/app/chat.send` | 메시지 보내기 |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}` | 방의 새 메시지 |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}/presence` | 참여자 온라인/오프라인 변경 |
| STOMP SEND | `/app/chat.typing` | 입력 중 / 멈춤 알림 `{roomId, typing}` |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}/typing` | 방에서 누가 입력 중인지 |
| STOMP SUBSCRIBE | `/user/queue/rooms` | 나에게만: 내 목록의 방 생김/삭제/나감, 참여자 변경, 새 메시지 (참여한 방만) |
| STOMP SUBSCRIBE | `/user/queue/friends` | 나에게만: 친구 요청/수락 등 알림 |

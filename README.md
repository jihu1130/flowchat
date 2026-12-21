# FlowChat

[![CI](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml/badge.svg)](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml)

Spring Boot + WebSocket(STOMP) + MySQL로 만든 실시간 채팅 웹 애플리케이션입니다.

## 주요 기능

- **회원가입 / 로그인** — Spring Security 폼 로그인, 비밀번호 bcrypt 암호화
- **채팅방** — 목록 조회(최신순), 생성, 삭제(방을 만든 사람만 가능)
- **실시간 채팅** — WebSocket(STOMP)으로 메시지 송수신, 대화 내용 DB 저장
- **방 목록 실시간 갱신** — 다른 사람이 방을 만들거나 지우면 새로고침 없이 반영, 보던 방이 삭제되면 바로 닫힘
- **이전 대화 나눠 불러오기** — 최근 50개 먼저, 위로 스크롤하면 이전 50개씩 (커서 기반 페이징)
- **접속자 표시** — 방마다 "N명 접속 중"과 접속자 목록, 입장/퇴장 안내 (여러 탭은 1명으로 집계)
- **안 읽은 메시지 수** — 방 목록에 숫자 배지, 브라우저 탭 제목에 전체 개수, 실시간 갱신
- **보낸 사람 위조 방지** — 메시지의 보낸 사람은 클라이언트 값이 아닌 로그인 정보로 결정

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| Backend | Java 21, Spring Boot 4, Spring Data JPA, Spring Security, Spring WebSocket(STOMP) |
| Database | MySQL 8 (테스트: H2) |
| Frontend | HTML, CSS, JavaScript (Vanilla), Thymeleaf(로그인/가입 화면), STOMP.js |
| Build | Gradle |

## 프로젝트 구조

```
src/main/java/io/github/jihu1130/flowchat
├─ domain
│  ├─ member     회원가입, 로그인(UserDetailsService), /api/me
│  ├─ room       채팅방 생성/조회/삭제
│  ├─ message    메시지 저장/조회(페이징), STOMP 메시지 처리
│  ├─ presence   방 접속자 추적 (WebSocket 구독 이벤트)
│  └─ read       읽음 위치 저장, 안 읽은 메시지 수
└─ global
   ├─ config     SecurityConfig, WebSocketConfig, WebMvcConfig
   └─ exception  REST API 공통 예외 처리

src/main/resources
├─ static        채팅 화면 (index.html, css, js)
├─ templates     로그인 / 회원가입 화면 (Thymeleaf)
└─ application.yaml
```

## 실행 방법

### 1. 준비물
- JDK 21 이상
- MySQL 8 (localhost:3306)

### 2. 비밀 설정 파일 만들기
DB 비밀번호는 git에 올라가지 않는 별도 파일에 둡니다.

```bash
cp src/main/resources/application-secret.example.yaml src/main/resources/application-secret.yaml
```

`application-secret.yaml`을 열어 MySQL 계정 정보를 입력합니다.

```yaml
spring:
  datasource:
    username: root
    password: YOUR_DB_PASSWORD
```

> `flowchat` 데이터베이스는 처음 실행할 때 자동으로 생성됩니다.

### 3. 실행

```bash
./gradlew bootRun        # Windows: gradlew.bat bootRun
```

브라우저에서 http://localhost:8888 접속 → 회원가입 → 로그인 → 채팅방 만들기

### 개발용 옵션
- `application-secret.yaml`에 `app.security.skip-login: true` → 로그인 화면 없이 접속 (로컬 전용)
- `http://localhost:8888/?mock` → 서버 API 없이 가짜 데이터로 채팅 화면만 확인

## 테스트

```bash
./gradlew test        # Windows: gradlew.bat test
```

- 서비스 테스트(회원/채팅방/메시지)와 MockMvc 기반 API·보안 테스트
- H2 메모리 DB를 사용하므로 MySQL 없이 실행 가능
- `main` 브랜치에 푸시하거나 PR을 올리면 GitHub Actions에서 자동 실행

## API

REST / WebSocket 명세는 [API.md](API.md)를 참고하세요.

| Method | URL | 설명 |
|---|---|---|
| GET | `/api/me` | 로그인 사용자 정보 |
| GET | `/api/rooms` | 채팅방 목록 (내 안 읽은 수 포함) |
| POST | `/api/rooms` | 채팅방 생성 |
| DELETE | `/api/rooms/{roomId}` | 채팅방 삭제 (방장만) |
| GET | `/api/rooms/{roomId}/messages?before=&size=` | 메시지 조회 (페이징) |
| PUT | `/api/rooms/{roomId}/read` | 읽음 처리 |
| GET | `/api/rooms/{roomId}/online` | 방 접속자 |
| STOMP SEND | `/app/chat.send` | 메시지 보내기 |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}` | 방의 새 메시지 |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}/presence` | 방 접속자 변경 (입장/퇴장) |
| STOMP SUBSCRIBE | `/topic/rooms` | 방 생성/삭제, 새 메시지 알림 (안 읽은 수) |

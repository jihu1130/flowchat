# FlowChat

[![CI](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml/badge.svg)](https://github.com/jihu1130/flowchat/actions/workflows/ci.yml)

Spring Boot + WebSocket(STOMP) + MySQL로 만든 실시간 채팅 웹 애플리케이션입니다.

## 주요 기능

- **회원가입 / 로그인** — Spring Security 폼 로그인, 비밀번호 bcrypt 암호화
- **채팅방** — 목록 조회(최신순), 생성, 삭제(방을 만든 사람만 가능)
- **실시간 채팅** — WebSocket(STOMP)으로 메시지 송수신, 대화 내용 DB 저장
- **이전 대화 불러오기** — 방에 들어가면 기존 메시지를 시간순으로 표시
- **방 삭제 알림** — 방장이 방을 삭제하면 방에 있던 사용자 화면이 실시간으로 닫힘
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
│  └─ message    메시지 저장/조회, STOMP 메시지 처리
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
| GET | `/api/rooms` | 채팅방 목록 |
| POST | `/api/rooms` | 채팅방 생성 |
| DELETE | `/api/rooms/{roomId}` | 채팅방 삭제 (방장만) |
| GET | `/api/rooms/{roomId}/messages` | 이전 메시지 조회 |
| STOMP SEND | `/app/chat.send` | 메시지 보내기 |
| STOMP SUBSCRIBE | `/topic/rooms/{roomId}` | 메시지 / 방 삭제 알림 받기 |

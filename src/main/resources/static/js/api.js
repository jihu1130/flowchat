/**
 * 서버 통신 모듈. API 형식은 프로젝트 루트의 API.md 참고.
 * 주소에 ?mock 을 붙이면 서버 없이 가짜 데이터로 동작한다.
 */
(function () {
  const MOCK = new URLSearchParams(location.search).has('mock');

  async function request(method, url, body) {
    const res = await fetch(url, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : {},
      body: body ? JSON.stringify(body) : undefined,
    });
    if (!res.ok) {
      // 서버 오류 응답 { "message": "..." } 이 있으면 그 문구 사용
      const body = await res.json().catch(() => null);
      const err = new Error(body?.message || `${method} ${url} 실패 (${res.status})`);
      err.status = res.status;
      throw err;
    }
    return res.status === 204 ? null : res.json();
  }

  // ---------- 실제 서버 ----------
  const real = {
    /** 로그인 사용자 { id, username, nickname }. 로그인 정보가 없으면 null */
    async getMe() {
      const res = await fetch('/api/me');
      if (res.status === 204 || !res.ok) return null;
      return res.json();
    },
    logout: () => fetch('/logout', { method: 'POST' }).then(() => location.assign('/login?logout')),
    getRooms: () => request('GET', '/api/rooms'),
    createRoom: (name) => request('POST', '/api/rooms', { name }),
    deleteRoom: (roomId) => request('DELETE', `/api/rooms/${roomId}`),
    /** 메시지 한 페이지 (오래된 순). before: 이 id보다 이전, size: 개수 */
    getMessages(roomId, { before, size } = {}) {
      const q = new URLSearchParams();
      if (before != null) q.set('before', before);
      if (size != null) q.set('size', size);
      const qs = q.toString();
      return request('GET', `/api/rooms/${roomId}/messages${qs ? `?${qs}` : ''}`);
    },

    /** 이 방에서 messageId까지 읽음 처리 */
    markRead: (roomId, messageId) => request('PUT', `/api/rooms/${roomId}/read`, { messageId }),

    /** 방 접속자 { roomId, version, members:[{id,nickname}] } */
    getOnline: (roomId) => request('GET', `/api/rooms/${roomId}/online`),

    /** STOMP 연결. handlers: { onConnect, onDisconnect } */
    connect(handlers) {
      const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
      const client = new StompJs.Client({
        brokerURL: `${protocol}://${location.host}/ws`,
        reconnectDelay: 3000,
        onConnect: () => handlers.onConnect(),
        onWebSocketClose: () => handlers.onDisconnect(),
        onStompError: (frame) => console.error('STOMP 오류', frame.headers.message),
      });
      client.activate();
      return {
        subscribe(roomId, onMessage) {
          const sub = client.subscribe(`/topic/rooms/${roomId}`, (frame) => onMessage(JSON.parse(frame.body)));
          return () => sub.unsubscribe();
        },
        /** 방 목록 변경 알림 (ROOM_CREATED / ROOM_DELETED) */
        subscribeRoomList(onEvent) {
          const sub = client.subscribe('/topic/rooms', (frame) => onEvent(JSON.parse(frame.body)));
          return () => sub.unsubscribe();
        },
        /** 방 접속자 변경 알림 (JOIN / LEAVE + 전체 목록) */
        subscribePresence(roomId, onPresence) {
          const sub = client.subscribe(`/topic/rooms/${roomId}/presence`, (frame) => onPresence(JSON.parse(frame.body)));
          return () => sub.unsubscribe();
        },
        send(message) {
          client.publish({ destination: '/app/chat.send', body: JSON.stringify(message) });
        },
        get connected() { return client.connected; },
      };
    },
  };

  // ---------- 가짜 서버 (?mock) ----------
  // 서버의 LocalDateTime처럼 시간대 없는 '현지 시각' 문자열
  const now = () => {
    const d = new Date();
    return new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 19);
  };
  let seq = 5000; // 새 메시지/방 id (샘플 데이터 id보다 커야 최신으로 정렬됨)
  const MOCK_ME = -1; // mock에서 '나'로 취급하는 회원 id (내가 만든 방만 삭제 가능)
  const db = {
    rooms: [
      { id: 2, name: '스프링 스터디', ownerId: 7, createdAt: now(), unreadCount: 3 },
      { id: 1, name: '자유채팅', ownerId: MOCK_ME, createdAt: now(), unreadCount: 0 },
    ],
    messages: [
      { id: 1, roomId: 1, sender: '민수', content: '안녕하세요!', sentAt: '2026-12-20T21:10:00' },
      { id: 2, roomId: 1, sender: '서연', content: '반가워요 👋', sentAt: '2026-12-21T09:02:00' },
      { id: 3, roomId: 2, sender: '민수', content: 'WebSocket 설정 어떻게 하셨어요?', sentAt: now() },
    ],
  };
  // 페이징 확인용: '자유채팅'에 이전 대화 120개 (id 1000~1119, 1분 간격)
  const historyStart = new Date('2026-12-19T10:00:00');
  for (let i = 0; i < 120; i++) {
    const t = new Date(historyStart.getTime() + i * 60000);
    db.messages.push({
      id: 1000 + i, roomId: 1, senderId: i % 3 === 0 ? 7 : 8, sender: i % 3 === 0 ? '민수' : '서연',
      content: `지난 대화 #${i + 1}`,
      sentAt: new Date(t.getTime() - t.getTimezoneOffset() * 60000).toISOString().slice(0, 19),
    });
  }
  // 기존 샘플 메시지가 가장 최근이 되도록 id를 뒤로 미룸
  db.messages.filter((m) => m.id < 1000).forEach((m) => { m.id += 2000; });
  db.messages.sort((a, b) => a.id - b.id);

  const listeners = {};
  const roomListListeners = new Set();
  const delay = (v) => new Promise((r) => setTimeout(() => r(structuredClone(v)), 150));

  const mock = {
    getMe: () => delay(null), // mock에서는 닉네임 입력창 사용
    logout: () => location.reload(),
    getRooms: () => delay(db.rooms),
    createRoom: (name) => {
      const room = { id: ++seq, name, ownerId: MOCK_ME, createdAt: now() };
      db.rooms.unshift(room);
      setTimeout(() => roomListListeners.forEach((fn) => fn({ type: 'ROOM_CREATED', roomId: room.id, room: structuredClone(room) })), 100);
      return delay(room);
    },
    deleteRoom: (roomId) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (!room) return Promise.reject(Object.assign(new Error('채팅방을 찾을 수 없습니다'), { status: 404 }));
      if (room.ownerId !== MOCK_ME) return Promise.reject(Object.assign(new Error('방을 만든 사람만 삭제할 수 있습니다'), { status: 403 }));
      db.rooms = db.rooms.filter((r) => r.id !== roomId);
      db.messages = db.messages.filter((m) => m.roomId !== roomId);
      setTimeout(() => roomListListeners.forEach((fn) => fn({ type: 'ROOM_DELETED', roomId, room: null })), 100);
      return delay(null);
    },
    markRead: (roomId) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (room) room.unreadCount = 0;
      return delay(null);
    },
    getOnline: (roomId) => delay({
      roomId, version: 1,
      members: [{ id: MOCK_ME, nickname: '나(mock)' }, { id: 7, nickname: '민수' }],
    }),
    getMessages(roomId, { before, size = 50 } = {}) {
      const all = db.messages.filter((m) => m.roomId === roomId && (before == null || m.id < before));
      return delay(all.slice(-size)); // 서버와 같이: 조건에 맞는 것 중 최신 size개, 오래된 순
    },
    connect(handlers) {
      setTimeout(handlers.onConnect, 300);
      return {
        subscribe(roomId, onMessage) {
          (listeners[roomId] ||= new Set()).add(onMessage);
          return () => listeners[roomId].delete(onMessage);
        },
        subscribeRoomList(onEvent) {
          roomListListeners.add(onEvent);
          return () => roomListListeners.delete(onEvent);
        },
        subscribePresence() {
          return () => {}; // mock: 접속자 변화 없음
        },
        send(message) {
          const saved = { ...message, id: ++seq, sentAt: now() };
          db.messages.push(saved);
          setTimeout(() => (listeners[message.roomId] || []).forEach((fn) => fn(structuredClone(saved))), 200);
        },
        connected: true,
      };
    },
  };

  window.ChatApi = MOCK ? mock : real;
  window.ChatApi.isMock = MOCK;
  window.ChatApi.mockMeId = MOCK_ME;
})();

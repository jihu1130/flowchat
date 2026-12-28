/**
 * 서버 통신 모듈. API 형식은 프로젝트 루트의 API.md 참고.
 * 주소에 ?mock 을 붙이면 서버 없이 가짜 데이터로 동작한다.
 */
(function () {
  const MOCK = new URLSearchParams(location.search).has('mock');

  async function handle(res, method, url) {
    if (!res.ok) {
      // 서버 오류 응답 { "message": "..." } 이 있으면 그 문구 사용
      const body = await res.json().catch(() => null);
      const err = new Error(body?.message || `${method} ${url} 실패 (${res.status})`);
      err.status = res.status;
      throw err;
    }
    return res.status === 204 ? null : res.json();
  }

  async function request(method, url, body) {
    const res = await fetch(url, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : {},
      body: body ? JSON.stringify(body) : undefined,
    });
    return handle(res, method, url);
  }

  // ---------- 실제 서버 ----------
  const real = {
    // ----- 내 정보 / 프로필 -----
    /** 로그인 사용자 { id, username, nickname, statusMessage, profileImageUrl }. 로그인 정보가 없으면 null */
    async getMe() {
      const res = await fetch('/api/me');
      if (res.status === 204 || !res.ok) return null;
      return res.json();
    },
    updateProfile: (nickname, statusMessage) => request('PATCH', '/api/me/profile', { nickname, statusMessage }),
    changePassword: (currentPassword, newPassword) => request('PUT', '/api/me/password', { currentPassword, newPassword }),
    async uploadProfileImage(file) {
      const form = new FormData();
      form.append('file', file);
      const res = await fetch('/api/me/profile-image', { method: 'POST', body: form });
      return handle(res, 'POST', '/api/me/profile-image');
    },
    removeProfileImage: () => request('DELETE', '/api/me/profile-image'),
    /** 회원 탈퇴 (되돌릴 수 없음). 비밀번호가 틀리면 400 */
    withdraw: (password) => request('POST', '/api/me/withdraw', { password }),
    logout: () => fetch('/logout', { method: 'POST' }).then(() => location.assign('/login?logout')),

    // ----- 관리자 -----
    adminStats: () => request('GET', '/api/admin/stats'),
    adminMembers: (query) => request('GET', `/api/admin/members${query ? `?query=${encodeURIComponent(query)}` : ''}`),
    adminChangeRole: (memberId, role) => request('PATCH', `/api/admin/members/${memberId}/role`, { role }),
    adminSetSuspended: (memberId, suspended) => request('PATCH', `/api/admin/members/${memberId}/suspended`, { suspended }),

    // ----- 친구 -----
    /** 아이디가 비슷한 순 [{ member, relation, requestId }] (최대 20명) */
    searchMember: (query) => request('GET', `/api/members/search?query=${encodeURIComponent(query)}`),
    getFriends: () => request('GET', '/api/friends'),
    getFriendRequests: () => request('GET', '/api/friends/requests'),
    sendFriendRequest: (username) => request('POST', '/api/friends/requests', { username }),
    acceptFriendRequest: (requestId) => request('POST', `/api/friends/requests/${requestId}/accept`),
    declineFriendRequest: (requestId) => request('DELETE', `/api/friends/requests/${requestId}`),
    removeFriend: (friendId) => request('DELETE', `/api/friends/${friendId}`),
    /** 내가 차단한 회원 (최근 순, 친구 목록과 같은 모양) */
    getBlocks: () => request('GET', '/api/blocks'),
    blockMember: (memberId) => request('POST', '/api/blocks', { memberId }),
    unblockMember: (memberId) => request('DELETE', `/api/blocks/${memberId}`),

    // ----- 채팅방 -----
    getRooms: () => request('GET', '/api/rooms'),
    /** 단체방 만들기. visibility: PUBLIC | PRIVATE, inviteIds: 함께 초대할 친구 id */
    createRoom: (name, visibility = 'PRIVATE', inviteIds = []) => request('POST', '/api/rooms', { name, visibility, inviteIds }),
    /** 둘러보기: 아직 참여하지 않은 공개 방 [{ id, name, memberCount, ownerNickname, createdAt }] */
    browseRooms: (query) => request('GET', `/api/rooms/public${query ? `?query=${encodeURIComponent(query)}` : ''}`),
    joinRoom: (roomId) => request('POST', `/api/rooms/${roomId}/join`),
    leaveRoom: (roomId) => request('POST', `/api/rooms/${roomId}/leave`),
    /** 단체방 이름 바꾸기 (방장만, 1~30자) */
    renameRoom: (roomId, name) => request('PATCH', `/api/rooms/${roomId}`, { name }),
    /** 공개 여부 바꾸기 (방장만). visibility: PUBLIC | PRIVATE */
    changeVisibility: (roomId, visibility) => request('PUT', `/api/rooms/${roomId}/visibility`, { visibility }),
    /** 방장 넘기기 (방장만, 참여자에게만) */
    changeOwner: (roomId, memberId) => request('PUT', `/api/rooms/${roomId}/owner`, { memberId }),
    /** 참여자 [{ id, username, nickname, profileImageUrl, owner, joinedAt }] */
    getRoomMembers: (roomId) => request('GET', `/api/rooms/${roomId}/members`),
    inviteToRoom: (roomId, friendIds) => request('POST', `/api/rooms/${roomId}/members`, { friendIds }),
    kickMember: (roomId, memberId) => request('DELETE', `/api/rooms/${roomId}/members/${memberId}`),
    /** 공개 방일 때 내보내 다시 참여할 수 없는 사람들 (방장만) / 풀기 (방에 넣지는 않음) */
    getRoomBans: (roomId) => request('GET', `/api/rooms/${roomId}/bans`),
    unbanMember: (roomId, memberId) => request('DELETE', `/api/rooms/${roomId}/bans/${memberId}`),
    /** 친구와의 1:1 방 열기 (있으면 기존 방) */
    openDirect: (friendId) => request('POST', '/api/rooms/direct', { friendId }),
    /** 단체방 삭제 (모두에게서, 방장·공개 방은 관리자도) */
    deleteRoom: (roomId) => request('DELETE', `/api/rooms/${roomId}`),
    /** 목록 X: 내 목록에서만 숨기기 (1:1·단체방). 새 메시지가 오면 다시 보임 */
    hideRoom: (roomId) => request('POST', `/api/rooms/${roomId}/hide`),
    /**
     * 메시지 한 페이지 (오래된 순). 셋 중 하나만: before(이 id보다 이전) / after(이 id보다 이후) / around(이 메시지 앞뒤).
     * 아무것도 없으면 최신 size개
     */
    getMessages(roomId, { before, after, around, size } = {}) {
      const q = new URLSearchParams();
      if (before != null) q.set('before', before);
      if (after != null) q.set('after', after);
      if (around != null) q.set('around', around);
      if (size != null) q.set('size', size);
      const qs = q.toString();
      return request('GET', `/api/rooms/${roomId}/messages${qs ? `?${qs}` : ''}`);
    },
    /** 방 안 메시지 검색 (글·파일 이름, 최신순). before: 이 id보다 이전 결과 */
    searchMessages(roomId, { query, before, size } = {}) {
      const q = new URLSearchParams({ query });
      if (before != null) q.set('before', before);
      if (size != null) q.set('size', size);
      return request('GET', `/api/rooms/${roomId}/messages/search?${q}`);
    },
    /** 내 메시지 수정 / 삭제 → 바뀐 메시지 */
    editMessage: (roomId, messageId, content) => request('PATCH', `/api/rooms/${roomId}/messages/${messageId}`, { content }),
    deleteMessage: (roomId, messageId) => request('DELETE', `/api/rooms/${roomId}/messages/${messageId}`),
    /** 나에게서 삭제 (내 화면에서만 숨김, 남의 메시지도 가능) */
    hideMessage: (roomId, messageId) => request('DELETE', `/api/rooms/${roomId}/messages/${messageId}/for-me`),
    /** 사진·파일 보내기 (10MB 이하). 저장된 메시지 반환 (방 구독자에게도 실시간 전달됨) */
    async sendAttachment(roomId, file, content) {
      const form = new FormData();
      form.append('file', file);
      if (content) form.append('content', content);
      const url = `/api/rooms/${roomId}/messages/attachments`;
      return handle(await fetch(url, { method: 'POST', body: form }), 'POST', url);
    },
    /** 이 방에서 messageId까지 읽음 처리 */
    markRead: (roomId, messageId) => request('PUT', `/api/rooms/${roomId}/read`, { messageId }),
    /** 방 참여자 온라인 상태 { roomId, onlineCount, total, members:[{id,username,nickname,profileImageUrl,online}] } */
    getPresence: (roomId) => request('GET', `/api/rooms/${roomId}/presence`),
    /** 참여자별 읽은 위치 [{ roomId, memberId, lastReadMessageId }] */
    getReads: (roomId) => request('GET', `/api/rooms/${roomId}/reads`),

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
      const sub = (destination, cb) => {
        const s = client.subscribe(destination, (frame) => cb(JSON.parse(frame.body)));
        return () => s.unsubscribe();
      };
      return {
        /** 방의 새 메시지 */
        subscribe: (roomId, onMessage) => sub(`/topic/rooms/${roomId}`, onMessage),
        /** 나에게만 오는 방 알림 (내 목록에 방 생김/삭제/나감, 참여자 변경, 새 메시지) */
        subscribeMyRooms: (onEvent) => sub('/user/queue/rooms', onEvent),
        /** 나에게만 오는 친구 알림 */
        subscribeFriends: (onEvent) => sub('/user/queue/friends', onEvent),
        /** 나에게만: 계정 알림 (정지/권한 변경으로 로그아웃됨) */
        subscribeAccount: (onEvent) => sub('/user/queue/account', onEvent),
        /** 이 화면에만: 보낸 1:1 메시지가 저장되지 않음 { type: 'SEND_FAILED', roomId, message } */
        subscribeErrors: (onEvent) => sub('/user/queue/errors', onEvent),
        /** 방 접속자 변경 알림 (JOIN / LEAVE + 전체 목록) */
        subscribePresence: (roomId, onPresence) => sub(`/topic/rooms/${roomId}/presence`, onPresence),
        /** 방에서 누가 입력 중인지 */
        subscribeTyping: (roomId, onTyping) => sub(`/topic/rooms/${roomId}/typing`, onTyping),
        /** 누가 어디까지 읽었는지 바뀔 때 */
        subscribeReads: (roomId, onRead) => sub(`/topic/rooms/${roomId}/reads`, onRead),
        sendTyping(roomId, typing) {
          if (client.connected) client.publish({ destination: '/app/chat.typing', body: JSON.stringify({ roomId, typing }) });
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
  const MOCK_ME = -1; // mock에서 '나'로 취급하는 회원 id
  const people = {
    7: { id: 7, username: 'minsu', nickname: '민수', statusMessage: '스프링 공부 중', profileImageUrl: null },
    8: { id: 8, username: 'seoyeon', nickname: '서연', statusMessage: null, profileImageUrl: null },
    9: { id: 9, username: 'jiwoo', nickname: '지우', statusMessage: '여행 중 ✈️', profileImageUrl: null },
  };
  const db = {
    me: { id: MOCK_ME, username: 'mockme', nickname: '나', statusMessage: '목업 모드', profileImageUrl: null },
    friends: [7],
    blocks: [],
    received: [{ requestId: 31, member: people[8], createdAt: now() }],
    sent: [],
    rooms: [
      { id: 3, name: '1:1', type: 'DIRECT', ownerId: 7, partner: people[7], createdAt: now(), unreadCount: 1 },
      { id: 2, name: '스프링 스터디', type: 'GROUP', visibility: 'PUBLIC', memberCount: 3, ownerId: 7, partner: null, createdAt: now(), unreadCount: 3, mentionCount: 1 },
      { id: 1, name: '자유채팅', type: 'GROUP', visibility: 'PRIVATE', memberCount: 2, ownerId: MOCK_ME, partner: null, createdAt: now(), unreadCount: 0 },
    ],
    messages: [
      { id: 1, roomId: 1, senderId: 7, sender: '민수', content: '안녕하세요!', sentAt: '2026-12-20T21:10:00' },
      { id: 2, roomId: 1, senderId: 8, sender: '서연', content: '반가워요 👋', sentAt: '2026-12-21T09:02:00' },
      { id: 3, roomId: 2, senderId: 7, sender: '민수', content: '@mockme WebSocket 설정 어떻게 하셨어요?', sentAt: now() },
      { id: 4, roomId: 3, senderId: 7, sender: '민수', content: '내일 스터디 몇 시예요?', sentAt: now() },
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

  /** 서버 MentionParser처럼: 글의 @아이디 중 (목업) 회원만, 보낸 사람 자신은 제외 */
  function mockMentions(content, senderId) {
    const names = [...(content || '').matchAll(/(^|[^A-Za-z0-9_.@])@([A-Za-z0-9_.]{4,20})/g)].map((x) => x[2].replace(/\.+$/, '').toLowerCase());
    return [db.me, ...Object.values(people)]
      .filter((p) => p.id !== senderId && names.includes(p.username))
      .map(({ id, username, nickname }) => ({ id, username, nickname }));
  }
  db.messages.forEach((m) => { m.mentions = mockMentions(m.content, m.senderId); });

  const listeners = {};
  const roomListListeners = new Set();
  const delay = (v) => new Promise((r) => setTimeout(() => r(structuredClone(v)), 150));
  const fail = (message, status = 400) => Promise.reject(Object.assign(new Error(message), { status }));

  /** mock: 내 메시지만 바꾸고, 방 구독자에게 수정/삭제 알림 */
  function mockChangeMessage(roomId, messageId, change, type) {
    const m = db.messages.find((x) => x.id === messageId && x.roomId === roomId);
    if (!m) return fail('메시지를 찾을 수 없습니다', 404);
    if (m.senderId !== MOCK_ME) return fail('내가 보낸 메시지만 수정·삭제할 수 있습니다', 403);
    change(m);
    setTimeout(() => (listeners[roomId] || []).forEach((fn) => fn({ type, message: structuredClone(m) })), 100);
    return delay(m);
  }

  /** 서버의 LastMessage처럼: 삭제되지 않은 마지막 메시지 */
  function mockLastMessage(roomId) {
    const m = db.messages.filter((x) => x.roomId === roomId && !x.deleted).pop();
    return m ? { id: m.id, senderId: m.senderId, sender: m.sender, preview: (m.content || '').replace(/\s+/g, ' ').slice(0, 100), attachmentType: m.attachment?.type ?? null, sentAt: m.sentAt } : null;
  }
  const mockSendDisabled = (memberId, reason) => db.rooms
    .filter((r) => r.partner?.id === memberId).forEach((r) => { r.sendDisabled = reason; });

  const mock = {
    getMe: () => delay(db.me),
    updateProfile: (nickname, statusMessage) => {
      db.me.nickname = nickname;
      db.me.statusMessage = statusMessage || null;
      return delay(db.me);
    },
    changePassword: () => delay(null),
    uploadProfileImage: (file) => {
      db.me.profileImageUrl = URL.createObjectURL(file); // 브라우저 메모리의 미리보기 주소
      return delay(db.me);
    },
    removeProfileImage: () => { db.me.profileImageUrl = null; return delay(db.me); },
    withdraw: () => fail('목업에서는 지원하지 않아요', 400),
    logout: () => location.reload(),

    searchMember: (query) => {
      const q = query.toLowerCase();
      const all = [db.me, ...Object.values(people)].filter((x) => x.username.toLowerCase().includes(q));
      return delay(all.map((p) => {
        if (p.id === db.me.id) return { member: p, relation: 'ME', requestId: null };
        const rec = db.received.find((r) => r.member.id === p.id);
        const sent = db.sent.find((r) => r.member.id === p.id);
        const relation = db.blocks.includes(p.id) ? 'BLOCKED' : db.friends.includes(p.id) ? 'FRIEND' : rec ? 'RECEIVED' : sent ? 'SENT' : 'NONE';
        return { member: p, relation, requestId: rec?.requestId ?? sent?.requestId ?? null };
      }));
    },
    getFriends: () => delay(db.friends.map((id) => people[id])),
    getFriendRequests: () => delay({ received: db.received, sent: db.sent }),
    sendFriendRequest: (username) => {
      const p = Object.values(people).find((x) => x.username === username);
      if (!p) return fail('해당 아이디의 회원이 없습니다', 404);
      db.sent.unshift({ requestId: ++seq, member: p, createdAt: now() });
      return delay(null);
    },
    acceptFriendRequest: (requestId) => {
      const r = db.received.find((x) => x.requestId === requestId);
      db.received = db.received.filter((x) => x.requestId !== requestId);
      if (r) db.friends.push(r.member.id);
      return delay(null);
    },
    declineFriendRequest: (requestId) => {
      db.received = db.received.filter((x) => x.requestId !== requestId);
      db.sent = db.sent.filter((x) => x.requestId !== requestId);
      return delay(null);
    },
    removeFriend: (friendId) => { db.friends = db.friends.filter((id) => id !== friendId); return delay(null); },

    getBlocks: () => delay(db.blocks.map((id) => people[id])),
    blockMember: (memberId) => {
      db.friends = db.friends.filter((id) => id !== memberId);
      db.blocks = [memberId, ...db.blocks.filter((id) => id !== memberId)];
      mockSendDisabled(memberId, 'BLOCKED_BY_ME');
      return delay(null);
    },
    unblockMember: (memberId) => {
      db.blocks = db.blocks.filter((id) => id !== memberId);
      mockSendDisabled(memberId, null);
      return delay(null);
    },

    getRooms: () => delay(db.rooms.map((r) => ({ ...r, lastMessage: mockLastMessage(r.id) }))),
    createRoom: (name, visibility = 'PRIVATE') => {
      const room = { id: ++seq, name, type: 'GROUP', visibility, ownerId: MOCK_ME, partner: null, memberCount: 1, createdAt: now(), unreadCount: 0 };
      db.rooms.unshift(room);
      setTimeout(() => roomListListeners.forEach((fn) => fn({ type: 'ROOM_CREATED', roomId: room.id, room: structuredClone(room) })), 100);
      return delay(room);
    },
    browseRooms: () => delay([]),
    joinRoom: (roomId) => fail('목업에서는 지원하지 않아요', 400),
    leaveRoom: (roomId) => { db.rooms = db.rooms.filter((r) => r.id !== roomId); return delay(null); },
    renameRoom: (roomId, name) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (room.ownerId !== MOCK_ME) return fail('방장만 이름을 바꿀 수 있습니다', 403);
      room.name = name;
      return delay(room);
    },
    changeVisibility: (roomId, visibility) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (room.ownerId !== MOCK_ME) return fail('방장만 할 수 있습니다', 403);
      room.visibility = visibility;
      return delay(room);
    },
    changeOwner: () => fail('목업에서는 지원하지 않아요', 400),
    getRoomMembers: () => delay([{ id: MOCK_ME, username: db.me.username, nickname: db.me.nickname, profileImageUrl: null, owner: true }]),
    inviteToRoom: (roomId) => delay(db.rooms.find((r) => r.id === roomId)),
    kickMember: () => delay(null),
    getRoomBans: () => delay([]),
    unbanMember: () => delay(null),
    openDirect: (friendId) => {
      let room = db.rooms.find((r) => r.type === 'DIRECT' && r.partner?.id === friendId);
      if (!room) {
        room = { id: ++seq, name: '1:1', type: 'DIRECT', ownerId: MOCK_ME, partner: people[friendId], createdAt: now(), unreadCount: 0 };
        db.rooms.unshift(room);
      }
      return delay(room);
    },
    hideRoom: (roomId) => {
      if (!db.rooms.some((r) => r.id === roomId)) return fail('채팅방을 찾을 수 없습니다', 404);
      db.rooms = db.rooms.filter((r) => r.id !== roomId); // mock: 다시 나타나는 건 흉내 내지 않음
      return delay(null);
    },
    deleteRoom: (roomId) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (!room) return fail('채팅방을 찾을 수 없습니다', 404);
      if (room.type === 'GROUP' && room.ownerId !== MOCK_ME) return fail('방을 만든 사람만 삭제할 수 있습니다', 403);
      db.rooms = db.rooms.filter((r) => r.id !== roomId);
      db.messages = db.messages.filter((m) => m.roomId !== roomId);
      setTimeout(() => roomListListeners.forEach((fn) => fn({ type: 'ROOM_DELETED', roomId, room: null })), 100);
      return delay(null);
    },
    editMessage: (roomId, messageId, content) => mockChangeMessage(roomId, messageId, (m) => {
      m.content = content.trim();
      m.mentions = mockMentions(m.content, m.senderId);
      m.editedAt = now();
    }, 'MESSAGE_UPDATED'),
    sendAttachment(roomId, file, content) {
      const image = /^image\/(png|jpeg|gif|webp)$/.test(file.type);
      const saved = {
        id: ++seq, roomId, senderId: MOCK_ME, sender: db.me.nickname, senderProfileImageUrl: db.me.profileImageUrl,
        content: content || '', sentAt: now(), editedAt: null, deleted: false, mentions: mockMentions(content, MOCK_ME),
        attachment: { type: image ? 'IMAGE' : 'FILE', name: file.name, size: file.size, url: URL.createObjectURL(file) },
      };
      db.messages.push(saved);
      (listeners[roomId] || []).forEach((cb) => cb(saved));
      return delay(saved);
    },
    hideMessage: (roomId, messageId) => {
      db.messages = db.messages.filter((m) => !(m.roomId === roomId && m.id === messageId));
      return delay(null);
    },
    deleteMessage: (roomId, messageId) => mockChangeMessage(roomId, messageId, (m) => {
      m.deleted = true;
      m.content = '';
    }, 'MESSAGE_DELETED'),
    markRead: (roomId) => {
      const room = db.rooms.find((r) => r.id === roomId);
      if (room) { room.unreadCount = 0; room.mentionCount = 0; }
      return delay(null);
    },
    getReads: () => delay([]),
    getPresence: (roomId) => {
      const member = (p, online) => ({ id: p.id, username: p.username, nickname: p.nickname, profileImageUrl: p.profileImageUrl, online });
      const members = [member(db.me, true), member(people[7], true), member(people[8], false)];
      return delay({ roomId, onlineCount: members.filter((m) => m.online).length, total: members.length, members });
    },
    getMessages(roomId, { before, after, around, size = 50 } = {}) {
      const room = db.messages.filter((m) => m.roomId === roomId);
      if (around != null) { // 서버와 같이: 그 메시지 + 앞뒤 절반씩
        const i = room.findIndex((m) => m.id === around);
        if (i < 0) return fail('메시지를 찾을 수 없습니다', 404);
        const half = Math.floor(size / 2);
        return delay(room.slice(Math.max(0, i - half), i + 1 + half));
      }
      if (after != null) return delay(room.filter((m) => m.id > after).slice(0, size)); // 그 이후 가장 오래된 size개
      const all = room.filter((m) => before == null || m.id < before);
      return delay(all.slice(-size)); // 서버와 같이: 조건에 맞는 것 중 최신 size개, 오래된 순
    },
    searchMessages(roomId, { query, before, size = 20 } = {}) {
      const q = query.trim().toLowerCase();
      if (!q || q.length > 100) return fail('검색어는 1~100자로 입력하세요', 400);
      const hits = db.messages
        .filter((m) => m.roomId === roomId && !m.deleted && (before == null || m.id < before))
        .filter((m) => (m.content || '').toLowerCase().includes(q) || (m.attachment?.name || '').toLowerCase().includes(q))
        .reverse(); // 최신순
      return delay(hits.slice(0, size));
    },
    connect(handlers) {
      setTimeout(handlers.onConnect, 300);
      return {
        subscribe(roomId, onMessage) {
          (listeners[roomId] ||= new Set()).add(onMessage);
          return () => listeners[roomId].delete(onMessage);
        },
        subscribeMyRooms(onEvent) {
          roomListListeners.add(onEvent);
          return () => roomListListeners.delete(onEvent);
        },
        subscribeFriends: () => () => {},
        subscribeAccount: () => () => {},
        subscribeErrors: () => () => {},
        subscribePresence: () => () => {}, // mock: 온라인 상태 변화 없음
        subscribeTyping: () => () => {}, // mock: 입력 중 알림 없음
        subscribeReads: () => () => {},
        sendTyping() {},
        send(message) {
          const saved = {
            ...message, id: ++seq, senderId: MOCK_ME, sender: db.me.nickname,
            senderProfileImageUrl: db.me.profileImageUrl, sentAt: now(),
            mentions: mockMentions(message.content, MOCK_ME),
          };
          db.messages.push(saved);
          setTimeout(() => {
            (listeners[message.roomId] || []).forEach((fn) => fn(structuredClone(saved)));
            roomListListeners.forEach((fn) => fn({
              type: 'MESSAGE_CREATED', roomId: saved.roomId, messageId: saved.id, senderId: MOCK_ME, mentionedIds: [], lastMessage: mockLastMessage(saved.roomId),
            }));
          }, 200);
        },
        connected: true,
      };
    },
  };

  window.ChatApi = MOCK ? mock : real;
  window.ChatApi.isMock = MOCK;
})();

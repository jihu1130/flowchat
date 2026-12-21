(function () {
  const api = window.ChatApi;
  const $ = (id) => document.getElementById(id);

  const els = {
    app: document.querySelector('.app'),
    nickModal: $('nickname-modal'), nickForm: $('nickname-form'), nickInput: $('nickname-input'),
    changeNick: $('change-nick'),
    roomForm: $('room-form'), roomInput: $('room-input'), roomList: $('room-list'),
    roomTitle: $('room-title'), status: $('conn-status'), back: $('back'),
    messages: $('messages'), msgForm: $('message-form'), msgInput: $('message-input'),
    toast: $('toast'),
    membersBtn: $('members-btn'), membersCount: $('members-count'), membersList: $('members-list'),
  };

  const state = {
    nickname: localStorage.getItem('flowchat.nickname') || '',
    myId: null, // 로그인 회원 id (/api/me). 없으면(mock) 닉네임으로 구분
    rooms: [],
    currentRoom: null,
    unsubscribe: null,
    socket: null,
    lastDate: null,
    lastSender: null,
    messages: [],        // 현재 방에서 화면에 있는 메시지 (오래된 순)
    hasMore: false,      // 더 이전 메시지가 남아 있는지
    loadingOlder: false, // 이전 메시지 불러오는 중
    presenceVersion: -1, // 마지막으로 반영한 접속자 정보 버전
    unsubscribePresence: null,
  };

  const PAGE_SIZE = 50;

  // ---------- 유틸 ----------
  const COLORS = ['#3b5bdb', '#0ca678', '#f08c00', '#e64980', '#7048e8', '#1098ad'];
  const colorOf = (s) => COLORS[[...String(s)].reduce((a, c) => a + c.charCodeAt(0), 0) % COLORS.length];

  function showToast(text) {
    els.toast.textContent = text;
    els.toast.classList.remove('hidden');
    clearTimeout(showToast.t);
    showToast.t = setTimeout(() => els.toast.classList.add('hidden'), 2500);
  }

  const fmtTime = (iso) => new Date(iso).toLocaleTimeString('ko-KR', { hour: 'numeric', minute: '2-digit' });
  const fmtDate = (iso) => new Date(iso).toLocaleDateString('ko-KR', { year: 'numeric', month: 'long', day: 'numeric', weekday: 'short' });

  function setStatus(kind) {
    const text = { on: '연결됨', off: '연결 끊김', wait: '연결 중…' }[kind];
    els.status.className = `status ${kind}`;
    els.status.textContent = api.isMock ? `${text} (mock)` : text;
  }

  // ---------- 닉네임 ----------
  function askNickname() {
    els.nickInput.value = state.nickname;
    els.nickModal.classList.remove('hidden');
    els.nickInput.focus();
  }
  els.nickForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const name = els.nickInput.value.trim();
    if (!name) return;
    state.nickname = name;
    localStorage.setItem('flowchat.nickname', name);
    els.changeNick.textContent = `${name} · 변경`;
    els.nickModal.classList.add('hidden');
    if (state.currentRoom) openRoom(state.currentRoom); // 내 메시지 표시 갱신
  });
  els.changeNick.addEventListener('click', askNickname);

  // ---------- 채팅방 목록 ----------
  /** 브라우저 탭 제목에 전체 안 읽은 수: "(3) FlowChat" */
  function updateTitle() {
    const total = state.rooms
      .filter((r) => r.id !== state.currentRoom?.id)
      .reduce((sum, r) => sum + (r.unreadCount || 0), 0);
    document.title = total > 0 ? `(${total > 99 ? '99+' : total}) FlowChat` : 'FlowChat';
  }

  function renderRooms() {
    updateTitle();
    els.roomList.innerHTML = '';
    if (state.rooms.length === 0) {
      const li = document.createElement('li');
      li.className = 'empty-rooms';
      li.textContent = '아직 채팅방이 없어요';
      els.roomList.append(li);
      return;
    }
    for (const room of state.rooms) {
      const li = document.createElement('li');
      li.classList.toggle('active', state.currentRoom?.id === room.id);
      const avatar = document.createElement('span');
      avatar.className = 'room-avatar';
      avatar.style.background = colorOf(room.name);
      avatar.textContent = room.name.charAt(0);
      const name = document.createElement('span');
      name.className = 'room-name';
      name.textContent = room.name;
      li.append(avatar, name);

      // 안 읽은 메시지 수 (지금 보고 있는 방은 표시 안 함)
      const unread = state.currentRoom?.id === room.id ? 0 : (room.unreadCount || 0);
      if (unread > 0) {
        const badge = document.createElement('span');
        badge.className = 'unread-badge';
        badge.textContent = unread > 99 ? '99+' : String(unread);
        badge.setAttribute('aria-label', `안 읽은 메시지 ${unread}개`);
        li.append(badge);
        li.classList.add('has-unread');
      }

      // 내가 만든 방에만 삭제 버튼
      if (isMyRoom(room)) {
        const del = document.createElement('button');
        del.type = 'button';
        del.className = 'room-delete';
        del.title = '채팅방 삭제';
        del.setAttribute('aria-label', `${room.name} 삭제`);
        del.textContent = '×';
        del.addEventListener('click', (e) => {
          e.stopPropagation(); // 방 열기 클릭과 분리
          deleteRoom(room);
        });
        li.append(del);
      }

      li.addEventListener('click', () => openRoom(room));
      els.roomList.append(li);
    }
  }

  /** 로그인했으면 회원 id로, mock이면 mock의 '나' id로 비교 */
  const isMyRoom = (room) => room.ownerId === (state.myId ?? (api.isMock ? api.mockMeId : undefined));

  async function deleteRoom(room) {
    if (!confirm(`'${room.name}' 채팅방을 삭제할까요?\n방의 모든 메시지도 함께 삭제되며 되돌릴 수 없어요.`)) return;
    try {
      await api.deleteRoom(room.id);
      removeRoom(room.id);
      showToast('채팅방을 삭제했어요');
    } catch (err) {
      console.error(err);
      showToast(err.message || '채팅방을 삭제하지 못했어요');
    }
  }

  /** 목록 맨 위(최신)에 방 추가. 이미 있으면 무시 */
  function addRoom(room) {
    if (state.rooms.some((r) => r.id === room.id)) return;
    state.rooms.unshift(room);
    renderRooms();
  }

  /** /topic/rooms 알림 처리: 방 생성/삭제, 다른 방의 새 메시지(안 읽은 수) 실시간 반영 */
  function onRoomListEvent(e) {
    if (e.type === 'MESSAGE_CREATED') {
      // 보고 있는 방은 방 메시지 구독에서 읽음 처리, 내가 보낸 건 세지 않음
      if (e.roomId === state.currentRoom?.id || e.senderId === state.myId) return;
      const room = state.rooms.find((r) => r.id === e.roomId);
      if (room) {
        room.unreadCount = (room.unreadCount || 0) + 1;
        renderRooms();
      }
    } else if (e.type === 'ROOM_CREATED') {
      addRoom(e.room);
    } else if (e.type === 'ROOM_DELETED') {
      const room = state.rooms.find((r) => r.id === e.roomId);
      const wasHere = state.currentRoom?.id === e.roomId;
      removeRoom(e.roomId);
      if (wasHere && room && !isMyRoom(room)) showToast('방장이 채팅방을 삭제했어요');
    }
  }

  /** 목록에서 방 제거. 보고 있던 방이면 화면도 닫기 */
  function removeRoom(roomId) {
    state.rooms = state.rooms.filter((r) => r.id !== roomId);
    if (state.currentRoom?.id === roomId) closeRoom();
    renderRooms();
  }

  function closeRoom() {
    state.unsubscribe?.();
    state.unsubscribe = null;
    resetMembers();
    state.currentRoom = null;
    state.messages = [];
    state.hasMore = false;
    els.roomTitle.textContent = '채팅방을 선택하세요';
    els.msgForm.hidden = true;
    els.messages.innerHTML = '<div class="empty">왼쪽에서 채팅방을 고르거나 새로 만들어 보세요.</div>';
    els.app.classList.remove('in-room');
  }

  // ---------- 읽음 처리 ----------
  // 한 번에 하나씩만 서버에 보내고, 그사이 더 읽은 게 있으면 끝난 뒤 최신 id로 한 번 더 보냄
  let readInFlight = false;
  let pendingRead = null; // { roomId, messageId }

  function markRead(roomId, messageId) {
    if (state.myId == null && !api.isMock) return; // 로그인 정보 없으면(skip-login) 저장 안 함
    if (messageId == null) return;
    if (!pendingRead || pendingRead.roomId !== roomId || messageId > pendingRead.messageId) {
      pendingRead = { roomId, messageId };
    }
    flushRead();
  }

  async function flushRead() {
    if (readInFlight || !pendingRead) return;
    const { roomId, messageId } = pendingRead;
    pendingRead = null;
    readInFlight = true;
    try {
      await api.markRead(roomId, messageId);
    } catch (err) {
      console.error('읽음 처리 실패', err); // 다음 메시지 때 다시 저장되므로 화면엔 알리지 않음
    } finally {
      readInFlight = false;
      flushRead();
    }
  }

  /** 지금 보고 있는 방의 마지막 메시지까지 읽음 (탭이 화면에 보일 때만) */
  function markCurrentRoomRead() {
    const room = state.currentRoom;
    const last = state.messages[state.messages.length - 1];
    if (!room || !last || document.hidden) return;
    markRead(room.id, last.id);
  }

  // 다른 탭을 보다가 돌아오면 그동안 온 메시지 읽음 처리
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) markCurrentRoomRead();
  });

  async function loadRooms() {
    try {
      state.rooms = await api.getRooms();
      // 보고 있는 방은 읽은 것으로 표시 (서버 반영이 늦어도 배지가 뜨지 않게)
      const current = state.rooms.find((r) => r.id === state.currentRoom?.id);
      if (current) current.unreadCount = 0;
      renderRooms();
    } catch (err) {
      console.error(err);
      showToast('채팅방 목록을 불러오지 못했어요');
    }
  }

  els.roomForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const name = els.roomInput.value.trim();
    if (!name) return;
    try {
      const room = await api.createRoom(name);
      els.roomInput.value = '';
      addRoom(room); // ROOM_CREATED 알림이 먼저 와도 중복 추가되지 않음
      openRoom(state.rooms.find((r) => r.id === room.id));
    } catch (err) {
      console.error(err);
      showToast('채팅방을 만들지 못했어요');
    }
  });

  // ---------- 메시지 ----------
  /** 내 메시지인지: 로그인했으면 회원 id로, 아니면(mock) 닉네임으로 비교 */
  const isMine = (m) => (state.myId != null ? m.senderId === state.myId : m.sender === state.nickname);
  /** 연속 메시지 묶기용 보낸 사람 키 (닉네임이 같아도 다른 사람이면 구분) */
  const senderKey = (m) => (m.senderId != null ? `id:${m.senderId}` : `name:${m.sender}`);

  function appendMessage(m) {
    els.messages.querySelector('.empty')?.remove();

    const day = m.sentAt.slice(0, 10);
    if (day !== state.lastDate) {
      const d = document.createElement('div');
      d.className = 'date-divider';
      d.textContent = fmtDate(m.sentAt);
      els.messages.append(d);
      state.lastDate = day;
      state.lastSender = null;
    }

    const mine = isMine(m);
    const wrap = document.createElement('div');
    wrap.className = 'msg' + (mine ? ' mine' : '');

    if (!mine && senderKey(m) !== state.lastSender) {
      const s = document.createElement('div');
      s.className = 'sender';
      s.textContent = m.sender;
      wrap.append(s);
    }
    const row = document.createElement('div');
    row.className = 'row';
    const bubble = document.createElement('div');
    bubble.className = 'bubble';
    bubble.textContent = m.content; // textContent로 XSS 방지
    const time = document.createElement('span');
    time.className = 'time';
    time.textContent = fmtTime(m.sentAt);
    row.append(bubble, time);
    wrap.append(row);
    els.messages.append(wrap);
    state.lastSender = senderKey(m);
  }

  const scrollToBottom = () => { els.messages.scrollTop = els.messages.scrollHeight; };

  /** 메시지 목록 맨 위 안내 문구 (이전 메시지 있음 / 불러오는 중 / 대화의 시작) */
  function historyStatusText() {
    if (state.loadingOlder) return '이전 메시지 불러오는 중…';
    return state.hasMore ? '위로 스크롤하면 이전 메시지를 볼 수 있어요' : '대화의 시작이에요';
  }

  /** state.messages 전체를 다시 그림 (이전 메시지를 앞에 붙일 때 날짜 구분선/이름 묶음을 맞추기 위해) */
  function renderMessages() {
    els.messages.innerHTML = '';
    state.lastDate = null;
    state.lastSender = null;
    if (state.messages.length === 0) {
      els.messages.innerHTML = '<div class="empty">첫 메시지를 보내 보세요 ✨</div>';
      return;
    }
    const status = document.createElement('div');
    status.className = 'history-status';
    status.textContent = historyStatusText();
    els.messages.append(status);
    state.messages.forEach(appendMessage);
  }

  function updateHistoryStatus() {
    const el = els.messages.querySelector('.history-status');
    if (el) el.textContent = historyStatusText();
  }

  /** 위로 스크롤했을 때: 화면의 가장 오래된 메시지보다 이전 메시지를 한 페이지 더 불러오기 */
  async function loadOlder() {
    const room = state.currentRoom;
    if (!room || !state.hasMore || state.loadingOlder || state.messages.length === 0) return;

    state.loadingOlder = true;
    updateHistoryStatus();
    try {
      const older = await api.getMessages(room.id, { before: state.messages[0].id, size: PAGE_SIZE });
      if (state.currentRoom !== room) return; // 그새 다른 방으로 이동

      state.hasMore = older.length === PAGE_SIZE;
      state.loadingOlder = false;

      // 앞에 붙여도 보던 위치가 튀지 않도록, 늘어난 높이만큼 스크롤 위치를 보정
      const prevHeight = els.messages.scrollHeight;
      const prevTop = els.messages.scrollTop;
      state.messages = [...older, ...state.messages];
      renderMessages();
      els.messages.scrollTop = els.messages.scrollHeight - prevHeight + prevTop;
    } catch (err) {
      console.error(err);
      showToast('이전 메시지를 불러오지 못했어요');
    } finally {
      if (state.currentRoom === room) {
        state.loadingOlder = false;
        updateHistoryStatus();
      }
    }
    fillViewportIfNeeded();
  }

  /** 메시지가 적어 스크롤이 생기지 않으면 스크롤 이벤트가 안 오므로 바로 더 불러오기 */
  function fillViewportIfNeeded() {
    if (state.hasMore && els.messages.scrollHeight <= els.messages.clientHeight) loadOlder();
  }

  els.messages.addEventListener('scroll', () => {
    if (els.messages.scrollTop < 80) loadOlder();
  });

  // ---------- 접속자 ----------
  /** REST 조회 결과와 실시간 알림을 같은 방식으로 반영. 예전 version이면 무시 */
  function applyPresence(p) {
    if (!state.currentRoom || p.roomId !== state.currentRoom.id) return;
    if (p.version < state.presenceVersion) return;
    state.presenceVersion = p.version;
    renderMembers(p.members);

    // 다른 사람의 입장/퇴장 안내 (내 입장/퇴장은 표시하지 않음)
    if (p.event && p.member && p.member.id !== state.myId) {
      addSystemNotice(`${p.member.nickname}님이 ${p.event === 'JOIN' ? '입장했어요' : '나갔어요'}`);
    }
  }

  function renderMembers(members) {
    els.membersBtn.hidden = false;
    els.membersCount.textContent = members.length;
    els.membersList.innerHTML = '';
    for (const m of members) {
      const li = document.createElement('li');
      const avatar = document.createElement('span');
      avatar.className = 'avatar';
      avatar.style.background = colorOf(m.nickname);
      avatar.textContent = m.nickname.charAt(0);
      const name = document.createElement('span');
      name.textContent = m.nickname;
      li.append(avatar, name);
      if (m.id === state.myId) {
        const me = document.createElement('span');
        me.className = 'me';
        me.textContent = '나';
        li.append(me);
      }
      els.membersList.append(li);
    }
  }

  /** 채팅 흐름 중간에 회색 안내 문구 (저장되지 않는 화면 표시용) */
  function addSystemNotice(text) {
    if (state.messages.length === 0 && els.messages.querySelector('.empty')) return; // 빈 방 안내 유지
    const nearBottom = els.messages.scrollHeight - els.messages.scrollTop - els.messages.clientHeight < 120;
    const div = document.createElement('div');
    div.className = 'system-notice';
    div.textContent = text;
    els.messages.append(div);
    state.lastSender = null; // 안내 뒤 메시지는 이름을 다시 표시
    if (nearBottom) scrollToBottom();
  }

  function resetMembers() {
    state.unsubscribePresence?.();
    state.unsubscribePresence = null;
    state.presenceVersion = -1;
    els.membersBtn.hidden = true;
    els.membersList.hidden = true;
    els.membersBtn.setAttribute('aria-expanded', 'false');
  }

  els.membersBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    const open = els.membersList.hidden;
    els.membersList.hidden = !open;
    els.membersBtn.setAttribute('aria-expanded', String(open));
  });
  document.addEventListener('click', (e) => {
    if (!els.membersList.hidden && !els.membersList.contains(e.target)) {
      els.membersList.hidden = true;
      els.membersBtn.setAttribute('aria-expanded', 'false');
    }
  });

  async function openRoom(room) {
    state.unsubscribe?.();
    resetMembers();
    state.currentRoom = room;
    state.messages = [];
    state.hasMore = false;
    state.loadingOlder = false;
    els.roomTitle.textContent = room.name;
    els.msgForm.hidden = false;
    els.app.classList.add('in-room');
    const listed = state.rooms.find((r) => r.id === room.id);
    if (listed) listed.unreadCount = 0; // 들어왔으니 배지 제거
    renderRooms();

    els.messages.innerHTML = '<div class="empty">불러오는 중…</div>';
    try {
      const list = await api.getMessages(room.id, { size: PAGE_SIZE });
      if (state.currentRoom !== room) return; // 그새 다른 방으로 이동
      state.messages = list;
      state.hasMore = list.length === PAGE_SIZE;
      renderMessages();
      scrollToBottom();
      fillViewportIfNeeded();
      markCurrentRoomRead(); // 최신 메시지까지 읽음 저장
    } catch (err) {
      console.error(err);
      els.messages.innerHTML = '<div class="empty">메시지를 불러오지 못했어요</div>';
    }

    if (state.socket) {
      // 접속자 알림을 먼저 구독해야, 내가 방 메시지를 구독하며 생기는 변화도 놓치지 않음
      state.unsubscribePresence = state.socket.subscribePresence(room.id, applyPresence);
      state.unsubscribe = state.socket.subscribe(room.id, (m) => {
        if (state.messages.some((x) => x.id === m.id)) return; // 이미 있는 메시지
        const nearBottom = els.messages.scrollHeight - els.messages.scrollTop - els.messages.clientHeight < 120;
        state.messages.push(m);
        if (state.messages.length === 1) renderMessages(); // 첫 메시지: 빈 안내 문구 대신 목록 그리기
        else appendMessage(m);
        if (nearBottom || isMine(m)) scrollToBottom();
        markCurrentRoomRead(); // 보고 있는 방에 온 메시지는 바로 읽음
      });
    }
    // 현재 접속자 목록 (그사이 온 알림이 더 최신이면 version 비교로 무시됨)
    api.getOnline(room.id).then(applyPresence).catch((err) => console.error(err));
    els.msgInput.focus();
  }

  function sendMessage() {
    const content = els.msgInput.value.trim();
    if (!content || !state.currentRoom) return;
    if (!state.socket?.connected) { showToast('서버와 연결되지 않았어요'); return; }
    state.socket.send({ roomId: state.currentRoom.id, sender: state.nickname, content });
    els.msgInput.value = '';
    autoResize();
  }

  els.msgForm.addEventListener('submit', (e) => { e.preventDefault(); sendMessage(); });
  els.msgInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); sendMessage(); }
  });
  function autoResize() {
    els.msgInput.style.height = 'auto';
    els.msgInput.style.height = Math.min(els.msgInput.scrollHeight, 140) + 'px';
  }
  els.msgInput.addEventListener('input', autoResize);

  els.back.addEventListener('click', () => {
    els.app.classList.remove('in-room');
  });

  // ---------- 시작 ----------
  let connectedOnce = false;

  function connectSocket() {
    setStatus('wait');
    try {
      state.socket = api.connect({
        onConnect: () => {
          setStatus('on');
          // 연결될 때마다(재연결 포함) 구독을 새로 걸어야 함
          state.unsubscribeRoomList?.();
          state.unsubscribeRoomList = state.socket.subscribeRoomList(onRoomListEvent);
          if (connectedOnce) loadRooms(); // 끊긴 동안 놓친 방 변경 반영
          connectedOnce = true;
          if (state.currentRoom) openRoom(state.currentRoom); // 재연결 시 재구독
        },
        onDisconnect: () => setStatus('off'),
      });
    } catch (err) {
      console.error(err);
      setStatus('off');
    }
  }

  async function init() {
    // 로그인한 사용자가 있으면 그 닉네임 사용, 없으면(mock/skip-login) 닉네임 직접 입력
    let me = null;
    try { me = await api.getMe(); } catch (err) { console.error(err); }

    if (me) {
      state.nickname = me.nickname;
      state.myId = me.id;
      els.changeNick.textContent = `${me.nickname} · 로그아웃`;
      els.changeNick.title = '로그아웃';
      els.changeNick.removeEventListener('click', askNickname);
      els.changeNick.addEventListener('click', () => api.logout());
    } else if (state.nickname) {
      els.changeNick.textContent = `${state.nickname} · 변경`;
    } else {
      askNickname();
    }
    loadRooms();
    connectSocket();
  }
  init();
})();

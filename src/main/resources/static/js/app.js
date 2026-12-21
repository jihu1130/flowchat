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
  };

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
  function renderRooms() {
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

  /** /topic/rooms 알림 처리: 다른 사람이 만들거나 지운 방을 실시간 반영 */
  function onRoomListEvent(e) {
    if (e.type === 'ROOM_CREATED') {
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
    state.currentRoom = null;
    els.roomTitle.textContent = '채팅방을 선택하세요';
    els.msgForm.hidden = true;
    els.messages.innerHTML = '<div class="empty">왼쪽에서 채팅방을 고르거나 새로 만들어 보세요.</div>';
    els.app.classList.remove('in-room');
  }

  async function loadRooms() {
    try {
      state.rooms = await api.getRooms();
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

  async function openRoom(room) {
    state.unsubscribe?.();
    state.currentRoom = room;
    state.lastDate = null;
    state.lastSender = null;
    els.roomTitle.textContent = room.name;
    els.msgForm.hidden = false;
    els.app.classList.add('in-room');
    renderRooms();

    els.messages.innerHTML = '<div class="empty">불러오는 중…</div>';
    try {
      const list = await api.getMessages(room.id);
      if (state.currentRoom !== room) return; // 그새 다른 방으로 이동
      els.messages.innerHTML = list.length ? '' : '<div class="empty">첫 메시지를 보내 보세요 ✨</div>';
      list.forEach(appendMessage);
      scrollToBottom();
    } catch (err) {
      console.error(err);
      els.messages.innerHTML = '<div class="empty">메시지를 불러오지 못했어요</div>';
    }

    if (state.socket) {
      state.unsubscribe = state.socket.subscribe(room.id, (m) => {
        const nearBottom = els.messages.scrollHeight - els.messages.scrollTop - els.messages.clientHeight < 120;
        appendMessage(m);
        if (nearBottom || isMine(m)) scrollToBottom();
      });
    }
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

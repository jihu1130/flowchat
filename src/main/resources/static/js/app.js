(function () {
  const api = window.ChatApi;
  const $ = (id) => document.getElementById(id);

  const els = {
    app: document.querySelector('.app'),
    nickModal: $('nickname-modal'), nickForm: $('nickname-form'), nickInput: $('nickname-input'),
    meBtn: $('me-btn'), meAvatar: $('me-avatar'), meName: $('me-name'),
    tabChats: $('tab-chats'), tabFriends: $('tab-friends'), requestBadge: $('request-badge'),
    panelChats: $('panel-chats'), panelFriends: $('panel-friends'),
    adminLink: $('admin-link'),
    roomForm: $('room-form'), roomInput: $('room-input'), roomList: $('room-list'), roomVisibility: $('room-visibility'),
    browseToggle: $('browse-toggle'), browsePanel: $('browse-panel'), browseForm: $('browse-form'),
    browseInput: $('browse-input'), browseList: $('browse-list'),
    roomInfoBtn: $('room-info-btn'),
    roomModal: $('room-modal'), roomModalTitle: $('room-modal-title'), roomModalSub: $('room-modal-sub'),
    roomModalClose: $('room-modal-close'), roomModalCount: $('room-modal-count'),
    roomMemberList: $('room-member-list'), roomInviteList: $('room-invite-list'), roomLeave: $('room-leave'),
    friendSearchForm: $('friend-search-form'), friendSearchInput: $('friend-search-input'), friendSearchResult: $('friend-search-result'),
    receivedList: $('received-list'), sentList: $('sent-list'), friendList: $('friend-list'),
    receivedCount: $('received-count'), sentCount: $('sent-count'), friendCount: $('friend-count'),
    roomTitle: $('room-title'), roomSubtitle: $('room-subtitle'),
    status: $('conn-status'), back: $('back'),
    messages: $('messages'), msgForm: $('message-form'), msgInput: $('message-input'),
    searchBtn: $('search-btn'), searchPanel: $('search-panel'), searchForm: $('search-form'), searchInput: $('search-input'),
    searchClose: $('search-close'), searchStatus: $('search-status'), searchResults: $('search-results'), searchMore: $('search-more'),
    jumpLatest: $('jump-latest'), jumpLatestText: $('jump-latest-text'),
    attachBtn: $('attach-btn'), attachInput: $('attach-input'), sendBtn: $('send-btn'), charOver: $('char-over'),
    editBanner: $('edit-banner'), editPreview: $('edit-preview'), editCancel: $('edit-cancel'),
    typingIndicator: $('typing-indicator'), mentionList: $('mention-list'),
    toast: $('toast'),
    membersBtn: $('members-btn'), membersCount: $('members-count'), membersList: $('members-list'),
    profileModal: $('profile-modal'), profileClose: $('profile-close'), profileAvatar: $('profile-avatar'),
    profileImageInput: $('profile-image-input'), profileImageRemove: $('profile-image-remove'),
    profileForm: $('profile-form'), profileUsername: $('profile-username'),
    profileNickname: $('profile-nickname'), profileStatus: $('profile-status'),
    passwordForm: $('password-form'), pwCurrent: $('pw-current'), pwNew: $('pw-new'), pwConfirm: $('pw-confirm'),
    logoutBtn: $('logout-btn'),
  };

  const state = {
    me: null,            // 로그인 사용자 { id, username, nickname, statusMessage, profileImageUrl }
    nickname: localStorage.getItem('flowchat.nickname') || '', // 로그인 정보 없을 때(skip-login)만 사용
    rooms: [],
    currentRoom: null,
    unsubscribe: null,
    socket: null,
    lastDate: null,
    lastSender: null,
    messages: [],        // 현재 방에서 화면에 있는 메시지 (오래된 순)
    hasMore: false,      // 더 이전 메시지가 남아 있는지
    loadingOlder: false, // 이전 메시지 불러오는 중
    atLatest: true,      // 화면 맨 아래가 최신 메시지인지 (검색 결과로 대화 중간에 가면 false)
    loadingNewer: false, // 대화 중간에서 아래로 더 새 메시지 불러오는 중
    bufferedNew: [],     // 대화 중간에 있는 동안 실시간으로 온 메시지 (최신까지 내려가면 붙임)
    unseenIds: new Set(), // 맨 아래가 최신이지만 위로 올려 보는 동안 아래에 붙은 새 메시지 id (내려가면 비움)
    viewSeq: 0,          // 메시지 목록 요청 번호 (최신/이동을 연달아 누를 때 옛 응답 무시)
    presenceMembers: [], // 현재 방 참여자 [{ id, nickname, profileImageUrl, online }]
    presencePending: null, // 목록을 받는 동안 온 온라인/오프라인 알림 (받는 중이 아니면 null)
    presenceSeq: 0, // 목록 요청 번호 (늦게 온 옛 응답 무시용)
    unsubscribePresence: null,
    unsubscribeTyping: null,
    reads: new Map(),    // 현재 방 참여자 memberId → 읽은 마지막 메시지 id (읽음 표시용)
    unsubscribeReads: null,
    drafts: new Map(),   // 방 id → 보내지 않고 쓰다 만 글 (다른 방에 가 있는 동안 보관)
    editing: null,       // 입력창에서 수정 중인 메시지 { id, roomId, original, draft }
    typers: new Map(),   // 입력 중인 다른 사람 memberId → { nickname, timer }
    typingSentAt: 0,     // 내가 마지막으로 "입력 중"을 보낸 시각 (0 = 안 보내는 중)
    friends: [],
    blocks: [],          // 내가 차단한 회원
    withdrawing: false,  // 탈퇴 요청을 보낸 뒤 (로그아웃 안내를 띄우지 않으려고)
    requests: { received: [], sent: [] },
  };

  const PAGE_SIZE = 50;
  // 방 안 메시지 검색 상태 (closeRoom 등에서 먼저 쓰일 수 있어 위에 둠)
  const SEARCH_SIZE = 20;
  const search = { query: '', results: [], hasMore: false, loading: false, seq: 0, timer: null, activeId: null };
  const myId = () => state.me?.id ?? null;

  // 좁은 화면(휴대폰)에서는 Shift+Enter 안내가 두 줄로 넘치고 쓸 일도 없으니 짧게
  const narrow = window.matchMedia('(max-width: 720px)');
  const setInputHint = () => { els.msgInput.placeholder = narrow.matches ? '메시지 입력' : '메시지 입력 (Shift+Enter로 줄바꿈)'; };
  setInputHint();
  narrow.addEventListener('change', setInputHint);

  // ---------- 유틸 ----------
  // 사진이 없을 때 아바타 색 (흰 글자가 읽히는 진하기)
  const COLORS = ['#4d6b8a', '#8a5a44', '#6b6a3a', '#6a4d72', '#3f6f66', '#7a4a55'];
  const colorOf = (s) => COLORS[[...String(s)].reduce((a, c) => a + c.charCodeAt(0), 0) % COLORS.length];

  /** 아바타 요소 채우기: 사진이 있으면 사진, 없으면 이름 첫 글자 + 색 */
  function fillAvatar(el, name, imageUrl) {
    el.innerHTML = '';
    el.style.background = '';
    if (imageUrl) {
      const img = document.createElement('img');
      img.src = imageUrl;
      img.alt = '';
      img.loading = 'lazy';
      el.append(img);
    } else {
      el.style.background = colorOf(name || '?');
      el.textContent = (name || '?').charAt(0);
    }
    return el;
  }

  function avatar(name, imageUrl, size = '') {
    const el = document.createElement('span');
    el.className = `avatar ${size}`.trim();
    return fillAvatar(el, name, imageUrl);
  }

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

  function button(text, className, onClick) {
    const b = document.createElement('button');
    b.type = 'button';
    b.className = className;
    b.textContent = text;
    b.addEventListener('click', (e) => { e.stopPropagation(); onClick(e); });
    return b;
  }

  // ---------- 탭 ----------
  function switchTab(name) {
    const tabs = { chats: [els.tabChats, els.panelChats], friends: [els.tabFriends, els.panelFriends] };
    for (const [key, [tab, panel]] of Object.entries(tabs)) {
      const on = key === name;
      tab.classList.toggle('active', on);
      tab.setAttribute('aria-selected', String(on));
      panel.hidden = !on;
    }
    if (name === 'friends') loadFriends();
  }
  els.tabChats.addEventListener('click', () => switchTab('chats'));
  els.tabFriends.addEventListener('click', () => switchTab('friends'));

  // ---------- 내 정보 / 닉네임 (skip-login) ----------
  function renderMe() {
    const name = state.me?.nickname || state.nickname || '닉네임 설정';
    fillAvatar(els.meAvatar, name, state.me?.profileImageUrl);
    els.meName.textContent = name;
  }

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
    els.nickModal.classList.add('hidden');
    renderMe();
    if (state.currentRoom) openRoom(state.currentRoom); // 내 메시지 표시 갱신
  });
  els.meBtn.addEventListener('click', () => (state.me ? openProfile() : askNickname()));

  // ---------- 프로필 설정 ----------
  function openProfile() {
    const me = state.me;
    fillAvatar(els.profileAvatar, me.nickname, me.profileImageUrl);
    els.profileUsername.textContent = `@${me.username}`;
    els.profileNickname.value = me.nickname;
    els.profileStatus.value = me.statusMessage || '';
    els.profileImageRemove.hidden = !me.profileImageUrl;
    els.passwordForm.reset();
    withdrawForm.reset();
    els.profileModal.querySelectorAll('details').forEach((d) => { d.open = false; });
    els.profileModal.classList.remove('hidden');
    els.profileNickname.focus();
  }
  const closeProfile = () => els.profileModal.classList.add('hidden');
  els.profileClose.addEventListener('click', closeProfile);
  els.profileModal.addEventListener('click', (e) => { if (e.target === els.profileModal) closeProfile(); });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && !els.profileModal.classList.contains('hidden')) closeProfile();
  });

  /** 내 정보가 바뀌면 헤더/모달/화면의 내 메시지에 반영 */
  function applyMe(me) {
    state.me = me;
    renderMe();
    fillAvatar(els.profileAvatar, me.nickname, me.profileImageUrl);
    els.profileImageRemove.hidden = !me.profileImageUrl;
  }

  els.profileForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    try {
      applyMe(await api.updateProfile(els.profileNickname.value.trim(), els.profileStatus.value.trim()));
      showToast('프로필을 저장했어요');
      closeProfile();
    } catch (err) {
      showToast(err.message || '프로필을 저장하지 못했어요');
    }
  });

  els.profileImageInput.addEventListener('change', async () => {
    const file = els.profileImageInput.files[0];
    els.profileImageInput.value = ''; // 같은 파일을 다시 골라도 change가 오도록
    if (!file) return;
    if (file.size > 2 * 1024 * 1024) { showToast('이미지는 2MB 이하여야 해요'); return; }
    try {
      applyMe(await api.uploadProfileImage(file));
      showToast('프로필 사진을 바꿨어요');
    } catch (err) {
      showToast(err.message || '사진을 올리지 못했어요');
    }
  });

  els.profileImageRemove.addEventListener('click', async () => {
    try {
      applyMe(await api.removeProfileImage());
      showToast('프로필 사진을 삭제했어요');
    } catch (err) {
      showToast(err.message || '사진을 삭제하지 못했어요');
    }
  });

  els.passwordForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (els.pwNew.value !== els.pwConfirm.value) { showToast('새 비밀번호 확인이 일치하지 않아요'); return; }
    try {
      await api.changePassword(els.pwCurrent.value, els.pwNew.value);
      els.passwordForm.reset();
      els.passwordForm.closest('details').open = false;
      showToast('비밀번호를 변경했어요');
    } catch (err) {
      showToast(err.message || '비밀번호를 변경하지 못했어요');
    }
  });

  els.logoutBtn.addEventListener('click', () => api.logout());

  // 회원 탈퇴
  const withdrawForm = $('withdraw-form');
  withdrawForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (state.withdrawing || !confirm('정말 탈퇴할까요?\n되돌릴 수 없어요.')) return;
    state.withdrawing = true; // 응답보다 SIGNED_OUT 알림이 먼저 올 수 있음
    try {
      await api.withdraw($('withdraw-pw').value);
      location.assign('/login');
    } catch (err) {
      state.withdrawing = false;
      showToast(err.message || '탈퇴하지 못했어요');
    }
  });

  // ---------- 친구 ----------
  async function loadFriends() {
    if (!state.me) return;
    try {
      const [friends, requests, blocks] = await Promise.all([api.getFriends(), api.getFriendRequests(), api.getBlocks()]);
      state.friends = friends;
      state.blocks = blocks;
      state.requests = requests;
      renderFriends();
    } catch (err) {
      console.error(err);
      showToast('친구 목록을 불러오지 못했어요');
    }
  }

  function personRow(member, actions = []) {
    const li = document.createElement('li');
    li.className = 'person';
    const info = document.createElement('div');
    info.className = 'person-info';
    const name = document.createElement('strong');
    name.textContent = member.nickname;
    const sub = document.createElement('small');
    sub.textContent = member.statusMessage || `@${member.username}`;
    info.append(name, sub);
    const box = document.createElement('div');
    box.className = 'person-actions';
    box.append(...actions);
    li.append(avatar(member.nickname, member.profileImageUrl), info, box);
    return li;
  }

  function emptyRow(text) {
    const li = document.createElement('li');
    li.className = 'people-empty';
    li.textContent = text;
    return li;
  }

  function renderFriends() {
    const { received, sent } = state.requests;
    els.receivedList.replaceChildren(...(received.length ? received.map((r) => personRow(r.member, [
      button('수락', 'btn-sm primary', () => friendAction(() => api.acceptFriendRequest(r.requestId), `${r.member.nickname}님과 친구가 됐어요`)),
      button('거절', 'btn-sm ghost', () => friendAction(() => api.declineFriendRequest(r.requestId))),
    ])) : [emptyRow('받은 요청이 없어요')]));

    els.sentList.replaceChildren(...(sent.length ? sent.map((r) => personRow(r.member, [
      button('취소', 'btn-sm ghost', () => friendAction(() => api.declineFriendRequest(r.requestId), '요청을 취소했어요')),
    ])) : [emptyRow('보낸 요청이 없어요')]));

    els.friendList.replaceChildren(...(state.friends.length ? state.friends.map((f) => personRow(f, [
      button('채팅', 'btn-sm primary', () => startDirect(f)),
      button('삭제', 'btn-sm ghost', () => {
        if (confirm(`${f.nickname}님을 친구에서 삭제할까요?`)) friendAction(() => api.removeFriend(f.id), '친구를 삭제했어요');
      }),
      button('차단', 'btn-sm ghost', () => blockMember(f)),
    ])) : [emptyRow('아직 친구가 없어요. 아이디로 검색해 친구를 추가해 보세요')]));

    $('block-count').textContent = state.blocks.length || '';
    $('block-list').replaceChildren(...(state.blocks.length ? state.blocks.map((m) => personRow({ ...m, statusMessage: null }, [
      button('차단 해제', 'btn-sm primary', () => unblockMember(m)),
    ])) : [emptyRow('차단한 사람이 없어요')]));

    els.receivedCount.textContent = received.length || '';
    els.sentCount.textContent = sent.length || '';
    els.friendCount.textContent = state.friends.length || '';
    els.requestBadge.hidden = received.length === 0;
    els.requestBadge.textContent = received.length;
  }

  /** 친구 관련 요청 실행 → 성공하면 목록/검색 결과 새로고침 */
  async function friendAction(fn, successText) {
    try {
      await fn();
      if (successText) showToast(successText);
      await loadFriends();
      if (els.friendSearchInput.value.trim()) searchMember(els.friendSearchInput.value.trim());
    } catch (err) {
      showToast(err.message || '요청을 처리하지 못했어요');
    }
  }

  // ---------- 차단 ----------
  function blockMember(member) {
    if (!confirm(`${member.nickname}님을 차단할까요?\n친구에서 빠지고 1:1 채팅을 서로 보낼 수 없어요. 상대에게는 알리지 않아요.`)) return;
    friendAction(async () => {
      await api.blockMember(member.id);
      applyBlocked(member.id, true);
    }, `${member.nickname}님을 차단했어요`);
  }
  function unblockMember(member) {
    friendAction(async () => {
      await api.unblockMember(member.id);
      applyBlocked(member.id, false);
    }, '차단을 풀었어요');
  }
  /** 차단·해제를 그 사람과의 1:1 방에 반영 (탈퇴한 상대의 방은 그대로) */
  function applyBlocked(memberId, blocked) {
    for (const room of new Set([...state.rooms, state.currentRoom])) {
      if (room?.partner?.id === memberId && room.sendDisabled !== 'WITHDRAWN') room.sendDisabled = blocked ? 'BLOCKED_BY_ME' : null;
    }
    updateSendable();
  }

  /** 아이디 검색: 비슷한 순으로 여러 명 (abc → abcd, abd → abcd 도 뒤쪽에) */
  async function searchMember(query) {
    els.friendSearchResult.replaceChildren();
    try {
      const results = await api.searchMember(query);
      if (!results.length) {
        const p = document.createElement('p');
        p.className = 'search-empty';
        p.textContent = '비슷한 아이디의 회원이 없어요';
        els.friendSearchResult.replaceChildren(p);
        return;
      }
      const list = document.createElement('ul');
      list.className = 'people-list search';
      list.append(...results.map((r) => {
        const m = r.member;
        const actions = {
          ME: [Object.assign(document.createElement('span'), { className: 'tag', textContent: '나' })],
          FRIEND: [button('채팅', 'btn-sm primary', () => startDirect(m))],
          SENT: [button('요청 취소', 'btn-sm ghost', () => friendAction(() => api.declineFriendRequest(r.requestId), '요청을 취소했어요'))],
          RECEIVED: [button('수락', 'btn-sm primary', () => friendAction(() => api.acceptFriendRequest(r.requestId), `${m.nickname}님과 친구가 됐어요`))],
          BLOCKED: [button('차단 해제', 'btn-sm ghost', () => unblockMember(m))],
          NONE: [button('친구 요청', 'btn-sm primary', () => friendAction(() => api.sendFriendRequest(m.username), '친구 요청을 보냈어요'))],
        }[r.relation];
        // 검색 결과에서는 상태 메시지 대신 아이디를 보여 줘야 어떤 아이디가 걸렸는지 알 수 있음
        return personRow({ ...m, statusMessage: null }, actions);
      }));
      els.friendSearchResult.replaceChildren(list);
    } catch (err) {
      const p = document.createElement('p');
      p.className = 'search-empty';
      p.textContent = err.message || '검색하지 못했어요';
      els.friendSearchResult.replaceChildren(p);
    }
  }
  els.friendSearchForm.addEventListener('submit', (e) => {
    e.preventDefault();
    const q = els.friendSearchInput.value.trim();
    if (q) searchMember(q);
  });

  /** /user/queue/friends 알림 */
  function onFriendEvent(e) {
    const name = e.member?.nickname ?? '누군가';
    const text = {
      REQUEST_RECEIVED: `${name}님이 친구 요청을 보냈어요`,
      REQUEST_ACCEPTED: `${name}님과 친구가 됐어요`,
    }[e.type];
    if (text) showToast(text);
    if (e.type === 'BLOCKED' || e.type === 'UNBLOCKED') applyBlocked(e.member.id, e.type === 'BLOCKED');
    loadFriends();
    // 검색 결과 카드의 버튼(요청 취소/수락 등)도 최신 관계로
    if (els.friendSearchResult.childElementCount && els.friendSearchInput.value.trim()) searchMember(els.friendSearchInput.value.trim());
  }

  /** 친구와 1:1 채팅 시작 (있으면 기존 방) */
  async function startDirect(friend) {
    try {
      const room = await api.openDirect(friend.id);
      if (addRoom(room)) loadRooms(); // 숨겼던 방이면 마지막 메시지는 목록으로 받아야 함
      switchTab('chats');
      openRoom(state.rooms.find((r) => r.id === room.id));
    } catch (err) {
      showToast(err.message || '채팅을 시작하지 못했어요');
    }
  }

  // ---------- 채팅방 목록 ----------
  const isDirect = (room) => room.type === 'DIRECT';
  const roomName = (room) => (isDirect(room) ? (room.partner?.nickname ?? '알 수 없음') : room.name);
  const isAdmin = () => state.me?.role === 'ADMIN';
  const isPublicRoom = (room) => !isDirect(room) && room.visibility === 'PUBLIC';
  /** 방 정보 창의 "방 삭제"(모두에게서): 단체방 방장, 공개 방은 관리자도 */
  const canDeleteRoom = (room) => !isDirect(room) && myId() != null && (room.ownerId === myId() || (isAdmin() && isPublicRoom(room)));
  const roomKindText = (room) => isDirect(room) ? '1:1 채팅'
    : `${isPublicRoom(room) ? '공개' : '비공개'} · ${room.memberCount ?? 1}명`;

  /** 브라우저 탭 제목에 전체 안 읽은 수: "(3) flowchat" */
  function updateTitle() {
    const total = state.rooms
      .filter((r) => r.id !== state.currentRoom?.id)
      .reduce((sum, r) => sum + (r.unreadCount || 0), 0);
    document.title = total > 0 ? `(${total > 99 ? '99+' : total}) flowchat` : 'flowchat';
  }

  /** 방의 최근 대화 시각: 마지막 메시지, 없으면 만든 시각 */
  const roomActivity = (room) => room.lastMessage?.sentAt || room.createdAt || '';
  function sortRooms() {
    const later = (a, b) => (a < b ? 1 : a > b ? -1 : 0);
    state.rooms.sort((a, b) => later(roomActivity(a), roomActivity(b)) || later(a.lastMessage?.id ?? 0, b.lastMessage?.id ?? 0));
  }

  function previewText(room) {
    const m = room.lastMessage;
    if (!m) return '';
    const text = m.preview || { IMAGE: '사진', FILE: '파일' }[m.attachmentType] || '';
    if (m.senderId === myId()) return `나: ${text}`;
    return isDirect(room) ? text : `${m.sender}: ${text}`;
  }

  /** 목록의 시각: 오늘은 시간, 올해는 날짜, 그 전은 연도까지 */
  function fmtRoomTime(iso) {
    const d = new Date(iso);
    const today = new Date();
    if (d.toDateString() === today.toDateString()) return fmtTime(iso);
    return d.toLocaleDateString('ko-KR', d.getFullYear() === today.getFullYear()
      ? { month: 'long', day: 'numeric' } : { year: 'numeric', month: 'numeric', day: 'numeric' });
  }

  function roomItem(room) {
    const li = document.createElement('li');
    li.classList.toggle('active', state.currentRoom?.id === room.id);
    const name = document.createElement('span');
    name.className = 'room-name';
    name.textContent = roomName(room);
    const top = document.createElement('div');
    top.className = 'room-top';
    top.append(name);
    const text = document.createElement('div');
    text.className = 'room-text';
    text.append(top);
    li.append(isDirect(room) ? avatar(roomName(room), room.partner?.profileImageUrl) : avatar(room.name, null, 'square'), text);
    if (!isDirect(room)) li.title = roomKindText(room);
    if (isPublicRoom(room)) {
      const kind = document.createElement('span');
      kind.className = 'room-kind';
      kind.textContent = '공개';
      top.append(kind);
    }
    if (room.lastMessage) {
      const time = document.createElement('span');
      time.className = 'room-time';
      time.textContent = fmtRoomTime(room.lastMessage.sentAt);
      top.append(time);
    }

    // 둘째 줄: 마지막 메시지 + 안 읽은 수
    const bottom = document.createElement('div');
    bottom.className = 'room-bottom';
    const preview = document.createElement('span');
    preview.className = 'room-preview';
    preview.textContent = previewText(room);
    bottom.append(preview);

    // 안 읽은 메시지 수 (지금 보고 있는 방은 표시 안 함)
    const unread = state.currentRoom?.id === room.id ? 0 : (room.unreadCount || 0);
    if (unread > 0 && room.mentionCount > 0) {
      const at = document.createElement('span');
      at.className = 'mention-badge';
      at.textContent = '@';
      at.title = `나를 멘션한 메시지 ${room.mentionCount}개`;
      at.setAttribute('role', 'img');
      at.setAttribute('aria-label', at.title);
      bottom.append(at);
    }
    if (unread > 0) {
      const badge = document.createElement('span');
      badge.className = 'unread-badge';
      badge.textContent = unread > 99 ? '99+' : String(unread);
      badge.setAttribute('aria-label', `안 읽은 메시지 ${unread}개`);
      bottom.append(badge);
      li.classList.add('has-unread');
    }
    if (room.lastMessage || unread > 0) text.append(bottom);

    // X = 내 목록에서만 숨기기 (1:1 방·단체방 모두, 다른 사람에게는 변화 없음)
    const hide = button('×', 'room-delete', (e) => { e.stopPropagation(); hideRoom(room); });
    hide.title = '목록에서 숨기기 (새 메시지가 오면 다시 나타나요)';
    hide.setAttribute('aria-label', `${roomName(room)} 목록에서 숨기기`);
    li.append(hide);

    li.addEventListener('click', () => openRoom(room));
    return li;
  }

  function sectionTitle(text) {
    const li = document.createElement('li');
    li.className = 'list-section';
    li.textContent = text;
    return li;
  }

  function renderRooms() {
    updateTitle();
    const direct = state.rooms.filter(isDirect);
    const group = state.rooms.filter((r) => !isDirect(r));
    const items = [];
    if (direct.length) items.push(sectionTitle('1:1 채팅'), ...direct.map(roomItem));
    items.push(sectionTitle('단체 채팅'));
    if (group.length) items.push(...group.map(roomItem));
    else {
      const li = document.createElement('li');
      li.className = 'empty-rooms';
      li.textContent = '참여한 단체방이 없어요. 새로 만들거나 공개 방을 둘러보세요';
      items.push(li);
    }
    els.roomList.replaceChildren(...items);
  }

  /** 목록 X: 내 목록에서만 숨기기. 참여는 그대로라 새 메시지가 오면 다시 보임 (지우는 게 아니라 확인 창 없이) */
  async function hideRoom(room) {
    try {
      await api.hideRoom(room.id);
      removeRoom(room.id);
      showToast(`'${roomName(room)}' 대화를 목록에서 숨겼어요. 새 메시지가 오면 다시 나타나요`);
    } catch (err) {
      console.error(err);
      showToast(err.message || '목록에서 숨기지 못했어요');
    }
  }

  /** 방 정보 창의 "방 삭제": 모든 참여자에게서 방과 메시지를 지움 (방장, 공개 방은 관리자도) */
  async function deleteRoom(room) {
    const msg = `'${room.name}' 방을 삭제할까요?\n모든 참여자에게서 방과 메시지가 사라지고 되돌릴 수 없어요.\n나만 빠지려면 '방 나가기', 목록에서만 치우려면 목록의 X를 쓰세요.`;
    if (!confirm(msg)) return;
    try {
      await api.deleteRoom(room.id);
      closeRoomModal();
      removeRoom(room.id);
      showToast('방을 삭제했어요');
    } catch (err) {
      console.error(err);
      showToast(err.message || '방을 삭제하지 못했어요');
    }
  }

  /** 목록 맨 위(최신)에 방 추가. 이미 있으면 무시 */
  function addRoom(room) {
    if (state.rooms.some((r) => r.id === room.id)) return false;
    state.rooms.unshift(room);
    renderRooms();
    return true;
  }

  /** 방 목록 알림 처리 (/topic/rooms: 공개 방, /user/queue/rooms: 내 1:1 방) */
  function onRoomListEvent(e) {
    if (e.type === 'MESSAGE_CREATED') {
      const listed = state.rooms.find((r) => r.id === e.roomId);
      if (listed && e.lastMessage && e.lastMessage.id >= (listed.lastMessage?.id ?? 0)) {
        listed.lastMessage = e.lastMessage;
        sortRooms();
        renderRooms();
      }
      // 보고 있는 방은 방 메시지 구독에서 읽음 처리, 내가 보낸 건 세지 않음
      if (e.roomId === state.currentRoom?.id || e.senderId === myId()) return;
      const room = state.rooms.find((r) => r.id === e.roomId);
      if (room) {
        room.unreadCount = (room.unreadCount || 0) + 1;
        if (e.mentionedIds?.includes(myId())) {
          room.mentionCount = (room.mentionCount || 0) + 1;
          showToast(isDirect(room) ? `${roomName(room)}님이 나를 멘션했어요` : `'${room.name}' 방에서 나를 멘션했어요`);
        }
        renderRooms();
      } else {
        loadRooms(); // 목록에 없는 방(방금 생긴 1:1 방 등) → 목록 새로 받기
      }
    } else if (e.type === 'LAST_MESSAGE_CHANGED') {
      const room = state.rooms.find((r) => r.id === e.roomId);
      if (!room) return;
      room.lastMessage = e.lastMessage;
      sortRooms();
      renderRooms();
    } else if (e.type === 'PARTNER_WITHDRAWN') {
      for (const room of [state.rooms.find((r) => r.id === e.roomId), state.currentRoom]) {
        if (room?.id === e.roomId) { room.partner = e.room.partner; room.sendDisabled = e.room.sendDisabled; }
      }
      renderRooms();
      if (state.currentRoom?.id === e.roomId) setRoomHeader(state.currentRoom);
      updateSendable();
    } else if (e.type === 'UNREAD_CHANGED') {
      // 안 읽은 메시지가 수정·삭제됨. 받은 값이 지금 값이라 그대로 넣음 (보고 있는 방·숨긴 방은 무시)
      const room = state.rooms.find((r) => r.id === e.roomId);
      if (!room || room.id === state.currentRoom?.id) return;
      room.unreadCount = e.unreadCount;
      room.mentionCount = e.mentionCount;
      renderRooms();
    } else if (e.type === 'ROOM_CREATED') {
      // 내가 한 일(만들기·참여, 다른 탭 포함)은 안내하지 않음
      if (addRoom(e.room)) {
        if (e.actorId !== myId()) showToast(isDirect(e.room) ? `${roomName(e.room)}님이 1:1 채팅을 시작했어요` : `'${e.room.name}' 방에 초대됐어요`);
        loadRooms(); // 알림에 담긴 방에는 마지막 메시지가 없음
      }
    } else if (e.type === 'ROOM_REMOVED') {
      // 내가 나갔거나(다른 탭 포함) 방장이 내보냄
      const room = state.rooms.find((r) => r.id === e.roomId);
      removeRoom(e.roomId);
      if (room && e.actorId !== myId()) showToast(`방장이 '${room.name}' 방에서 나를 내보냈어요`);
    } else if (e.type === 'MEMBERS_CHANGED') {
      const room = state.rooms.find((r) => r.id === e.roomId);
      if (!room) return;
      room.memberCount = e.memberCount;
      room.ownerId = e.ownerId;
      if (state.currentRoom?.id === room.id) { state.currentRoom = room; setRoomHeader(room); }
      renderRooms();
      if (roomModalRoom?.id === room.id) { roomModalRoom = room; loadRoomModal(); } // 목록을 새로 받았으면 다른 객체일 수 있음
      if (state.currentRoom?.id === room.id) { loadReads(room); loadPresence(room); }
    } else if (e.type === 'ROOM_VISIBILITY_CHANGED') {
      applyVisibility(e.roomId, e.visibility);
    } else if (e.type === 'ROOM_RENAMED') {
      applyRoomName(e.roomId, e.name);
    } else if (e.type === 'ROOM_DELETED') {
      const room = state.rooms.find((r) => r.id === e.roomId);
      const wasHere = state.currentRoom?.id === e.roomId;
      removeRoom(e.roomId);
      // 내가 지운 경우엔 이미 목록에서 빠져 있어 room이 없음 → 안내 안 함
      if (wasHere && room) showToast(isDirect(room) ? '상대가 1:1 채팅방을 삭제했어요' : '방장이 채팅방을 삭제했어요');
    }
  }

  /** 목록에서 방 제거. 보고 있던 방이면 화면도 닫기 */
  function removeRoom(roomId) {
    state.rooms = state.rooms.filter((r) => r.id !== roomId);
    if (state.currentRoom?.id === roomId) closeRoom();
    renderRooms();
  }

  function setRoomHeader(room) {
    if (!room) {
      els.roomTitle.textContent = '채팅방을 선택하세요';
      els.roomSubtitle.hidden = true;
      els.roomInfoBtn.hidden = true;
      return;
    }
    els.roomTitle.textContent = roomName(room);
    const sub = isDirect(room) ? (room.partner?.statusMessage || '1:1 채팅') : roomKindText(room);
    els.roomSubtitle.textContent = sub;
    els.roomSubtitle.hidden = false;
    els.roomInfoBtn.hidden = isDirect(room);
  }

  /** 보고 있는 1:1 방에서 보낼 수 없으면 입력창 대신 이유를 보여 줌 */
  function updateSendable() {
    const room = state.currentRoom;
    const reason = room && isDirect(room) ? room.sendDisabled : null;
    if (reason && state.editing) finishEdit();
    if (reason) stopMyTyping();
    const wasHidden = els.msgForm.hidden;
    els.msgForm.hidden = !room || !!reason;
    if (wasHidden && !els.msgForm.hidden) autoResize(); // 숨어 있는 동안에는 높이를 잴 수 없음
    $('send-blocked').hidden = !reason;
    $('send-blocked-text').textContent = reason === 'WITHDRAWN' ? '탈퇴한 회원입니다' : '차단한 사람이에요. 메시지를 보낼 수 없어요';
    $('unblock-btn').hidden = reason !== 'BLOCKED_BY_ME';
    $('block-btn').hidden = !room || !isDirect(room) || !room.partner || !!reason;
  }
  $('block-btn').addEventListener('click', () => blockMember(state.currentRoom.partner));
  $('unblock-btn').addEventListener('click', () => unblockMember(state.currentRoom.partner));

  function closeRoom() {
    if (roomModalRoom) closeRoomModal();
    finishEdit();
    switchDraft(null);
    state.unsubscribe?.();
    state.unsubscribe = null;
    resetMembers();
    closeSearch();
    state.viewSeq++;
    state.currentRoom = null;
    state.messages = [];
    state.hasMore = false;
    state.atLatest = true;
    state.bufferedNew = [];
    els.searchBtn.hidden = true;
    els.jumpLatest.hidden = true;
    setRoomHeader(null);
    updateSendable();
    els.messages.innerHTML = '<div class="empty">왼쪽에서 채팅방을 고르거나, 친구 탭에서 1:1 채팅을 시작해 보세요.</div>';
    els.app.classList.remove('in-room');
  }

  // ---------- 읽음 처리 ----------
  // 한 번에 하나씩만 서버에 보내고, 그사이 더 읽은 게 있으면 끝난 뒤 최신 id로 한 번 더 보냄
  let readInFlight = false;
  let pendingRead = null; // { roomId, messageId }

  function markRead(roomId, messageId) {
    if (!state.me || messageId == null) return; // 로그인 정보 없으면(skip-login) 저장 안 함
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
      if (current) {
        current.unreadCount = 0;
        current.mentionCount = 0;
        // 끊긴 동안 차단·탈퇴가 있었을 수 있음
        state.currentRoom.partner = current.partner;
        state.currentRoom.sendDisabled = current.sendDisabled;
        updateSendable();
      }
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
      const room = await api.createRoom(name, els.roomVisibility.value);
      els.roomInput.value = '';
      addRoom(room); // ROOM_CREATED 알림이 먼저 와도 중복 추가되지 않음
      await openRoom(state.rooms.find((r) => r.id === room.id));
      // 비공개 방은 초대해야 다른 사람이 들어올 수 있으므로 바로 초대 화면
      if (!isPublicRoom(room) && state.friends.length) openRoomModal();
    } catch (err) {
      console.error(err);
      showToast(err.message || '채팅방을 만들지 못했어요');
    }
  });

  // ---------- 공개 범위 고르기 (숨긴 select 값을 바꾸는 작은 메뉴) ----------
  const visBtn = $('vis-btn');
  const visMenu = $('vis-menu');
  const visOptions = [...visMenu.querySelectorAll('[role=option]')];
  let visFocus = 0;

  function setVisibility(value) {
    els.roomVisibility.value = value;
    const isPublic = value === 'PUBLIC';
    $('vis-label').textContent = isPublic ? '공개' : '비공개';
    visBtn.setAttribute('aria-label', `공개 범위: ${isPublic ? '공개' : '비공개'}`);
    visOptions.forEach((o) => o.setAttribute('aria-selected', String(o.dataset.value === value)));
  }
  function focusVisOption(i) {
    visFocus = (i + visOptions.length) % visOptions.length;
    visOptions.forEach((o, j) => o.classList.toggle('focused', j === visFocus));
  }
  function openVisMenu() {
    visMenu.hidden = false;
    visBtn.setAttribute('aria-expanded', 'true');
    focusVisOption(visOptions.findIndex((o) => o.dataset.value === els.roomVisibility.value));
  }
  function closeVisMenu() {
    visMenu.hidden = true;
    visBtn.setAttribute('aria-expanded', 'false');
  }
  visBtn.addEventListener('click', (e) => {
    e.stopPropagation();
    visMenu.hidden ? openVisMenu() : closeVisMenu();
  });
  visBtn.addEventListener('keydown', (e) => {
    if (visMenu.hidden) {
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); openVisMenu(); }
      return;
    }
    if (e.key === 'ArrowDown') { e.preventDefault(); focusVisOption(visFocus + 1); }
    else if (e.key === 'ArrowUp') { e.preventDefault(); focusVisOption(visFocus - 1); }
    else if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setVisibility(visOptions[visFocus].dataset.value); closeVisMenu(); }
    else if (e.key === 'Escape' || e.key === 'Tab') closeVisMenu();
  });
  visOptions.forEach((o) => o.addEventListener('click', (e) => {
    e.stopPropagation();
    setVisibility(o.dataset.value);
    closeVisMenu();
    visBtn.focus();
  }));
  document.addEventListener('click', () => { if (!visMenu.hidden) closeVisMenu(); });
  setVisibility(els.roomVisibility.value);

  // ---------- 공개 방 둘러보기 ----------
  els.browseToggle.addEventListener('click', () => {
    const open = els.browsePanel.hidden;
    els.browsePanel.hidden = !open;
    els.browseToggle.setAttribute('aria-expanded', String(open));
    els.browseToggle.classList.toggle('open', open);
    if (open) { loadBrowse(); els.browseInput.focus(); }
  });
  els.browseForm.addEventListener('submit', (e) => { e.preventDefault(); loadBrowse(); });

  async function loadBrowse() {
    els.browseList.replaceChildren(emptyRow('불러오는 중…'));
    try {
      const q = els.browseInput.value.trim();
      const rooms = await api.browseRooms(q);
      if (!rooms.length) {
        els.browseList.replaceChildren(emptyRow(q ? '이름이 맞는 공개 방이 없어요' : '새로 참여할 공개 방이 없어요'));
        return;
      }
      els.browseList.replaceChildren(...rooms.map((r) => {
        const li = document.createElement('li');
        li.className = 'person';
        const info = document.createElement('div');
        info.className = 'person-info';
        const name = document.createElement('strong');
        name.textContent = r.name;
        const sub = document.createElement('small');
        sub.textContent = `${r.memberCount}명 · 방장 ${r.ownerNickname}`;
        info.append(name, sub);
        const actions = document.createElement('div');
        actions.className = 'person-actions';
        actions.append(button('참여', 'btn-sm primary', () => joinPublicRoom(r)));
        li.append(avatar(r.name, null, 'square'), info, actions);
        return li;
      }));
    } catch (err) {
      els.browseList.replaceChildren(emptyRow(err.message || '공개 방을 불러오지 못했어요'));
    }
  }

  async function joinPublicRoom(r) {
    try {
      const room = await api.joinRoom(r.id);
      if (addRoom(room)) loadRooms(); // 응답에는 마지막 메시지가 없음
      showToast(`'${room.name}' 방에 참여했어요. 들어온 뒤의 대화만 보여요`);
      loadBrowse();
      openRoom(state.rooms.find((x) => x.id === room.id));
    } catch (err) {
      showToast(err.message || '참여하지 못했어요');
    }
  }

  // ---------- 단체방 정보 (참여자 · 초대 · 나가기 · 내보내기) ----------
  let roomModalRoom = null;

  function openRoomModal() {
    const room = state.currentRoom;
    if (!room || isDirect(room)) return;
    roomModalRoom = room;
    els.roomModal.classList.remove('hidden');
    loadRoomModal();
  }
  function closeRoomModal() {
    closeRename();
    roomModalRoom = null;
    els.roomModal.classList.add('hidden');
  }
  els.roomInfoBtn.addEventListener('click', openRoomModal);
  els.roomModalClose.addEventListener('click', closeRoomModal);
  els.roomModal.addEventListener('click', (e) => { if (e.target === els.roomModal) closeRoomModal(); });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && !els.roomModal.classList.contains('hidden')) closeRoomModal();
  });

  // 방 이름 바꾸기 (방장만): 제목 옆 연필 → 그 자리에서 입력
  const renameForm = $('room-rename-form');
  const renameInput = $('room-rename-input');
  const renameBtn = $('room-rename-btn');

  function openRename() {
    if (!roomModalRoom) return;
    renameInput.value = roomModalRoom.name;
    renameForm.hidden = false;
    renameBtn.parentElement.hidden = true;
    renameInput.focus();
    renameInput.select();
  }
  function closeRename() {
    renameForm.hidden = true;
    renameBtn.parentElement.hidden = false;
  }

  /** 바뀐 방 이름을 목록·보고 있는 방 제목·열려 있는 방 정보 창에 반영 (목록에 없는 숨긴 방이면 무시) */
  function applyRoomName(roomId, name) {
    const listed = state.rooms.find((r) => r.id === roomId);
    if (!listed) return;
    // 목록을 새로 받으면 보고 있는 방과 목록의 방이 다른 객체일 수 있어 모두 바꿈
    for (const room of [listed, state.currentRoom, roomModalRoom]) {
      if (room?.id === roomId) room.name = name;
    }
    renderRooms();
    if (state.currentRoom?.id === roomId) setRoomHeader(state.currentRoom);
    if (roomModalRoom?.id === roomId) els.roomModalTitle.textContent = name;
  }

  renameBtn.addEventListener('click', openRename);
  $('room-rename-cancel').addEventListener('click', () => { closeRename(); renameBtn.focus(); });
  renameForm.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { e.stopPropagation(); closeRename(); renameBtn.focus(); } // 창은 닫지 않고 입력만 취소
  });
  renameForm.addEventListener('submit', async (e) => {
    e.preventDefault();
    const room = roomModalRoom;
    const name = renameInput.value.trim();
    if (!room) return;
    if (!name) { showToast('방 이름을 입력해 주세요'); return; }
    if (name === room.name) { closeRename(); return; }
    const save = renameForm.querySelector('[type=submit]');
    save.disabled = true;
    try {
      const updated = await api.renameRoom(room.id, name);
      applyRoomName(room.id, updated.name); // 응답의 unreadCount는 항상 0이라 이름만 씀
      if (roomModalRoom === room) closeRename();
      showToast('방 이름을 바꿨어요');
    } catch (err) {
      showToast(err.message || '방 이름을 바꾸지 못했어요');
    } finally {
      save.disabled = false;
    }
  });

  // 공개 여부 바꾸기 (방장만)
  /** 바뀐 공개 여부를 목록·방 제목·열려 있는 방 정보 창에 반영 (목록에 없는 숨긴 방이면 무시) */
  function applyVisibility(roomId, visibility) {
    const listed = state.rooms.find((r) => r.id === roomId);
    if (!listed) return;
    for (const room of [listed, state.currentRoom, roomModalRoom]) {
      if (room?.id === roomId) room.visibility = visibility;
    }
    renderRooms();
    if (state.currentRoom?.id === roomId) setRoomHeader(state.currentRoom);
    if (roomModalRoom?.id === roomId) loadRoomModal();
  }

  const visibilityBtn = $('room-visibility-btn');
  visibilityBtn.addEventListener('click', async () => {
    const room = roomModalRoom;
    if (!room) return;
    const toPublic = !isPublicRoom(room);
    if (!confirm(toPublic
      ? `'${room.name}' 방을 공개로 바꿀까요?\n누구나 둘러보기에서 찾아 참여할 수 있어요. 지금까지의 대화는 새로 들어온 사람에게 보이지 않아요.`
      : `'${room.name}' 방을 비공개로 바꿀까요?\n둘러보기에서 빠지고 초대받은 사람만 들어올 수 있어요. 지금 참여자는 그대로예요.`)) return;
    visibilityBtn.disabled = true;
    try {
      const updated = await api.changeVisibility(room.id, toPublic ? 'PUBLIC' : 'PRIVATE');
      applyVisibility(room.id, updated.visibility);
      showToast(toPublic ? '공개 방으로 바꿨어요' : '비공개 방으로 바꿨어요');
    } catch (err) {
      showToast(err.message || '공개 여부를 바꾸지 못했어요');
    } finally {
      visibilityBtn.disabled = false;
    }
  });

  async function loadRoomModal() {
    const room = roomModalRoom;
    if (!room) return;
    els.roomModalTitle.textContent = room.name;
    els.roomModalSub.textContent = isPublicRoom(room)
      ? '공개 방이에요. 둘러보기에서 누구나 참여할 수 있어요'
      : '비공개 방이에요. 초대받은 사람만 볼 수 있어요';
    $('room-delete-box').hidden = !canDeleteRoom(room);
    renameBtn.hidden = room.ownerId !== myId();
    visibilityBtn.hidden = room.ownerId !== myId();
    visibilityBtn.textContent = isPublicRoom(room) ? '비공개로 바꾸기' : '공개로 바꾸기';
    if (renameBtn.hidden) closeRename(); // 입력하는 사이 방장이 바뀐 경우
    loadRoomBans(room);
    try {
      const members = await api.getRoomMembers(room.id);
      if (roomModalRoom !== room) return;
      const iAmOwner = room.ownerId === myId();
      els.roomModalCount.textContent = members.length;
      els.roomMemberList.replaceChildren(...members.map((m) => {
        const actions = [];
        if (m.owner) actions.push(Object.assign(document.createElement('span'), { className: 'tag', textContent: '방장' }));
        if (m.id === myId()) actions.push(Object.assign(document.createElement('span'), { className: 'tag', textContent: '나' }));
        else if (iAmOwner) actions.push(button('방장 넘기기', 'btn-sm ghost', () => handOverRoom(room, m)), button('내보내기', 'btn-sm ghost', () => kickFromRoom(room, m)));
        return personRow({ ...m, statusMessage: null }, actions);
      }));
      // 초대할 수 있는 친구 = 아직 참여하지 않은 내 친구
      const joined = new Set(members.map((m) => m.id));
      const candidates = state.friends.filter((f) => !joined.has(f.id));
      els.roomInviteList.replaceChildren(...(candidates.length
        ? candidates.map((f) => personRow(f, [button('초대', 'btn-sm primary', () => inviteToRoom(room, f))]))
        : [emptyRow(state.friends.length ? '초대할 수 있는 친구가 모두 참여했어요' : '친구를 추가하면 초대할 수 있어요')]));
    } catch (err) {
      showToast(err.message || '참여자를 불러오지 못했어요');
    }
  }

  /** 내보낸 사람 목록: 방장에게만 (공개였다가 비공개로 바꾼 방에도 기록이 남음). 실시간 알림이 없어 창을 그릴 때마다 새로 받음 */
  async function loadRoomBans(room) {
    const box = $('room-ban-box');
    if (room.ownerId !== myId()) { box.hidden = true; return; }
    try {
      const bans = await api.getRoomBans(room.id);
      if (roomModalRoom !== room || room.ownerId !== myId()) return;
      $('room-ban-count').textContent = bans.length;
      $('room-ban-list').replaceChildren(...bans.map((m) => personRow({ ...m, statusMessage: null }, [
        button('풀기', 'btn-sm primary', () => unbanFromRoom(room, m)),
      ])));
      box.hidden = !bans.length;
    } catch (err) {
      box.hidden = true;
      console.error(err);
    }
  }

  async function unbanFromRoom(room, member) {
    try {
      await api.unbanMember(room.id, member.id);
      showToast(isPublicRoom(room) ? `${member.nickname}님이 다시 참여할 수 있어요` : `${member.nickname}님을 내보낸 사람에서 뺐어요`);
      loadRoomBans(room);
    } catch (err) {
      showToast(err.message || '풀지 못했어요');
    }
  }

  async function inviteToRoom(room, friend) {
    try {
      const updated = await api.inviteToRoom(room.id, [friend.id]);
      room.memberCount = updated.memberCount;
      setRoomHeader(room);
      renderRooms();
      showToast(`${friend.nickname}님을 초대했어요`);
      loadRoomModal();
    } catch (err) {
      showToast(err.message || '초대하지 못했어요');
    }
  }

  async function handOverRoom(room, member) {
    if (!confirm(`${member.nickname}님에게 방장을 넘길까요?\n나는 일반 참여자가 되고, 다시 받으려면 새 방장이 넘겨줘야 해요.`)) return;
    try {
      const updated = await api.changeOwner(room.id, member.id);
      for (const r of [room, state.rooms.find((x) => x.id === room.id), state.currentRoom]) {
        if (r?.id === room.id) r.ownerId = updated.ownerId;
      }
      showToast(`${member.nickname}님이 방장이 됐어요`);
      loadRoomModal();
    } catch (err) {
      showToast(err.message || '방장을 넘기지 못했어요');
    }
  }

  async function kickFromRoom(room, member) {
    const note = isPublicRoom(room)
      ? '내보내면 다시 참여할 수 없어요. 나중에 방 정보에서 풀어 줄 수 있어요.'
      : '다시 들어오려면 초대가 필요해요.';
    if (!confirm(`${member.nickname}님을 이 방에서 내보낼까요?\n${note}`)) return;
    try {
      await api.kickMember(room.id, member.id);
      showToast(`${member.nickname}님을 내보냈어요`);
      loadRoomModal();
    } catch (err) {
      showToast(err.message || '내보내지 못했어요');
    }
  }

  els.roomLeave.addEventListener('click', async () => {
    const room = roomModalRoom;
    if (!room) return;
    const owner = room.ownerId === myId();
    const msg = (room.memberCount ?? 1) <= 1
      ? `'${room.name}' 방을 나갈까요?\n마지막 참여자라서 방과 메시지가 모두 삭제돼요.`
      : `'${room.name}' 방을 나갈까요?${owner ? '\n방장은 가장 먼저 들어온 참여자에게 넘어가요.' : ''}`;
    if (!confirm(msg)) return;
    try {
      await api.leaveRoom(room.id);
      closeRoomModal();
      removeRoom(room.id);
      showToast('방에서 나왔어요');
    } catch (err) {
      showToast(err.message || '방을 나가지 못했어요');
    }
  });

  $('room-delete').addEventListener('click', () => { if (roomModalRoom) deleteRoom(roomModalRoom); });

  // ---------- 메시지 ----------
  /** 내 메시지인지: 로그인했으면 회원 id로, 아니면(skip-login) 닉네임으로 비교 */
  const isMine = (m) => (state.me ? m.senderId === state.me.id : m.sender === state.nickname);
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
    const first = senderKey(m) !== state.lastSender; // 같은 사람의 연속 메시지 중 첫 번째
    const wrap = document.createElement('div');
    wrap.className = 'msg' + (mine ? ' mine' : '') + (first ? ' first' : '')
      + (state.editing?.id === m.id ? ' editing' : ''); // 수정 중에 목록을 다시 그려도 표시 유지

    if (!mine) {
      // 첫 메시지에만 사진/이름, 이어지는 메시지는 같은 폭의 빈 자리로 정렬
      const side = first ? avatar(m.sender, m.senderProfileImageUrl, 'sm') : document.createElement('span');
      side.classList.add('msg-avatar');
      wrap.append(side);
    }
    const body = document.createElement('div');
    body.className = 'msg-body';
    if (!mine && first) {
      const s = document.createElement('div');
      s.className = 'sender';
      s.textContent = m.sender;
      body.append(s);
    }
    body.append(buildRow(m));
    wrap.append(body);
    wrap.dataset.id = m.id;
    els.messages.append(wrap);
    state.lastSender = senderKey(m);
  }

  const fmtSize = (n) => n < 1024 ? `${n} B` : n < 1024 * 1024 ? `${(n / 1024).toFixed(n < 10240 ? 1 : 0)} KB` : `${(n / 1024 / 1024).toFixed(1)} MB`;

  // 글에서 @아이디 찾기. 서버 MentionParser와 같은 규칙 (4~20자, 앞에 글자가 붙으면 이메일 등이라 제외, 문장 끝 마침표 제외)
  const MENTION_RE = /@([A-Za-z0-9_.]{4,25})/g;
  const ID_CHAR = /[A-Za-z0-9_.@]/;
  const mentionsMe = (m) => (m.mentions || []).some((x) => x.id === myId());

  /** 글 조각: 실제로 멘션된 @아이디만 "@닉네임" 칩으로, 나머지는 글자 그대로 (모두 textContent로만 넣음) */
  function contentWithMentions(m) {
    const frag = document.createDocumentFragment();
    const text = m.content;
    const byUsername = new Map((m.mentions || []).map((x) => [x.username.toLowerCase(), x]));
    let from = 0;
    for (const hit of byUsername.size ? text.matchAll(MENTION_RE) : []) {
      if (hit.index > 0 && ID_CHAR.test(text[hit.index - 1])) continue;
      const username = hit[1].replace(/\.+$/, '');
      const member = byUsername.get(username.toLowerCase());
      if (!member) continue;
      const chip = document.createElement('span');
      chip.className = 'mention' + (member.id === myId() ? ' me' : '');
      chip.textContent = `@${member.nickname}`;
      chip.title = `@${member.username}`;
      frag.append(text.slice(from, hit.index), chip);
      from = hit.index + 1 + username.length;
    }
    frag.append(text.slice(from));
    return frag;
  }

  /** 말풍선: 글 / 사진(누르면 원본) / 파일 카드(누르면 다운로드). 사용자 값은 모두 textContent·속성으로만 넣음 */
  function buildBubble(m) {
    const bubble = document.createElement('div');
    if (m.deleted) {
      bubble.className = 'bubble deleted';
      bubble.textContent = '삭제된 메시지입니다';
      return bubble;
    }
    const a = m.attachment;
    bubble.className = 'bubble' + (a ? ` has-attachment ${a.type === 'IMAGE' ? 'is-image' : 'is-file'}` : '')
      + (mentionsMe(m) ? ' mentions-me' : '');
    if (a?.type === 'IMAGE') {
      const link = document.createElement('a');
      link.href = a.url;
      link.target = '_blank';
      link.rel = 'noopener';
      link.className = 'attach-image';
      link.title = `${a.name} (${fmtSize(a.size)}) · 눌러서 원본 보기`;
      const img = document.createElement('img');
      img.src = a.url;
      img.alt = a.name;
      img.loading = 'lazy';
      // 사진이 늦게 뜨면 아래로 밀린 만큼 다시 맨 아래로 (맨 아래를 보고 있던 경우)
      img.addEventListener('load', () => { if (img.closest('.msg') === els.messages.lastElementChild) scrollToBottom(); }, { once: true });
      link.append(img);
      bubble.append(link);
    } else if (a) {
      const link = document.createElement('a');
      link.href = `${a.url}?download=true`;
      link.className = 'attach-file';
      link.setAttribute('download', a.name);
      link.title = '눌러서 내려받기';
      const icon = document.createElement('span');
      icon.className = 'attach-file-icon';
      icon.setAttribute('aria-hidden', 'true');
      icon.textContent = (a.name.split('.').pop() || 'file').slice(0, 4).toUpperCase();
      const info = document.createElement('span');
      info.className = 'attach-file-info';
      const name = document.createElement('strong');
      name.textContent = a.name;
      const size = document.createElement('small');
      size.textContent = `${fmtSize(a.size)} · 내려받기`;
      info.append(name, size);
      link.append(icon, info);
      bubble.append(link);
    }
    if (m.content) {
      const text = document.createElement(a ? 'div' : 'span');
      if (a) text.className = 'attach-caption';
      text.append(contentWithMentions(m)); // HTML로 넣지 않음 (XSS 방지)
      bubble.append(text);
    }
    return bubble;
  }

  /** 말풍선 + 시간(수정됨) + 내 메시지 수정/삭제 버튼 한 줄 */
  function buildRow(m) {
    const row = document.createElement('div');
    row.className = 'row';
    const bubble = buildBubble(m);
    const time = document.createElement('span');
    time.className = 'time';
    time.textContent = fmtTime(m.sentAt) + (m.editedAt && !m.deleted ? ' · 수정됨' : '');
    if (m.editedAt && !m.deleted) time.title = `수정: ${fmtDate(m.editedAt)} ${fmtTime(m.editedAt)}`;
    row.append(bubble, time);

    if (state.me && !m.deleted) {
      const actions = document.createElement('span');
      actions.className = 'msg-actions';
      if (isMine(m) && !m.attachment) { // 파일 메시지는 수정 불가
        const edit = button('수정', 'msg-action', () => startEdit(m));
        edit.setAttribute('aria-label', '메시지 수정');
        actions.append(edit);
      }
      const del = button('삭제', 'msg-action danger', (e) => openDeleteMenu(m, e.currentTarget));
      del.setAttribute('aria-label', '메시지 삭제');
      del.setAttribute('aria-haspopup', 'menu');
      actions.append(del);
      row.append(actions);
    }
    return row;
  }

  const messageEl = (id) => els.messages.querySelector(`.msg[data-id="${id}"]`);

  /** 수정/삭제 결과 반영 (내가 한 것 + 다른 사람의 실시간 알림 모두) */
  function applyMessageChange(m) {
    const i = state.messages.findIndex((x) => x.id === m.id);
    if (i < 0) { restoreMessage(m); return; }
    state.messages[i] = m;
    const el = messageEl(m.id);
    el?.querySelector('.row')?.replaceWith(buildRow(m));
    scheduleReadMarkers();
  }

  /**
   * 화면에 없던 메시지가 수정됨 = "나에게서 삭제"했던 메시지가 다시 보이게 된 것 → id 순서에 맞는 자리에 끼워 넣기.
   * 아직 안 불러온 범위(더 이전, 또는 대화 중간을 볼 때 더 이후)면 무시: 스크롤해서 불러올 때 서버가 줌
   */
  function restoreMessage(m) {
    if (m.deleted || m.roomId !== state.currentRoom?.id) return;
    const list = state.messages;
    if (state.hasMore && (!list.length || m.id < list[0].id)) return;
    if (!state.atLatest && (!list.length || m.id > list[list.length - 1].id)) return;

    const at = list.findIndex((x) => x.id > m.id);
    list.splice(at < 0 ? list.length : at, 0, m);
    renderKeepingView();
    updateJumpButton();
    markCurrentRoomRead();
  }

  /**
   * 메시지가 끼어들거나 빠진 뒤 다시 그리기: 맨 아래를 보고 있었으면 맨 아래로,
   * 아니면 화면 맨 위에 보이던 (아직 남아 있는) 메시지를 같은 자리에 둠
   */
  function renderKeepingView() {
    const stickToBottom = state.atLatest && distanceFromBottom() < 120;
    const remaining = new Set(state.messages.map((x) => String(x.id)));
    const top = els.messages.getBoundingClientRect().top;
    const anchor = [...els.messages.querySelectorAll('.msg')]
      .find((el) => remaining.has(el.dataset.id) && el.getBoundingClientRect().bottom > top);
    const anchorTop = anchor?.getBoundingClientRect().top;

    renderMessages();
    if (stickToBottom) scrollToBottom();
    else if (anchor) els.messages.scrollTop += messageEl(anchor.dataset.id).getBoundingClientRect().top - anchorTop;
  }

  // ---------- 메시지 수정 (인스타 DM처럼 아래 입력창에서) ----------
  /** 수정 시작: 입력창에 원래 내용을 넣고, 쓰던 글은 보관 → 끝나면 되돌려 줌 */
  function startEdit(m) {
    if (els.msgForm.hidden) { showToast('이 방에서는 메시지를 수정할 수 없어요'); return; }
    if (state.editing) finishEdit();
    state.editing = { id: m.id, roomId: m.roomId, original: m.content, draft: els.msgInput.value };
    stopMyTyping();
    els.msgInput.value = m.content;
    autoResize();
    els.editPreview.textContent = m.content.replace(/\s+/g, ' ');
    els.editBanner.hidden = false;
    els.msgForm.classList.add('editing');
    els.sendBtn.textContent = '수정';
    els.attachBtn.disabled = true; // 수정 중에는 파일 보내기 불가
    els.msgInput.placeholder = '수정할 내용 (Enter 저장, Esc 취소)';
    messageEl(m.id)?.classList.add('editing');
    els.msgInput.focus();
    els.msgInput.setSelectionRange(els.msgInput.value.length, els.msgInput.value.length);
  }

  /** 수정 끝 (저장·취소 공통): 입력창을 수정 전 쓰던 글로 되돌림 */
  function finishEdit() {
    const e = state.editing;
    if (!e) return;
    state.editing = null;
    messageEl(e.id)?.classList.remove('editing');
    els.editBanner.hidden = true;
    els.msgForm.classList.remove('editing');
    els.sendBtn.textContent = '보내기';
    if (!uploading) els.attachBtn.disabled = false;
    setInputHint();
    els.msgInput.value = e.draft;
    autoResize();
  }

  async function saveEdit() {
    const e = state.editing;
    const content = els.msgInput.value.trim();
    if (!content) { showToast('빈 메시지로는 수정할 수 없어요'); return; }
    if (content === e.original) { finishEdit(); return; }
    els.sendBtn.disabled = true;
    try {
      const updated = await api.editMessage(e.roomId, e.id, content);
      finishEdit();
      applyMessageChange(updated);
    } catch (err) {
      showToast(err.message || '메시지를 수정하지 못했어요');
    } finally {
      els.sendBtn.disabled = false;
    }
  }

  /** ↑ 키(입력창이 비어 있을 때): 내가 마지막으로 보낸 글 메시지 수정 */
  function editLastMine() {
    const last = [...state.messages].reverse().find((m) => isMine(m) && !m.deleted && !m.attachment);
    if (last && state.me) startEdit(last);
  }

  els.editCancel.addEventListener('click', () => { finishEdit(); els.msgInput.focus(); });

  // ---------- 메시지 삭제 ----------
  /** 모두에게서 삭제할 수 있는지: 내 메시지, 또는 관리자는 공개 방의 메시지 */
  const canDeleteForAll = (m) => isMine(m) || (isAdmin() && state.currentRoom && !isDirect(state.currentRoom));

  let deleteMenu = null;
  function closeDeleteMenu() {
    deleteMenu?.remove();
    deleteMenu = null;
  }

  /** 삭제 버튼 옆에 작은 메뉴: [모두에게서 삭제] [나에게서 삭제] [취소] */
  function openDeleteMenu(m, anchor) {
    closeDeleteMenu();
    const menu = document.createElement('div');
    menu.className = 'msg-menu';
    menu.setAttribute('role', 'menu');
    const item = (text, cls, onClick) => {
      const b = button(text, `msg-menu-item ${cls}`, () => { closeDeleteMenu(); onClick(); });
      b.setAttribute('role', 'menuitem');
      return b;
    };
    if (canDeleteForAll(m)) {
      menu.append(item(isMine(m) ? '모두에게서 삭제' : '모두에게서 삭제 (관리자)', 'danger', () => deleteForAll(m)));
    }
    menu.append(item('나에게서 삭제', '', () => hideForMe(m)), item('취소', 'muted', () => {}));
    document.body.append(menu);
    deleteMenu = menu;

    // 버튼 아래(공간이 없으면 위)에, 화면 밖으로 나가지 않게
    const r = anchor.getBoundingClientRect();
    const w = menu.offsetWidth, h = menu.offsetHeight;
    const left = Math.min(Math.max(8, r.right - w), window.innerWidth - w - 8);
    const top = r.bottom + 6 + h > window.innerHeight ? r.top - h - 6 : r.bottom + 6;
    menu.style.left = `${left}px`;
    menu.style.top = `${Math.max(8, top)}px`;
    menu.querySelector('button')?.focus();
  }
  document.addEventListener('click', (e) => { if (deleteMenu && !deleteMenu.contains(e.target)) closeDeleteMenu(); });
  document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && deleteMenu) closeDeleteMenu(); });
  els.messages.addEventListener('scroll', closeDeleteMenu);
  window.addEventListener('resize', closeDeleteMenu);

  async function deleteForAll(m) {
    if (!confirm('모든 사람의 화면에서 이 메시지를 지울까요?\n되돌릴 수 없어요.')) return;
    try {
      await api.deleteMessage(m.roomId, m.id);
      removeMessage(m.id); // 다른 사람에게는 실시간 알림으로 사라짐
    } catch (err) {
      showToast(err.message || '메시지를 삭제하지 못했어요');
    }
  }

  async function hideForMe(m) {
    try {
      await api.hideMessage(m.roomId, m.id);
      removeMessage(m.id);
      showToast('내 화면에서 지웠어요 (다른 사람에게는 보여요)');
    } catch (err) {
      showToast(err.message || '메시지를 지우지 못했어요');
    }
  }

  /** 메시지를 화면에서 완전히 빼기 (자리 표시 없음). 날짜/이름 묶음이 바뀔 수 있어 다시 그리되 보던 위치는 유지 */
  function removeMessage(id) {
    const i = state.messages.findIndex((x) => x.id === id);
    if (i < 0) return;
    if (state.editing?.id === id) finishEdit();
    state.messages.splice(i, 1);
    renderKeepingView();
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
      // 나중에 들어온 사람에게는 참여 전 대화가 오지 않아 빈 방처럼 보임
      const room = state.currentRoom;
      const joined = room && !isDirect(room) && room.ownerId !== myId();
      els.messages.innerHTML = `<div class="empty">${joined ? '아직 보여 줄 메시지가 없어요. 방에 들어온 뒤의 대화만 보여요' : '아직 주고받은 메시지가 없어요'}</div>`;
      return;
    }
    const status = document.createElement('div');
    status.className = 'history-status';
    status.textContent = historyStatusText();
    els.messages.append(status);
    state.messages.forEach(appendMessage);
    scheduleReadMarkers();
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

  const distanceFromBottom = () => els.messages.scrollHeight - els.messages.scrollTop - els.messages.clientHeight;

  els.messages.addEventListener('scroll', () => {
    if (els.messages.scrollTop < 80) loadOlder();
    if (!state.atLatest && distanceFromBottom() < 80) loadNewer();
    updateJumpButton();
  });

  // ---------- 최신 / 대화 중간 ----------
  // 보통은 "맨 아래가 최신". 검색 결과로 이동하면 대화 중간을 보게 되고(atLatest=false),
  // 아래로 내리면 after로 이어 붙이다가 최신까지 오면 다시 atLatest=true.

  /** 최신 메시지 한 페이지를 받아 맨 아래부터 보여 주기 (방 열기, "최신 메시지로") */
  async function loadLatest(room) {
    const seq = ++state.viewSeq;
    try {
      const list = await api.getMessages(room.id, { size: PAGE_SIZE });
      if (state.currentRoom !== room || seq !== state.viewSeq) return;
      // 대화 중간에서 돌아오는 경우: 목록을 받는 사이에 온 메시지도 이어 붙임
      const tail = list[list.length - 1]?.id ?? 0;
      state.messages = [...list, ...state.bufferedNew.filter((m) => m.id > tail)];
      state.hasMore = list.length === PAGE_SIZE;
      state.atLatest = true;
      state.bufferedNew = [];
      renderMessages();
      scrollToBottom();
      updateJumpButton();
      fillViewportIfNeeded();
      markCurrentRoomRead(); // 최신 메시지까지 읽음 저장
    } catch (err) {
      console.error(err);
      if (state.currentRoom === room) els.messages.innerHTML = '<div class="empty">메시지를 불러오지 못했어요</div>';
    }
  }

  /** 실시간으로 온 새 메시지 (내가 보낸 파일 응답 포함). 대화 중간을 보고 있으면 화면에 붙이지 않고 모아 둠 */
  function addLiveMessage(m) {
    if (state.messages.some((x) => x.id === m.id) || state.bufferedNew.some((x) => x.id === m.id)) return; // 이미 있음
    if (!state.atLatest) {
      if (isMine(m)) { loadLatest(state.currentRoom); return; } // 내가 보냈으면 최신으로 돌아가서 보여 줌
      state.bufferedNew.push(m);
      updateJumpButton();
      return;
    }
    const nearBottom = distanceFromBottom() < 120;
    state.messages.push(m);
    if (state.messages.length === 1) renderMessages(); // 첫 메시지: 빈 안내 문구 대신 목록 그리기
    else appendMessage(m);
    scheduleReadMarkers();
    if (nearBottom || isMine(m)) scrollToBottom();
    else state.unseenIds.add(m.id);
    updateJumpButton();
    markCurrentRoomRead(); // 보고 있는 방에 온 메시지는 바로 읽음
  }

  /** 대화 중간에서 아래로 내렸을 때: 화면의 가장 새 메시지 이후를 이어 붙이기 */
  async function loadNewer() {
    const room = state.currentRoom;
    if (!room || state.atLatest || state.loadingNewer || state.messages.length === 0) return;
    state.loadingNewer = true;
    const seq = state.viewSeq;
    try {
      const last = state.messages[state.messages.length - 1];
      const newer = await api.getMessages(room.id, { after: last.id, size: PAGE_SIZE });
      if (state.currentRoom !== room || seq !== state.viewSeq) return;
      const fresh = newer.filter((m) => !state.messages.some((x) => x.id === m.id));
      if (newer.length < PAGE_SIZE) {
        // 최신까지 다 옴: 그사이 실시간으로 모아 둔 메시지 중 아직 없는 것도 붙이고 "맨 아래가 최신"으로
        const tail = fresh.length ? fresh[fresh.length - 1].id : last.id;
        fresh.push(...state.bufferedNew.filter((m) => m.id > tail));
        state.bufferedNew = [];
        state.atLatest = true;
      }
      state.messages.push(...fresh);
      fresh.forEach(appendMessage);
      scheduleReadMarkers();
      markCurrentRoomRead(); // 서버는 읽은 위치를 앞으로만 옮김
    } catch (err) {
      console.error(err);
      showToast('새 메시지를 불러오지 못했어요');
    } finally {
      if (state.currentRoom === room) state.loadingNewer = false;
      updateJumpButton();
    }
    // 이어 붙였는데도 스크롤이 안 생길 만큼 짧으면 한 번 더
    if (!state.atLatest && distanceFromBottom() < 80) loadNewer();
  }

  /** 검색 결과 등에서 메시지로 이동: 화면에 있으면 그 자리로, 없으면 그 메시지 앞뒤를 불러옴 */
  async function jumpToMessage(id) {
    const room = state.currentRoom;
    if (!room) return;
    if (!messageEl(id)) {
      const seq = ++state.viewSeq;
      let list;
      try {
        list = await api.getMessages(room.id, { around: id, size: PAGE_SIZE });
      } catch (err) {
        if (seq === state.viewSeq) showToast(err.status === 404 ? '메시지를 찾을 수 없어요 (삭제됐을 수 있어요)' : '메시지를 불러오지 못했어요');
        return;
      }
      if (state.currentRoom !== room || seq !== state.viewSeq) return;
      if (state.editing) finishEdit();
      // 아직 못 본 새 메시지가 화면에서 빠지면 모아 둔 쪽으로 옮겨 개수를 유지
      state.bufferedNew.push(...state.messages.filter((m) => state.unseenIds.has(m.id) && !list.some((x) => x.id === m.id)));
      state.unseenIds.clear();
      state.messages = list;
      state.hasMore = list.length > 0; // 앞이 더 있는지는 위로 올려 봐야 앎 (없으면 빈 응답으로 끝)
      state.loadingOlder = false;
      state.loadingNewer = false;
      state.atLatest = false;
      renderMessages();
    }
    const el = messageEl(id);
    if (!el) return;
    el.scrollIntoView({ block: 'center' });
    el.classList.remove('flash');
    void el.offsetWidth; // 같은 메시지를 다시 눌러도 강조가 다시 보이게
    el.classList.add('flash');
    setTimeout(() => el.classList.remove('flash'), 2300);
    updateJumpButton();
    // 그 메시지가 거의 끝에 있어 아래로 내릴 공간이 없으면 바로 이어 붙여 봄
    if (!state.atLatest && distanceFromBottom() < 80) loadNewer();
  }

  /** "최신 메시지로" 버튼: 대화 중간이거나, 한 화면 넘게 위에 있거나, 위를 보는 동안 새 메시지가 왔을 때 */
  function updateJumpButton() {
    if (state.atLatest && distanceFromBottom() < 120) state.unseenIds.clear(); // 맨 아래까지 내려와서 봄
    const n = state.bufferedNew.length + state.messages.filter((m) => state.unseenIds.has(m.id)).length; // 그새 삭제된 건 빠짐
    const show = !!state.currentRoom && (n > 0 || !state.atLatest || distanceFromBottom() > els.messages.clientHeight * 1.5);
    els.jumpLatest.hidden = !show;
    els.jumpLatest.classList.toggle('has-new', n > 0);
    els.jumpLatestText.textContent = n > 0 ? `새 메시지 ${n > 99 ? '99+' : n}개` : '최신 메시지로';
  }

  els.jumpLatest.addEventListener('click', () => {
    if (state.atLatest) { scrollToBottom(); updateJumpButton(); return; } // 멀리서 부드럽게 내리면 오래 걸려서 바로
    loadLatest(state.currentRoom);
  });

  // ---------- 방 안 메시지 검색 ----------

  function openSearch() {
    if (!state.currentRoom) return;
    els.searchPanel.hidden = false;
    els.searchBtn.setAttribute('aria-expanded', 'true');
    els.searchInput.focus();
    els.searchInput.select();
  }
  function closeSearch() {
    els.searchPanel.hidden = true;
    els.searchBtn.setAttribute('aria-expanded', 'false');
    clearTimeout(search.timer);
    search.seq++; // 늦게 온 결과 무시
    Object.assign(search, { query: '', results: [], hasMore: false, loading: false, activeId: null });
    els.searchInput.value = '';
    els.searchResults.innerHTML = '';
    els.searchStatus.hidden = true;
    els.searchMore.hidden = true;
  }

  els.searchBtn.addEventListener('click', () => (els.searchPanel.hidden ? openSearch() : closeSearch()));
  els.searchClose.addEventListener('click', () => { closeSearch(); els.searchBtn.focus(); });
  els.searchPanel.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { e.stopPropagation(); closeSearch(); els.searchBtn.focus(); }
  });
  // Ctrl+F (Mac은 Cmd+F): 방 안에서는 브라우저 찾기 대신 메시지 검색
  document.addEventListener('keydown', (e) => {
    const modalOpen = [...document.querySelectorAll('.modal')].some((m) => !m.classList.contains('hidden'));
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'f' && state.currentRoom && !modalOpen) {
      e.preventDefault();
      openSearch();
    }
  });

  els.searchInput.addEventListener('input', () => {
    clearTimeout(search.timer);
    search.timer = setTimeout(() => runSearch(true), 300); // 타자 칠 때마다가 아니라 잠깐 멈추면
  });
  els.searchForm.addEventListener('submit', (e) => {
    e.preventDefault();
    clearTimeout(search.timer);
    runSearch(true);
  });
  els.searchMore.addEventListener('click', () => runSearch(false));
  els.searchResults.addEventListener('scroll', () => {
    const r = els.searchResults;
    if (search.hasMore && !search.loading && r.scrollHeight - r.scrollTop - r.clientHeight < 60) runSearch(false);
  });

  function setSearchStatus(text) {
    els.searchStatus.hidden = !text;
    els.searchStatus.textContent = text || '';
  }

  /** reset=true: 새 검색어로 처음부터 / false: 지금 결과의 가장 오래된 것 이전을 이어서 */
  async function runSearch(reset) {
    const room = state.currentRoom;
    if (!room) return;
    const query = reset ? els.searchInput.value.trim() : search.query;
    if (reset) {
      search.seq++;
      Object.assign(search, { query, results: [], hasMore: false, loading: false, activeId: null });
      els.searchResults.innerHTML = '';
      els.searchMore.hidden = true;
      if (!query) { setSearchStatus(''); return; }
    } else if (!search.hasMore || search.loading) {
      return;
    }
    const seq = search.seq;
    search.loading = true;
    els.searchMore.disabled = true;
    if (reset) setSearchStatus('찾는 중…');
    try {
      const before = search.results.length ? search.results[search.results.length - 1].id : undefined;
      const list = await api.searchMessages(room.id, { query, before, size: SEARCH_SIZE });
      if (seq !== search.seq || state.currentRoom !== room) return;
      search.results.push(...list);
      search.hasMore = list.length === SEARCH_SIZE;
      list.forEach((m) => els.searchResults.append(searchHitItem(m, query)));
      const n = search.results.length;
      setSearchStatus(n === 0 ? '검색 결과가 없어요' : `${n}${search.hasMore ? '개 넘게' : '개'} 찾았어요 · 최신순`);
      els.searchMore.hidden = !search.hasMore;
    } catch (err) {
      if (seq === search.seq) setSearchStatus(err.message || '검색하지 못했어요');
    } finally {
      if (seq === search.seq) {
        search.loading = false;
        els.searchMore.disabled = false;
      }
    }
  }

  /** 검색어 부분을 <mark>로 감싼 글 조각 (사용자 글은 textContent로만 넣음). 길면 처음 찾은 곳 앞뒤만 */
  function highlighted(text, query, around = 40) {
    const frag = document.createDocumentFragment();
    const lower = text.toLowerCase();
    const q = query.toLowerCase();
    let start = 0;
    const first = lower.indexOf(q);
    if (first > around) {
      start = first - Math.floor(around / 2);
      frag.append('…');
    }
    let i = start;
    while (i < text.length) {
      const hit = lower.indexOf(q, i);
      if (hit < 0) { frag.append(text.slice(i)); break; }
      frag.append(text.slice(i, hit));
      const mark = document.createElement('mark');
      mark.textContent = text.slice(hit, hit + q.length);
      frag.append(mark);
      i = hit + q.length;
    }
    return frag;
  }

  const fmtShortDate = (iso) => {
    const d = new Date(iso);
    const sameYear = d.getFullYear() === new Date().getFullYear();
    return d.toLocaleDateString('ko-KR', sameYear ? { month: 'short', day: 'numeric' } : { year: 'numeric', month: 'short', day: 'numeric' });
  };

  function searchHitItem(m, query) {
    const li = document.createElement('li');
    const btn = document.createElement('button');
    btn.type = 'button';
    btn.className = 'search-hit';
    btn.dataset.id = m.id;

    const body = document.createElement('span');
    body.className = 'search-hit-body';
    const head = document.createElement('span');
    head.className = 'search-hit-head';
    const who = document.createElement('strong');
    who.textContent = isMine(m) ? `${m.sender} (나)` : m.sender;
    const when = document.createElement('time');
    when.dateTime = m.sentAt;
    when.textContent = `${fmtShortDate(m.sentAt)} ${fmtTime(m.sentAt)}`;
    head.append(who, when);
    body.append(head);

    if (m.attachment) {
      const file = document.createElement('span');
      file.className = 'search-hit-file';
      file.append(m.attachment.type === 'IMAGE' ? '사진 · ' : '파일 · ', highlighted(m.attachment.name, query));
      body.append(file);
    }
    if (m.content) {
      const text = document.createElement('span');
      text.className = 'search-hit-text';
      text.append(highlighted(m.content, query));
      body.append(text);
    }
    btn.append(avatar(m.sender, m.senderProfileImageUrl, 'sm'), body);
    btn.addEventListener('click', () => {
      search.activeId = m.id;
      els.searchResults.querySelectorAll('.search-hit.active').forEach((b) => b.classList.remove('active'));
      btn.classList.add('active');
      if (narrow.matches) { els.searchPanel.hidden = true; els.searchBtn.setAttribute('aria-expanded', 'false'); } // 휴대폰: 패널이 화면을 덮으니 닫고 이동
      jumpToMessage(m.id);
    });
    li.append(btn);
    return li;
  }

  // ---------- 온라인/오프라인 ----------
  // 온라인 = 앱을 어디서든 열어 둔 상태 (지금 이 방을 보고 있는지와는 무관)

  /** 현재 방 참여자 온라인 상태를 서버에서 다시 받기. 받는 동안 온 실시간 알림은 받은 뒤 순서대로 다시 적용 */
  async function loadPresence(room) {
    const seq = ++state.presenceSeq; // 겹쳐 부르면 마지막 응답만 반영
    state.presencePending ||= [];
    try {
      const p = await api.getPresence(room.id);
      if (seq !== state.presenceSeq || state.currentRoom?.id !== room.id) return;
      state.presenceMembers = p.members;
      const pending = state.presencePending;
      state.presencePending = null;
      for (const e of pending) setOnline(e.memberId, e.type === 'ONLINE');
      renderMembers();
    } catch (err) {
      if (seq === state.presenceSeq) state.presencePending = null;
      console.error(err);
    }
  }

  /** 실시간 알림 { type: 'ONLINE' | 'OFFLINE', roomId, memberId } */
  function applyPresence(e) {
    if (!state.currentRoom || e.roomId !== state.currentRoom.id) return;
    if (state.presencePending) { state.presencePending.push(e); return; } // 목록 받는 중
    if (!setOnline(e.memberId, e.type === 'ONLINE')) { loadPresence(state.currentRoom); return; } // 모르는 참여자
    renderMembers();
  }

  /** 참여자 한 명의 온라인 값 바꾸기. 목록에 없으면 false */
  function setOnline(memberId, online) {
    const m = state.presenceMembers.find((x) => x.id === memberId);
    if (!m) return false;
    m.online = online;
    return true;
  }

  function renderMembers() {
    // 온라인 먼저, 그다음 닉네임 순 (서버 정렬과 같게 — 실시간으로 바뀐 뒤에도 유지)
    const members = [...state.presenceMembers].sort((a, b) =>
      (b.online - a.online) || a.nickname.localeCompare(b.nickname, 'ko'));
    const onlineCount = members.filter((m) => m.online).length;
    els.membersBtn.hidden = false;
    els.membersCount.textContent = onlineCount;
    els.membersList.innerHTML = '';

    const head = document.createElement('li');
    head.className = 'members-head';
    head.textContent = `온라인 ${onlineCount} · 전체 ${members.length}`;
    els.membersList.append(head);

    for (const m of members) {
      const li = document.createElement('li');
      li.classList.toggle('offline', !m.online);
      const dot = document.createElement('span');
      dot.className = 'presence-dot';
      dot.title = m.online ? '온라인' : '오프라인';
      const name = document.createElement('span');
      name.className = 'name';
      name.textContent = m.nickname;
      li.append(avatar(m.nickname, m.profileImageUrl, 'sm'), dot, name);
      if (m.id === myId()) {
        const me = document.createElement('span');
        me.className = 'me';
        me.textContent = '나';
        li.append(me);
      }
      els.membersList.append(li);
    }
    if (document.activeElement === els.msgInput) updateMention(); // 참여자가 바뀌면 열려 있는 멘션 목록도
  }

  function resetMembers() {
    resetTyping();
    closeMention();
    state.unsubscribeReads?.();
    state.unsubscribeReads = null;
    state.reads = new Map();
    state.unsubscribePresence?.();
    state.unsubscribePresence = null;
    state.presenceMembers = [];
    state.presencePending = null;
    state.presenceSeq++;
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
    if (!room) return;
    if (state.editing && state.editing.roomId !== room.id) finishEdit();
    switchDraft(room.id);
    state.unsubscribe?.();
    state.unsubscribe = null;
    resetMembers();
    state.currentRoom = room;
    state.messages = [];
    state.bufferedNew = [];
    state.hasMore = false;
    state.loadingOlder = false;
    setRoomHeader(room);
    updateSendable();
    els.app.classList.add('in-room');
    const listed = state.rooms.find((r) => r.id === room.id);
    if (listed) { listed.unreadCount = 0; listed.mentionCount = 0; } // 들어왔으니 배지 제거
    renderRooms();

    closeSearch();
    els.searchBtn.hidden = false;
    els.messages.innerHTML = '<div class="empty">불러오는 중…</div>';

    // 목록을 받기 전에 구독해야 그사이의 새 메시지·수정·삭제를 놓치지 않음. 목록을 그릴 때까지는 모아 둠
    const connected = !!state.socket?.connected; // 끊겨 있으면 목록만 보여 줌 → 다시 연결되면 openRoom이 다시 불림
    let waiting = [];
    let unsubscribe = null;
    if (connected) {
      unsubscribe = state.socket.subscribe(room.id, (m) => { if (waiting) waiting.push(m); else onRoomMessage(m); });
      state.unsubscribe = unsubscribe;
    }
    await loadLatest(room);
    if (state.currentRoom !== room || state.unsubscribe !== unsubscribe) return; // 그새 다른 방으로 이동했거나 다시 열림
    const missed = waiting;
    waiting = null;
    missed.forEach(onRoomMessage);

    if (connected) {
      // 목록을 받기 전에 구독해야 그사이 바뀐 온라인 상태를 놓치지 않음
      state.unsubscribePresence = state.socket.subscribePresence(room.id, applyPresence);
      state.unsubscribeTyping = state.socket.subscribeTyping(room.id, applyTyping);
      state.unsubscribeReads = state.socket.subscribeReads(room.id, applyRead);
    }
    loadReads(room);
    loadPresence(room);
    els.msgInput.focus();
  }

  /** 보고 있는 방의 실시간 알림: 새 메시지(type 없음) / 수정 / 삭제 */
  function onRoomMessage(m) {
    if (m.type === 'MESSAGE_DELETED') {
      if (state.editing?.id === m.message.id) showToast('수정하던 메시지가 삭제됐어요');
      state.bufferedNew = state.bufferedNew.filter((x) => x.id !== m.message.id);
      removeMessage(m.message.id);
      updateJumpButton();
      return;
    }
    if (m.type === 'MESSAGE_UPDATED') {
      state.bufferedNew = state.bufferedNew.map((x) => (x.id === m.message.id ? m.message : x));
      applyMessageChange(m.message);
      return;
    }
    addLiveMessage(m);
  }

  // ---------- 읽음 표시 ----------
  // 1:1 방: 상대가 읽은 내 메시지 중 가장 최근 것 아래에 "읽음" (인스타그램처럼)
  // 단체방: 내 메시지마다 아직 안 읽은 사람 수 (카카오톡처럼, 모두 읽으면 사라짐)
  async function loadReads(room) {
    try {
      const list = await api.getReads(room.id);
      if (state.currentRoom?.id !== room.id) return;
      state.reads = new Map(list.map((p) => [p.memberId, p.lastReadMessageId]));
      scheduleReadMarkers();
    } catch (err) {
      console.error(err);
    }
  }

  function applyRead(p) {
    if (p.roomId !== state.currentRoom?.id) return;
    if ((state.reads.get(p.memberId) || 0) >= p.lastReadMessageId) return; // 읽은 위치는 앞으로만
    state.reads.set(p.memberId, p.lastReadMessageId);
    scheduleReadMarkers();
  }

  let readMarkersQueued = false;
  /** 메시지를 여러 개 그릴 때 한 번만 계산하도록 다음 그리기 직전으로 미룸 */
  function scheduleReadMarkers() {
    if (readMarkersQueued) return;
    readMarkersQueued = true;
    requestAnimationFrame(() => { readMarkersQueued = false; renderReadMarkers(); });
  }

  function renderReadMarkers() {
    // 맨 아래를 보고 있었으면, 마지막 메시지 밑에 붙는 "읽음"까지 보이게 다시 맨 아래로
    const atBottom = state.atLatest && distanceFromBottom() < 4;
    drawReadMarkers();
    if (atBottom) scrollToBottom();
  }

  function drawReadMarkers() {
    const room = state.currentRoom;
    els.messages.querySelectorAll('.read-receipt, .unread-count').forEach((e) => e.remove());
    if (!room || !state.me || state.reads.size === 0) return;
    const mine = state.messages.filter((m) => isMine(m) && !m.deleted);

    if (isDirect(room)) {
      const partnerRead = state.reads.get(room.partner?.id) || 0;
      const last = [...mine].reverse().find((m) => m.id <= partnerRead);
      const body = last && messageEl(last.id)?.querySelector('.msg-body');
      if (body) {
        const tag = document.createElement('div');
        tag.className = 'read-receipt';
        tag.textContent = '읽음';
        body.append(tag);
      }
      return;
    }

    const others = [...state.reads.entries()].filter(([id]) => id !== myId()).map(([, read]) => read);
    for (const m of mine) {
      const unread = others.filter((read) => read < m.id).length;
      const time = unread > 0 && messageEl(m.id)?.querySelector('.row .time');
      if (!time) continue;
      const badge = document.createElement('span');
      badge.className = 'unread-count';
      badge.textContent = String(unread);
      badge.title = `${unread}명이 아직 안 읽었어요`;
      time.before(badge);
    }
  }

  // ---------- 입력 중 표시 ----------
  const TYPING_RESEND_MS = 3000; // 입력하는 동안 이 간격으로 "입력 중" 다시 알림
  const TYPING_EXPIRE_MS = 5000; // 이 시간 동안 소식이 없으면 입력 중 표시 제거 (창 닫힘 등 대비)

  /** 다른 사람의 입력 중/멈춤 알림 반영 */
  function applyTyping(e) {
    if (!state.currentRoom || e.roomId !== state.currentRoom.id) return;
    if (e.memberId === myId()) return;
    const prev = state.typers.get(e.memberId);
    if (prev) clearTimeout(prev.timer);
    if (e.typing) {
      const timer = setTimeout(() => { state.typers.delete(e.memberId); renderTyping(); }, TYPING_EXPIRE_MS);
      state.typers.set(e.memberId, { nickname: e.nickname, timer });
    } else {
      state.typers.delete(e.memberId);
    }
    renderTyping();
  }

  function renderTyping() {
    const names = [...state.typers.values()].map((t) => t.nickname);
    els.typingIndicator.hidden = names.length === 0;
    if (names.length === 0) { els.typingIndicator.textContent = ''; return; }
    els.typingIndicator.textContent = names.length === 1 ? `${names[0]}님이 입력 중`
      : names.length === 2 ? `${names[0]}님, ${names[1]}님이 입력 중`
      : `${names[0]}님 외 ${names.length - 1}명이 입력 중`;
  }

  /** 내 입력창 변화 → 필요할 때만 서버에 알림 (키마다 보내지 않음) */
  function onComposerInput() {
    autoResize();
    if (state.editing) return; // 수정은 "입력 중"으로 알리지 않음
    if (!state.currentRoom || !state.socket?.connected) return;
    if (!els.msgInput.value.trim()) { stopMyTyping(); return; }
    const now = Date.now();
    if (now - state.typingSentAt >= TYPING_RESEND_MS) {
      state.typingSentAt = now;
      state.socket.sendTyping(state.currentRoom.id, true);
    }
  }

  function stopMyTyping() {
    if (!state.typingSentAt) return;
    state.typingSentAt = 0;
    if (state.currentRoom) state.socket?.sendTyping(state.currentRoom.id, false);
  }

  /** 방을 나갈 때: 내 입력 중 해제 + 구독/표시 정리 */
  function resetTyping() {
    stopMyTyping();
    state.unsubscribeTyping?.();
    state.unsubscribeTyping = null;
    for (const t of state.typers.values()) clearTimeout(t.timer);
    state.typers.clear();
    renderTyping();
  }

  // ---------- 멘션 자동완성 ----------
  // 입력창에서 @를 치면 방 참여자 목록. 고르면 "@아이디 "를 넣음 (저장·판별은 서버가 글에서 찾아서 함)
  const mention = { start: -1, items: [], index: 0, dismissed: -1 }; // dismissed: Esc로 닫은 @ 위치 (그 @에서는 다시 안 염)

  /** 커서 바로 앞이 "@글자"면 { start, query }, 아니면 null */
  function mentionQuery() {
    const { value, selectionStart: caret, selectionEnd } = els.msgInput;
    if (caret !== selectionEnd) return null;
    const hit = /(?:^|[^A-Za-z0-9_.@])@([^\s@]{0,20})$/.exec(value.slice(0, caret));
    return hit && { start: caret - hit[1].length - 1, query: hit[1].toLowerCase() };
  }

  /** 앞부분이 맞는 사람 먼저, 그다음 포함. 안 맞으면 -1 */
  function mentionRank(m, query) {
    const names = [m.username.toLowerCase(), m.nickname.toLowerCase()];
    if (names.some((n) => n.startsWith(query))) return 0;
    return names.some((n) => n.includes(query)) ? 1 : -1;
  }

  function updateMention() {
    const q = mentionQuery();
    if (!q) mention.dismissed = -1;
    if (!q || q.start === mention.dismissed) { closeMention(); return; }
    const items = state.presenceMembers
      .filter((m) => m.id !== myId())
      .map((m) => ({ m, rank: mentionRank(m, q.query) }))
      .filter((x) => x.rank >= 0)
      .sort((a, b) => a.rank - b.rank || a.m.nickname.localeCompare(b.m.nickname, 'ko'))
      .map((x) => x.m);
    // 아이디를 끝까지 다 쳤으면 고를 게 없으니 닫음 → Enter가 바로 전송
    if (!items.length || (items.length === 1 && items[0].username.toLowerCase() === q.query)) { closeMention(); return; }
    const prevId = els.mentionList.hidden ? null : mention.items[mention.index]?.id;
    mention.start = q.start;
    mention.items = items;
    els.mentionList.replaceChildren(...items.map(mentionItem));
    els.mentionList.hidden = false;
    focusMention(Math.max(0, items.findIndex((m) => m.id === prevId)));
  }

  function mentionItem(m, i) {
    const li = document.createElement('li');
    li.id = `mention-${m.id}`;
    li.setAttribute('role', 'option');
    const name = document.createElement('strong');
    name.textContent = m.nickname;
    const id = document.createElement('small');
    id.textContent = `@${m.username}`;
    li.append(avatar(m.nickname, m.profileImageUrl, 'sm'), name, id);
    li.addEventListener('mousedown', (e) => e.preventDefault()); // 입력창 포커스 유지
    li.addEventListener('click', () => pickMention(i));
    return li;
  }

  function focusMention(i) {
    const n = mention.items.length;
    mention.index = (i + n) % n;
    [...els.mentionList.children].forEach((li, j) => {
      li.setAttribute('aria-selected', String(j === mention.index));
      if (j === mention.index) {
        li.scrollIntoView({ block: 'nearest' });
        els.msgInput.setAttribute('aria-activedescendant', li.id);
      }
    });
  }

  function pickMention(i) {
    const input = els.msgInput;
    const end = input.selectionStart;
    const space = /^\s/.test(input.value.slice(end)) ? '' : ' '; // 이미 공백이 있으면 또 넣지 않음
    input.setRangeText(`@${mention.items[i].username}${space}`, mention.start, end, 'end');
    closeMention();
    input.focus();
    onComposerInput();
  }

  function closeMention() {
    els.mentionList.hidden = true;
    mention.items = [];
    els.msgInput.removeAttribute('aria-activedescendant');
  }

  /** 목록이 열려 있을 때의 키. 처리했으면 true (전송·수정 취소로 넘어가지 않음) */
  function onMentionKey(e) {
    if (els.mentionList.hidden || e.isComposing) return false;
    if (e.key === 'ArrowDown') focusMention(mention.index + 1);
    else if (e.key === 'ArrowUp') focusMention(mention.index - 1);
    else if ((e.key === 'Enter' || e.key === 'Tab') && !e.shiftKey) pickMention(mention.index);
    else if (e.key === 'Escape') { mention.dismissed = mention.start; closeMention(); }
    else return false;
    e.preventDefault();
    return true;
  }

  els.msgInput.addEventListener('input', updateMention);
  els.msgInput.addEventListener('click', updateMention);
  els.msgInput.addEventListener('keyup', (e) => {
    if (['ArrowLeft', 'ArrowRight', 'Home', 'End'].includes(e.key)) updateMention();
  });
  els.msgInput.addEventListener('blur', closeMention);

  function sendMessage() {
    if (!checkLength()) return; // 길이를 가장 먼저 확인 (수정도 같음)
    if (state.editing) { saveEdit(); return; }
    const content = els.msgInput.value.trim();
    if (!content || !state.currentRoom) return;
    if (!state.socket?.connected) { showToast('서버와 연결되지 않았어요'); return; }
    state.socket.send({ roomId: state.currentRoom.id, sender: state.nickname, content });
    stopMyTyping();
    els.msgInput.value = '';
    autoResize();
  }

  els.msgForm.addEventListener('submit', (e) => { e.preventDefault(); sendMessage(); });

  /** 방을 옮길 때(null이면 닫을 때): 쓰던 글은 그 방 것으로 보관하고, 옮겨 갈 방에서 쓰던 글을 꺼냄. 수정 중이면 먼저 끝낼 것 */
  function switchDraft(nextRoomId) {
    const prevId = state.currentRoom?.id ?? null;
    if (prevId === nextRoomId) return; // 재연결 등으로 같은 방을 다시 열 때는 그대로
    if (prevId != null) {
      if (els.msgInput.value.trim()) state.drafts.set(prevId, els.msgInput.value);
      else state.drafts.delete(prevId);
    }
    els.msgInput.value = state.drafts.get(nextRoomId) ?? '';
    autoResize();
  }

  /** 파일 설명으로 보낸 글만 지움. 올리는 동안 이어 쓴 글, 옮겨 간 다른 방의 글, 수정 중인 글은 그대로 둠 */
  function clearSentCaption(roomId, caption) {
    const rest = (text = '') => (text.trimStart().startsWith(caption) ? text.trimStart().slice(caption.length).trimStart() : text);
    if (state.currentRoom?.id !== roomId) {
      const left = rest(state.drafts.get(roomId));
      if (left) state.drafts.set(roomId, left);
      else state.drafts.delete(roomId);
    } else if (state.editing) {
      state.editing.draft = rest(state.editing.draft);
    } else {
      els.msgInput.value = rest(els.msgInput.value);
      autoResize();
      if (!els.msgInput.value) stopMyTyping();
    }
  }

  // ---------- 사진·파일 보내기 ----------
  const MAX_ATTACHMENT = 10 * 1024 * 1024;
  let uploading = 0;

  /** 입력창에 쓰던 글은 첫 파일의 설명으로 함께 보냄 */
  async function sendFiles(files) {
    const room = state.currentRoom;
    if (!room || !files.length) return;
    if (els.msgForm.hidden) { showToast('이 방에서는 파일을 보낼 수 없어요'); return; }
    if (state.editing) { showToast('수정을 마친 뒤에 파일을 보내 주세요'); return; }
    if (!state.me) { showToast('로그인해야 파일을 보낼 수 있어요'); return; }
    if (!checkLength()) return; // 입력창 글은 첫 파일의 설명으로 붙으므로 같은 제한
    let caption = els.msgInput.value.trim();
    for (const file of files) {
      if (file.size > MAX_ATTACHMENT) { showToast(`${file.name}: 10MB 이하만 보낼 수 있어요`); continue; }
      uploading++;
      els.attachBtn.classList.add('busy');
      els.attachBtn.disabled = true;
      try {
        const saved = await api.sendAttachment(room.id, file, caption);
        if (caption) { clearSentCaption(room.id, caption); caption = ''; }
        // 실시간 알림보다 응답이 먼저 오면 바로 그림 (같은 id가 오면 구독 쪽에서 무시)
        if (state.currentRoom === room) addLiveMessage(saved);
      } catch (err) {
        showToast(err.message || `${file.name}을(를) 보내지 못했어요`);
      } finally {
        uploading--;
        if (!uploading) { els.attachBtn.classList.remove('busy'); els.attachBtn.disabled = false; }
      }
    }
  }

  els.attachBtn.addEventListener('click', () => els.attachInput.click());
  els.attachInput.addEventListener('change', () => {
    const files = [...els.attachInput.files];
    els.attachInput.value = ''; // 같은 파일을 다시 골라도 change가 오도록
    sendFiles(files);
  });
  // 스크린샷 등 붙여넣기
  els.msgInput.addEventListener('paste', (e) => {
    const files = [...(e.clipboardData?.files || [])];
    if (files.length) { e.preventDefault(); sendFiles(files); }
  });
  // 채팅 화면에 끌어다 놓기
  const chatArea = document.querySelector('.chat');
  let dragDepth = 0;
  const hasFiles = (e) => [...(e.dataTransfer?.types || [])].includes('Files');
  chatArea.addEventListener('dragenter', (e) => {
    if (!hasFiles(e) || !state.currentRoom) return;
    e.preventDefault();
    dragDepth++;
    chatArea.classList.add('drop-target');
  });
  chatArea.addEventListener('dragover', (e) => { if (hasFiles(e) && state.currentRoom) e.preventDefault(); });
  chatArea.addEventListener('dragleave', () => {
    if (dragDepth && --dragDepth === 0) chatArea.classList.remove('drop-target');
  });
  chatArea.addEventListener('drop', (e) => {
    if (!hasFiles(e)) return;
    e.preventDefault();
    dragDepth = 0;
    chatArea.classList.remove('drop-target');
    sendFiles([...e.dataTransfer.files]);
  });
  els.msgInput.addEventListener('keydown', (e) => {
    if (onMentionKey(e)) return; // 멘션 목록이 열려 있으면 Enter는 전송이 아니라 선택
    if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); sendMessage(); }
    else if (e.key === 'Escape' && state.editing) { e.preventDefault(); finishEdit(); }
    else if (e.key === 'ArrowUp' && !state.editing && !els.msgInput.value) { e.preventDefault(); editLastMine(); }
  });
  const COMPOSER_MAX_HEIGHT = 182; // 7줄. 넘으면 입력창 안에서 휠로 스크롤
  function autoResize() {
    els.msgInput.style.height = 'auto';
    const full = els.msgInput.scrollHeight;
    els.msgInput.style.height = Math.min(full, COMPOSER_MAX_HEIGHT) + 'px';
    els.msgInput.style.overflowY = full > COMPOSER_MAX_HEIGHT ? 'auto' : 'hidden';
    updateCharLimit();
  }

  // ---------- 글자 수 제한 ----------
  // 입력은 얼마든지 할 수 있고, 보낼 때 길이를 먼저 확인. 넘은 만큼 입력창 옆에 빨간 숫자로 표시
  const MAX_MESSAGE_LENGTH = 1000; // 서버와 같은 값 (ChatMessageService.MAX_LENGTH)
  const overBy = () => els.msgInput.value.trim().length - MAX_MESSAGE_LENGTH;

  function updateCharLimit() {
    const over = overBy();
    els.charOver.hidden = over <= 0;
    els.charOver.textContent = over > 0 ? `-${over.toLocaleString()}` : '';
    els.charOver.title = over > 0
      ? `${MAX_MESSAGE_LENGTH.toLocaleString()}자까지 보낼 수 있어요 (${over.toLocaleString()}자 초과)` : '';
    els.msgForm.classList.toggle('over-limit', over > 0);
  }

  /** 길이를 넘었으면 안내하고 false */
  function checkLength() {
    const over = overBy();
    if (over <= 0) return true;
    showToast(`글자 수가 ${over.toLocaleString()}자 넘어서 보낼 수 없어요 (최대 ${MAX_MESSAGE_LENGTH.toLocaleString()}자)`);
    els.msgInput.focus();
    return false;
  }
  els.msgInput.addEventListener('input', onComposerInput);

  els.back.addEventListener('click', () => {
    els.app.classList.remove('in-room');
  });

  // ---------- 계정 알림 ----------
  /** 관리자가 나를 정지하거나 권한을 바꾸면 서버가 세션을 끊고 알려줌 → 로그인 화면으로 */
  function onAccountEvent(e) {
    if (e.type !== 'SIGNED_OUT' || state.withdrawing) return; // 탈퇴는 이 화면이 직접 로그인 화면으로 보냄
    alert(e.reason || '로그아웃되었습니다');
    location.assign('/login?expired');
  }

  // ---------- 시작 ----------
  let connectedOnce = false;
  const subscriptions = [];

  function connectSocket() {
    setStatus('wait');
    try {
      state.socket = api.connect({
        onConnect: () => {
          setStatus('on');
          // 연결될 때마다(재연결 포함) 구독을 새로 걸어야 함
          subscriptions.splice(0).forEach((unsub) => unsub());
          if (state.me) {
            subscriptions.push(state.socket.subscribeMyRooms(onRoomListEvent));
            subscriptions.push(state.socket.subscribeFriends(onFriendEvent));
            subscriptions.push(state.socket.subscribeAccount(onAccountEvent));
            subscriptions.push(state.socket.subscribeErrors((e) => { if (e.type === 'SEND_FAILED') showToast(e.message); }));
          }
          if (connectedOnce) { loadRooms(); loadFriends(); } // 끊긴 동안 놓친 변경 반영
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
    // 로그인한 사용자가 있으면 그 프로필 사용, 없으면(skip-login) 닉네임 직접 입력
    try { state.me = await api.getMe(); } catch (err) { console.error(err); }

    if (state.me) {
      state.nickname = state.me.nickname;
      els.adminLink.hidden = !isAdmin(); // 관리자만 /admin 링크
    } else {
      els.tabFriends.hidden = true; // 친구 기능은 로그인 필요
      els.logoutBtn.hidden = true;
      if (!state.nickname) askNickname();
    }
    renderMe();
    loadRooms();
    loadFriends(); // 받은 요청 배지 표시용
    connectSocket();
  }
  init();
})();

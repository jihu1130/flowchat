/**
 * 관리자 페이지 (/admin): 통계 + 회원 목록(10명씩) + 비슷한 순 검색 + 권한 변경/정지.
 * 서버가 /admin 과 /api/admin/** 를 ROLE_ADMIN만 허용하므로, 여기 오는 사람은 관리자.
 */
(function () {
  const $ = (id) => document.getElementById(id);
  const els = {
    me: $('admin-me'), stats: $('stats'), total: $('member-total'),
    searchForm: $('search-form'), searchInput: $('search-input'), searchClear: $('search-clear'),
    hint: $('search-hint'), rows: $('member-rows'), pager: $('pager'), toast: $('toast'),
  };

  const state = { me: null, query: '', page: 0 };

  // ---------- 서버 요청 ----------
  async function request(method, url, body) {
    const res = await fetch(url, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : {},
      body: body ? JSON.stringify(body) : undefined,
    });
    // 세션이 끊겼거나(정지/권한 변경) 로그인 화면으로 돌려보내진 경우
    if (res.redirected && new URL(res.url).pathname === '/login') {
      location.assign('/login?expired');
      throw new Error('로그인이 필요합니다');
    }
    if (!res.ok) {
      const data = await res.json().catch(() => null);
      throw new Error(data?.message || `요청 실패 (${res.status})`);
    }
    return res.status === 204 ? null : res.json();
  }

  const api = {
    me: () => request('GET', '/api/me'),
    stats: () => request('GET', '/api/admin/stats'),
    members: (query, page) => {
      const q = new URLSearchParams({ page });
      if (query) q.set('query', query);
      return request('GET', `/api/admin/members?${q}`);
    },
    changeRole: (id, role) => request('PATCH', `/api/admin/members/${id}/role`, { role }),
    setSuspended: (id, suspended) => request('PATCH', `/api/admin/members/${id}/suspended`, { suspended }),
  };

  // ---------- 공용 ----------
  const COLORS = ['#4d6b8a', '#8a5a44', '#6b6a3a', '#6a4d72', '#3f6f66', '#7a4a55'] /* app.js와 같은 색 */;
  const colorOf = (s) => COLORS[[...String(s)].reduce((a, c) => a + c.charCodeAt(0), 0) % COLORS.length];

  function avatar(name, imageUrl) {
    const el = document.createElement('span');
    el.className = 'avatar sm';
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

  function showToast(text) {
    els.toast.textContent = text;
    els.toast.classList.remove('hidden');
    clearTimeout(showToast.t);
    showToast.t = setTimeout(() => els.toast.classList.add('hidden'), 2500);
  }

  function el(tag, className, text) {
    const e = document.createElement(tag);
    if (className) e.className = className;
    if (text != null) e.textContent = text;
    return e;
  }

  function button(text, className, onClick) {
    const b = el('button', className, text);
    b.type = 'button';
    b.addEventListener('click', onClick);
    return b;
  }

  /** 검색어와 그대로 겹치는 부분을 <mark>로 강조 (textContent만 사용 → XSS 없음) */
  function highlighted(text, query) {
    const span = document.createElement('span');
    const i = query ? text.toLowerCase().indexOf(query.toLowerCase()) : -1;
    if (i < 0) { span.textContent = text; return span; }
    span.append(text.slice(0, i), el('mark', null, text.slice(i, i + query.length)), text.slice(i + query.length));
    return span;
  }

  const fmtDate = (iso) => new Date(iso).toLocaleDateString('ko-KR', { year: 'numeric', month: '2-digit', day: '2-digit' });

  // ---------- 통계 ----------
  async function loadStats() {
    try {
      const s = await api.stats();
      const items = [['회원', s.members], ['관리자', s.admins], ['정지', s.suspended, s.suspended > 0],
        ['공개 방', s.publicRooms], ['비공개 방', s.privateRooms], ['1:1 방', s.directRooms], ['메시지', s.messages]];
      els.stats.replaceChildren(...items.map(([label, value, warn]) => {
        const card = el('div', 'admin-stat' + (warn ? ' warn' : ''));
        card.append(el('small', null, label), el('strong', null, value.toLocaleString()));
        return card;
      }));
    } catch (err) {
      showToast(err.message);
    }
  }

  // ---------- 회원 목록 ----------
  async function loadMembers() {
    try {
      const page = await api.members(state.query, state.page);
      state.page = page.page;
      renderMembers(page);
      renderPager(page);
    } catch (err) {
      showToast(err.message);
    }
  }

  function renderMembers(page) {
    els.total.textContent = page.totalElements.toLocaleString();
    els.hint.hidden = !state.query;
    els.hint.textContent = state.query
      ? `“${state.query}”와 비슷한 아이디·닉네임 순 · ${page.totalElements}명` : '';
    els.searchClear.hidden = !state.query;

    if (!page.content.length) {
      const tr = el('tr', 'empty-row');
      const td = el('td', null, state.query ? '비슷한 회원이 없어요' : '회원이 없어요');
      td.colSpan = 5;
      tr.append(td);
      els.rows.replaceChildren(tr);
      return;
    }
    els.rows.replaceChildren(...page.content.map(memberRow));
  }

  function memberRow(m) {
    const self = m.id === state.me?.id;
    const tr = el('tr', m.suspended ? 'is-suspended' : '');

    const who = el('div', 'who');
    const text = el('div', 'who-text');
    const name = el('strong');
    name.append(highlighted(m.nickname, state.query));
    if (self) name.append(el('span', 'me-tag', '나'));
    const id = el('small');
    id.append('@', highlighted(m.username, state.query));
    text.append(name, id);
    who.append(avatar(m.nickname, m.profileImageUrl), text);

    const tdWho = el('td'); tdWho.append(who);
    const tdRole = el('td'); tdRole.append(el('span', `pill ${m.role === 'ADMIN' ? 'admin' : 'user'}`, m.role === 'ADMIN' ? '관리자' : '일반'));
    const tdState = el('td'); tdState.append(el('span', `pill ${m.suspended ? 'suspended' : 'active'}`, m.suspended ? '정지' : '정상'));
    const tdDate = el('td', 'date', fmtDate(m.createdAt));
    const tdActions = el('td', 'actions');

    if (!self) {
      tdActions.append(m.role === 'ADMIN'
        ? button('관리자 해제', 'btn-sm ghost', () => act(() => api.changeRole(m.id, 'USER'),
            `${m.nickname}님을 일반 회원으로 바꿨어요`, `${m.nickname}님의 관리자 권한을 해제할까요?\n해당 회원은 로그아웃돼요.`))
        : button('관리자로', 'btn-sm ghost', () => act(() => api.changeRole(m.id, 'ADMIN'),
            `${m.nickname}님을 관리자로 지정했어요`, `${m.nickname}님을 관리자로 지정할까요?\n해당 회원은 다시 로그인해야 해요.`)));

      const suspend = m.suspended
        ? button('정지 해제', 'btn-sm primary', () => act(() => api.setSuspended(m.id, false),
            `${m.nickname}님의 정지를 해제했어요`))
        : button('정지', 'btn-sm danger', () => act(() => api.setSuspended(m.id, true),
            `${m.nickname}님을 정지했어요`, `${m.nickname}(@${m.username})님을 정지할까요?\n바로 로그아웃되고 다시 로그인할 수 없어요.`));
      if (m.role === 'ADMIN' && !m.suspended) {
        suspend.disabled = true;
        suspend.title = '관리자는 정지할 수 없어요 (먼저 관리자 해제)';
      }
      tdActions.append(suspend);
    }

    tr.append(tdWho, tdRole, tdState, tdDate, tdActions);
    return tr;
  }

  /** 이전 · 1 … 4 5 [6] 7 8 … 20 · 다음 */
  function renderPager(page) {
    const total = page.totalPages;
    const cur = page.page;
    els.pager.hidden = total <= 1;
    if (total <= 1) { els.pager.replaceChildren(); return; }

    const go = (p) => { state.page = p; loadMembers(); window.scrollTo({ top: 0, behavior: 'smooth' }); };
    const pageBtn = (p) => {
      const b = button(String(p + 1), '', () => go(p));
      if (p === cur) b.setAttribute('aria-current', 'page');
      b.setAttribute('aria-label', `${p + 1}페이지`);
      return b;
    };

    const nodes = [];
    const prev = button('이전', '', () => go(cur - 1));
    prev.disabled = cur === 0;
    nodes.push(prev);

    const from = Math.max(0, Math.min(cur - 2, total - 5));
    const to = Math.min(total - 1, from + 4);
    if (from > 0) { nodes.push(pageBtn(0)); if (from > 1) nodes.push(el('span', 'gap', '…')); }
    for (let p = from; p <= to; p++) nodes.push(pageBtn(p));
    if (to < total - 1) { if (to < total - 2) nodes.push(el('span', 'gap', '…')); nodes.push(pageBtn(total - 1)); }

    const next = button('다음', '', () => go(cur + 1));
    next.disabled = cur >= total - 1;
    nodes.push(next);
    els.pager.replaceChildren(...nodes);
  }

  async function act(fn, successText, confirmText) {
    if (confirmText && !confirm(confirmText)) return;
    try {
      await fn();
      showToast(successText);
      loadStats();
      loadMembers(); // 같은 페이지 다시
    } catch (err) {
      showToast(err.message || '처리하지 못했어요');
    }
  }

  // ---------- 검색 ----------
  els.searchForm.addEventListener('submit', (e) => {
    e.preventDefault();
    state.query = els.searchInput.value.trim();
    state.page = 0;
    loadMembers();
  });
  els.searchClear.addEventListener('click', () => {
    els.searchInput.value = '';
    state.query = '';
    state.page = 0;
    loadMembers();
    els.searchInput.focus();
  });

  // ---------- 시작 ----------
  (async function init() {
    try {
      state.me = await api.me();
      if (state.me) els.me.textContent = `${state.me.nickname} (@${state.me.username})`;
    } catch (err) {
      console.error(err);
    }
    loadStats();
    loadMembers();
  })();
})();

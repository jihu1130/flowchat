// 소개 페이지: 로그인 여부에 따라 버튼 바꾸기
(() => {
  // 로그인했으면 "채팅 열기", 아니면 "가입하기/로그인"
  // 로그인 안 했으면 서버가 /login으로 보내므로(302) 따라가지 않고 그 자체로 판단
  async function whoAmI() {
    try {
      const res = await fetch('/api/me', { redirect: 'manual', headers: { Accept: 'application/json' } });
      if (!res.ok || !(res.headers.get('content-type') || '').includes('json')) return null;
      return await res.json();
    } catch {
      return null;
    }
  }

  whoAmI().then((me) => {
    if (!me) return;
    document.querySelectorAll('[data-when="guest"]').forEach((el) => { el.hidden = true; });
    document.querySelectorAll('[data-when="member"]').forEach((el) => { el.hidden = false; });
    document.getElementById('me-name').textContent = me.nickname;
  });
})();

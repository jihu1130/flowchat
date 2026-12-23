// 소개 페이지: 로그인 여부에 따라 버튼 바꾸기 + 미리보기 대화 한 번 재생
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

  // 미리보기 대화: 화면에 처음 보일 때 한 번만 (움직임 줄이기 설정이면 css가 바로 보여 줌)
  const demo = document.querySelector('.demo');
  if (demo && 'IntersectionObserver' in window) {
    demo.classList.add('wait'); // 재생 전에는 숨겨 둠 (다 보였다 사라지는 깜빡임 방지)
    const io = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting)) {
        demo.classList.add('play');
        io.disconnect();
      }
    }, { threshold: 0.4 });
    io.observe(demo);
  }
})();

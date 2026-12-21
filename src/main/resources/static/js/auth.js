// 로그인/가입 폼: 비밀번호 표시 토글 + 빈 칸이면 버튼 비활성화
document.querySelectorAll('.form').forEach((form) => {
  const submit = form.querySelector('.primary');
  const inputs = [...form.querySelectorAll('input:not([type=hidden])')];

  const update = () => {
    inputs.forEach((i) => i.closest('.field').classList.toggle('has-value', i.value.length > 0));
    submit.disabled = inputs.some((i) => !i.value.trim());
  };
  inputs.forEach((i) => i.addEventListener('input', update));
  update();

  form.querySelectorAll('.toggle-pw').forEach((btn) => {
    btn.addEventListener('click', () => {
      const input = btn.closest('.field').querySelector('input');
      const show = input.type === 'password';
      input.type = show ? 'text' : 'password';
      btn.textContent = show ? '숨기기' : '표시';
    });
  });
});

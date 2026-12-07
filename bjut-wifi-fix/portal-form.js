(function (credentials) {
  if (location.origin !== 'https://wlgn.bjut.edu.cn') return 'wrong-origin';
  if (window.__bjutSubmitted) return 'submitted';
  const visible = el => el && !el.disabled && el.getClientRects().length > 0;
  for (const form of document.forms) {
    const account = form.querySelector('input[name="DDDDD"]');
    const password = form.querySelector('input[type="password"][name="upass"]');
    const button = form.querySelector('[name="0MKKey"]');
    if (![account, password, button].every(visible)) continue;
    if (form.querySelector('input[name="captcha"]') && visible(form.querySelector('input[name="captcha"]'))) return 'manual';
    if (form.querySelector('input[name="C1"]:not(:checked)')) return 'manual';
    if (form.hasAttribute('action') && new URL(form.action, location.href).origin !== location.origin) return 'manual';
    if (!credentials) return 'ready';
    window.__bjutSubmitted = true;
    for (const [el, value] of [[account, credentials[0]], [password, credentials[1]]]) {
      el.value = value;
      el.dispatchEvent(new Event('input', {bubbles: true}));
      el.dispatchEvent(new Event('change', {bubbles: true}));
    }
    button.click();
    return 'submitted';
  }
  return 'loading';
})

const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const source = fs.readFileSync(require('node:path').join(__dirname, 'portal-form.js'), 'utf8');
function sample(origin = 'https://wlgn.bjut.edu.cn') {
  const el = () => ({value: '', getClientRects: () => [1], dispatchEvent() {}});
  const user = el(), password = el(), button = el();
  let clicks = 0;
  button.click = () => { clicks++; };
  const fields = {'input[name="DDDDD"]': user, 'input[type="password"][name="upass"]': password, '[name="0MKKey"]': button};
  const form = {querySelector: key => fields[key], hasAttribute: () => false};
  const run = vm.runInNewContext(source, {document: {forms: [form]}, location: {origin, href: origin+'/'}, window: {}, Event: class {}, URL});
  return {run, fields, password, user, form, clicks: () => clicks};
}
let p = sample();
assert.equal(p.run(null), 'ready');
assert.equal(p.clicks(), 0);
assert.equal(p.run(['demo', 'demo&"']), 'submitted');
assert.equal(p.password.value, 'demo&"');
assert.equal(p.user.value, 'demo');
p.run(['demo', 'demo&"']);
assert.equal(p.clicks(), 1);
p = sample('https://example.org'); assert.equal(p.run(['demo','test']), 'wrong-origin'); assert.equal(p.clicks(),0);
p = sample(); p.fields['input[name="captcha"]'] = p.user; assert.equal(p.run(['demo','test']), 'manual'); assert.equal(p.password.value, '');
p = sample(); p.form.hasAttribute = () => true; p.form.action = 'https://example.org/'; assert.equal(p.run(['demo','test']), 'manual'); assert.equal(p.clicks(),0);
console.log('Passed: preview, field events, submit once, wrong host, challenge, foreign form action.');

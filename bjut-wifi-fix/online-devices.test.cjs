const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const source=fs.readFileSync(require('node:path').join(__dirname,'online-devices.js'),'utf8');
const visible=()=>[1];
function fixture(statuses,empty=false){
  let clicks=0;
  const body={};
  const heading={innerText:'在线信息',getClientRects:visible,querySelectorAll:()=>[],querySelector:()=>null};
  const scope={parentElement:body,getClientRects:visible,innerText:empty?'在线信息 暂无在线设备':'在线信息 IP地址 MAC信息',
    querySelector:()=>true,querySelectorAll:()=>statuses.map(s=>s.action),contains:r=>statuses.some(s=>s.row===r)};
  heading.parentElement=scope;
  for(const s of statuses){
    s.row={innerText:'上线时间 08:47\nIP地址 '+s.ip+'\nMAC信息 '+s.mac+'\n操作 注销',getClientRects:visible,closest:()=>null};
    s.action={innerText:'注销',getClientRects:visible,closest:()=>s.row,click(){clicks++;}};
  }
  const history={innerText:'上网明细 历史 登录记录 192.0.2.66',getClientRects:visible};
  body.querySelectorAll=()=>[heading,history];
  const run=vm.runInNewContext(source,{location:{origin:'https://jfself.bjut.edu.cn',pathname:'/Self/dashboard'},
    getComputedStyle:()=>({visibility:'visible'}),document:{body,querySelectorAll:()=>[heading,history]},URL});
  return {run,clicks:()=>clicks};
}
let f=fixture([{ip:'192.0.2.1',mac:'02:00:00:00:00:01'},{ip:'2001:db8::1',mac:'02-00-00-00-00-01'},
 {ip:'192.0.2.2',mac:'02:00:00:00:00:02'},{ip:'192.0.2.2',mac:'02:00:00:00:00:02'}]);
assert.deepEqual(JSON.parse(JSON.stringify(f.run(null))),[['192.0.2.1','2001:db8::1'],['192.0.2.2']]);
assert.equal(f.run('192.0.2.66'),false);assert.equal(f.run('192.0.2.2'),false);
assert.equal(f.run('2001:db8::1'),true);assert.equal(f.clicks(),1);
f=fixture([],true);assert.deepEqual(JSON.parse(JSON.stringify(f.run(null))),[]);
f=fixture([]);assert.equal(f.run(null),null);
console.log('Verified: live rows only, MAC/dual-stack grouping, no historical logout, ambiguous target blocked, zero vs unknown.');

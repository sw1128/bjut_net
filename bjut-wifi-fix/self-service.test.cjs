const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const source=file=>fs.readFileSync(path.join(__dirname,file),'utf8');
const base='https://jfself.bjut.edu.cn';
const dash={location:{origin:base},document:{readyState:'complete',body:{innerText:
 '16900 MB\n已用流量\n13820 MB\n可用流量\n0.0000 元\n账户余额\n状 态： 正常\n套 餐： 本科生默认套餐\n计费周期：2026-11-01 至 2026-11-30\n在线信息\nIP地址 192.0.2.1'}}};
const info=vm.runInNewContext(source('dashboard.js'),dash);
assert.equal(info.plan,'本科生默认套餐');assert.equal(info.status,'正常');assert.equal(info.balance,'0.0000 元');
assert.ok(info.summary.includes('13820 MB'));assert.equal(info.cycle,'2026-11-01 至 2026-11-30');
assert.ok(!info.summary.includes('192.0.2.1'));
let clicks=0;
const title={textContent:'套餐： 本科生10元套餐',click(){clicks++}};
title.parentElement={innerText:'套餐： 本科生10元套餐 描述： 每月10元购买60GB流量',querySelectorAll(){return []}};
const ctx={location:{origin:base,pathname:'/Self/service/package'},window:{},document:{
 body:{innerText:'预计生效时间：2026-12-01'},querySelectorAll(){return [title]}}};
const run=vm.runInNewContext(source('booking.js'),ctx);
const catalog=run(null);assert.equal(clicks,0);assert.equal(catalog.options.length,1);
const selection={...catalog.options[0],effective:catalog.effective};
assert.equal(run({...selection,description:'changed'}).opened,false);
assert.equal(run({...selection,effective:'wrong date'}).opened,false);
assert.equal(run(selection).opened,true);assert.equal(run(selection).opened,false);assert.equal(clicks,1);
const decemberPlans=[
 ['本科生10元套餐','80GB'],['本科生20元套餐','160GB'],['本科生30元套餐','240GB'],
 ['本科生60元套餐','550GB'],['150元包月不限量套餐','不限量']
];
ctx.document.querySelectorAll=()=>decemberPlans.map(([name,description])=>({
 textContent:'套餐： '+name,
 parentElement:{innerText:'套餐： '+name+' 描述： '+description,querySelectorAll:()=>[]}
}));
assert.equal(JSON.stringify(run(null).options.map(item=>[item.name,item.description])),JSON.stringify(decemberPlans));
console.log('OK: dashboard fields, live catalog, no action on browse, changed plan/date rejected, one confirmed action.');
const account={value:'',dispatchEvent(){}}, password={value:'',dispatchEvent(){}};
const code={value:'',offsetWidth:100,getClientRects:()=>[1],dispatchEvent(){}};
const image={complete:true,naturalWidth:50,src:'data:image/gif;base64,R0lGODlh'};
let logins=0;
const submit={click(){logins++;}};
const form={method:'post',action:'https://jfself.bjut.edu.cn/Self/login/verify',querySelector(){return submit;}};
account.form=form;
const formMap={'input#account':account,'input#password':password,'input#code':code,'#codeimage':image};
const env={location:{origin:base,pathname:'/Self/login/',href:base+'/Self/login/'},document:{querySelector:key=>formMap[key]},window:{},URL,Event:class{},getComputedStyle:()=>({display:'block'})};
let login=vm.runInNewContext(source('self-login.js'),env);
assert.equal(login(null).required,true);
assert.equal(login({account:'demo',password:'example',code:''}).sent,false);
assert.equal(logins,0);
assert.equal(login({account:'demo',password:'example',code:'human-entry'}).sent,true);
assert.equal(login({account:'demo',password:'example',code:'human-entry'}).sent,false);
assert.equal(logins,1);
env.window={};delete formMap['input#code'];
login=vm.runInNewContext(source('self-login.js'),env);
assert.equal(login(null).required,false);
assert.equal(login({account:'demo',password:'example',code:''}).sent,true);
console.log('OK: saved account can submit directly without a challenge, challenge waits for manual entry, no duplicate login.');

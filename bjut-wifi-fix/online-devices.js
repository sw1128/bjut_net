(function findOnlineDevices(requestedIp) {
  if (location.origin !== 'https://jfself.bjut.edu.cn' || !/^\/Self\/dashboard(?:[;/]|$)/.test(location.pathname)) return null;
  const clean = t => (t || '').replace(/[\s\u00a0]/g, '');
  const txt = e => (e && (e.innerText || e.textContent) || '').trim();
  const visible = e => e && e.getClientRects().length>0 && getComputedStyle(e).visibility!=='hidden';
  const logout = 'a,button,input[type=button],input[type=submit]';
  const actions = node => Array.from(node.querySelectorAll(logout)).filter(a =>
    visible(a) && /^(?:注销|下线|强制下线)$/.test(clean(txt(a)||a.value)));
  const heading = Array.from(document.body.querySelectorAll('h1,h2,h3,h4,h5,h6,div,span,strong,b,legend,p,th')).find(e => {
    if (!visible(e)) return false;
    const t=clean(txt(e));return t==='在线信息' || (t.startsWith('在线信息时长单位') && t.length<55);
  });
  if (!heading) return null;
  let scope=heading;
  while (scope && scope !== document.body) {
    const containsList=scope.querySelector('table,.card-views,[data-index]') || (txt(scope).includes('IP地址') && actions(scope).length);
    if (containsList || /(?:没有找到匹配的记录|暂无在线设备|暂无在线记录|没有在线设备)/.test(txt(scope))) break;
    scope=scope.parentElement;
  }
  if (!scope || scope===document.body) return null;
  const allActions=actions(scope);
  const validIp = v => {
    const raw=(v||'').trim().replace(/^\[|\]$/g,'');
    if (/^(\d{1,3}\.){3}\d{1,3}$/.test(raw) && raw.split('.').every(x=>Number(x)<=255)) return raw;
    if (/^[\da-fA-F:.]+$/.test(raw) && raw.includes(':')) {
      try{return new URL('http://['+raw+']/').hostname.replace(/^\[|\]$/g,'');}catch(_){}
    }
    return '';
  };
  const records=[];
  for(const action of allActions){
    let row=action.closest('tr');
    if (!row) {
      for(let parent=action.parentElement;parent && parent!==scope;parent=parent.parentElement){
        if(/IP\s*(?:v[46])?\s*地址/i.test(txt(parent)) && actions(parent).length===1){row=parent;break;}
      }
    }
    if(!row || !scope.contains(row) || !visible(row))continue;
    const raw=txt(row);
    const candidates=[];
    for(const m of raw.matchAll(/(?:IP(?:v[46])?\s*地址|IPv[46])\s*[:：]?\s*(\d{1,3}(?:\.\d{1,3}){3}|[0-9a-f:]*:[0-9a-f:]+)/gi)) candidates.push(m[1]);
    const table=row.closest('table');
    const headers=table && table.tHead && table.tHead.rows.length ? Array.from(table.tHead.rows[table.tHead.rows.length-1].cells).map(c=>clean(txt(c))):[];
    if(row.cells)Array.from(row.cells).forEach((c,i)=>{
      if(/IP(?:v[46])?(?:地址)?/i.test(c.getAttribute('data-title')||headers[i]||'')) candidates.push(...txt(c).split(/[\s,，/]+/));
      if(!headers.length && validIp(txt(c))) candidates.push(txt(c));
    });
    const ips=Array.from(new Set(candidates.map(validIp).filter(Boolean)));
    const macMatch=raw.match(/\b(?:[\da-f]{2}[:-]){5}[\da-f]{2}\b/i);
    const mac=macMatch?macMatch[0].replace(/[:-]/g,'').toUpperCase():'';
    if(!ips.length)continue;
    records.push({key:mac&&!/^0+$/.test(mac)?'mac:'+mac:'ip:'+ips[0],ips,action});
  }
  if(requestedIp){
    const matches=records.filter(r=>r.ips.includes(requestedIp));
    if(matches.length!==1)return false;
    matches[0].action.click();return true;
  }
  if(allActions.length && !records.length)return null;
  if(!allActions.length && !/没有找到匹配的记录|暂无(?:在线)?(?:设备|记录|数据)|没有在线设备|共\s*0\s*(?:条|台)/.test(txt(scope)))return null;
  const groups=[];
  for(const record of records){
    const group=groups.find(g=>g.key===record.key || g.ips.some(ip=>record.ips.includes(ip)));
    if(group){group.ips=Array.from(new Set(group.ips.concat(record.ips)));}
    else groups.push({key:record.key,ips:[...record.ips]});
  }
  return groups.map(g=>g.ips);
})

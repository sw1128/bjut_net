(function (selection) {
  if (location.origin !== 'https://jfself.bjut.edu.cn' ||
      location.pathname.replace(/;[^/]+$/, '').replace(/\/$/, '') !== '/Self/service/package') return null;
  const norm = s => (s || '').replace(/\s+/g,' ').trim();
  const options = [];
  const seen = new Set();
  const nodes = Array.from(document.querySelectorAll('legend,label,span,h1,h2,h3,h4,h5,strong,b,p,div,td,a,button,option'));
  for (const el of nodes) {
    const t = norm(el.textContent);
    if (!t || t.length > 90 || /描述|日志/.test(t)) continue;
    const match = t.match(/^套\s*餐\s*[:：]\s*(.+)$/);
    if (!match || seen.has(match[1])) continue;
    let box=el;
    while (box && box!==document.body) {
      const block=norm(box.innerText || box.textContent);
      if (/描\s*述\s*[:：]/.test(block)) {
        if ((block.match(/套\s*餐\s*[:：]/g)||[]).length===1) {
          const d=block.split(/描\s*述\s*[:：]/)[1].trim().slice(0,350);
          const btn=Array.from(box.querySelectorAll('button,input[type=button],input[type=submit],a')).find(
            n=>/^(?:预约|选择|办理|申请|立即预约|预约此套餐)$/.test(norm(n.innerText || n.value)));
          options.push({name:match[1],description:d,element:btn || el});
          seen.add(match[1]);
        }
        break;
      }
      box=box.parentElement;
    }
  }
  const effective=(document.body.innerText.match(/(?:预计)?生效时间\s*[:：]?\s*(\d{4}-\d{2}-\d{2})/)||[])[1]||'';
  if(selection) {
    const pick=options.find(o=>o.name===selection.name && o.description===selection.description);
    if(!pick || effective!==selection.effective || window.__bjutBookingHandedOff)return {opened:false};
    window.__bjutBookingHandedOff=true;
    pick.element.click();
    return {opened:true};
  }
  return {effective,options:options.map(({name,description})=>({name,description}))};
})

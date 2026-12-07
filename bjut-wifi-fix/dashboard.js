(function () {
  if (location.origin !== 'https://jfself.bjut.edu.cn' || document.readyState !== 'complete') return null;
  const body = document.body.innerText.replace(/\u00a0/g, ' ');
  const start = body.search(/已用流量|可用流量|计费周期/);
  const end = start < 0 ? -1 : body.slice(start).search(/(?:在线信息|历史记录|预约套餐日志|消费记录|充值记录|账单明细)/);
  const t = end < 0 ? body : body.slice(0, start + end);
  const summary = t.slice(0, 16000);
  const plan = t.match(/(?:^|\n)\s*套\s*餐\s*[:：]\s*([^\n\r]{1,60})/);
  const cycle = t.match(/计费周期\s*[:：]?\s*(\d{4}-\d\d-\d\d)\s*至\s*(\d{4}-\d\d-\d\d)/);
  const status = t.match(/(?:^|\n)\s*状\s*态\s*[:：]\s*([^\s]{1,12})/);
  const money = t.match(/([\d,.]+)\s*元\s*账[户号]余额/) || t.match(/账[户号]余额\s*[:：]?\s*([\d,.]+)\s*元/);
  return {summary, plan: plan ? plan[1].trim() : '', cycle: cycle ? cycle[1] + ' 至 ' + cycle[2] : '',
          status:status ? status[1]: '', balance:money ? money[1]+' 元':''};
})()

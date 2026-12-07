(function(confirmText){
  if(location.origin!=='https://jfself.bjut.edu.cn')return null;
  const show=e=>e.getClientRects().length && getComputedStyle(e).visibility!=='hidden';
  const dialogs=Array.from(document.querySelectorAll('.modal.show,.modal.in,.layui-layer-dialog,.bootbox,.sweet-alert,[role="alertdialog"],[role="alert"],.alert-success,.alert-danger,.modal')).filter(show);
  for(const d of dialogs){
    let body=d.querySelector('.modal-body,.layui-layer-content,.bootbox-body,.swal-text')||d;
    const text=(body.innerText||'').trim().slice(0,700);
    if(!text)continue;
    const buttons=Array.from(d.querySelectorAll('button,a,input[type=button],input[type=submit]')).filter(show);
    const positive=buttons.find(e=>/^(确定|确认|确认预约|提交预约|提交|是|OK)$/i.test((e.innerText||e.value||'').trim()));
    const cancel=buttons.find(e=>/^(取消|关闭|否|返回)$/.test((e.innerText||e.value||'').trim()));
    if(confirmText){
      if(confirmText.text!==text)return {acted:false};
      const b=confirmText.ok?positive:cancel;
      if(!b)return {acted:false};
      b.click();return {acted:true};
    }
    return {text,canConfirm:!!positive,canCancel:!!cancel};
  }
  return null;
})

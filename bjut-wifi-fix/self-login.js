(function (cmd) {
  if (location.origin !== 'https://jfself.bjut.edu.cn' || !location.pathname.startsWith('/Self/login')) return null;
  const account=document.querySelector('input#account'), password=document.querySelector('input#password'),
        code=document.querySelector('input#code'), img=document.querySelector('#codeimage');
  const form=account && account.form;
  const submit=form && form.querySelector('button[type=submit],input[type=submit]');
  if (!form || !password || !submit) return null;
  const target=new URL(form.action,location.href);
  if (target.origin!==location.origin || target.pathname.split(';')[0]!=='/Self/login/verify' ||
      form.method.toLowerCase()!=='post') return null;
  if(cmd && cmd.refresh){if(img)img.click();return null;}
  if(cmd) {
    if(window.__bjutAccountLogin)return {sent:false};
    if(!cmd.account || !cmd.password || (code && code.offsetWidth && !cmd.code))return {sent:false};
    window.__bjutAccountLogin=true;
    for(const [el,val] of [[account,cmd.account],[password,cmd.password],[code,cmd.code]]) {
      if(!el)continue;el.value=val;el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));
    }
    submit.click();return {sent:true};
  }
  const required=!!(code && getComputedStyle(code).display!=='none' && code.getClientRects().length);
  let picture='';
  if(required && img && img.complete && img.naturalWidth) {
    if(img.src.startsWith('data:image/'))picture=img.src;
    else {try{let canvas=document.createElement('canvas');canvas.width=img.naturalWidth;canvas.height=img.naturalHeight;
      canvas.getContext('2d').drawImage(img,0,0);picture=canvas.toDataURL('image/png');}catch(e){}}
  }
  return {required,picture};
})

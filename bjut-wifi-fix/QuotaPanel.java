package org.bjutfix;

import android.app.*;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.*;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.Locale;

public final class QuotaPanel {
    static final String HOST="jfself.bjut.edu.cn";
    static final String URL="https://jfself.bjut.edu.cn/Self/dashboard";
    static final String BOOKING="https://jfself.bjut.edu.cn/Self/service/package";
    private final Activity activity;
    private final View root;
    private final WebView page;
    private final ViewGroup parking;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final String dashboardScript,bookingScript,deviceScript;
    private Dialog picker, responseDialog;
    private final SelfLogin loginDialog;
    private final String resultScript;
    private boolean loginRequested=true, awaitingReceipt, attemptedLogin;
    private boolean bookingPending, destroyed, loginNeeded;
    private boolean pageFailed;
    private ConnectivityManager connectivity;
    private ConnectivityManager.NetworkCallback networkWatcher;
    private int generation;
    private long loadedAt;
    private String previousDashboard;
    private boolean dashboardStarted;

    public static View create(Activity a,LayoutInflater inflater,ViewGroup parent) {
        int res=a.getResources().getIdentifier("fragment_center","layout",a.getPackageName());
        View root=inflater.inflate(res,parent,false);
        new QuotaPanel(a,root);return root;
    }
    private int id(String name,String type){return activity.getResources().getIdentifier(name,type,activity.getPackageName());}
    private <T extends View>T v(String name){return root.findViewById(id(name,"id"));}
    private String asset(String name){
        try(InputStream in=activity.getAssets().open(name)){return PortalService.read(in);}
        catch(IOException e){throw new IllegalStateException("Missing page reader",e);}
    }
    private QuotaPanel(Activity a,View original) {
        activity=a;root=original;dashboardScript=asset("dashboard.js");bookingScript=asset("booking.js");deviceScript=asset("online-devices.js");
        fitOriginalRows();
        page=v("webView");
        resultScript=asset("booking-result.js");
        loginDialog=new SelfLogin(a,page,asset("self-login.js"),()->{bookingPending=false;loginRequested=false;});
        parking=(ViewGroup)page.getParent();
        ViewGroup.LayoutParams lp=parking.getLayoutParams();lp.height=1;parking.setLayoutParams(lp);parking.setAlpha(0);
        page.setSaveEnabled(false);page.getSettings().setJavaScriptEnabled(true);page.getSettings().setDomStorageEnabled(true);
        page.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
        page.getSettings().setAllowFileAccess(false);page.getSettings().setAllowContentAccess(false);
        page.getSettings().setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        page.setWebChromeClient(new WebChromeClient(){
            @Override public boolean onJsConfirm(WebView w,String url,String message,JsResult result){
                if(destroyed||!trusted(Uri.parse(url))){result.cancel();return true;}
                new AlertDialog.Builder(activity).setTitle("学校确认").setMessage(message)
                    .setPositiveButton("确定",(d,b)->{result.confirm();if(awaitingReceipt)watchReceipt();})
                    .setNegativeButton("取消",(d,b)->{awaitingReceipt=false;result.cancel();}).setOnCancelListener(d->{awaitingReceipt=false;result.cancel();}).show();return true;
            }
            @Override public boolean onJsAlert(WebView w,String url,String message,JsResult result){
                if(destroyed||!trusted(Uri.parse(url))){result.confirm();return true;}
                awaitingReceipt=false;new AlertDialog.Builder(activity).setTitle("学校提示").setMessage(message)
                    .setPositiveButton("知道了",(d,b)->result.confirm()).setOnCancelListener(d->result.confirm()).show();return true;
            }
        });
        page.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView w,WebResourceRequest r){return !trusted(r.getUrl());}
            @Override public boolean shouldOverrideUrlLoading(WebView w,String url){return !trusted(Uri.parse(url));}
            @Override public WebResourceResponse shouldInterceptRequest(WebView w,WebResourceRequest r){
                Uri u=r.getUrl();
                if(trusted(u)||"data".equals(u.getScheme())||"about".equals(u.getScheme()))return null;
                return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onPageStarted(WebView w,String url,android.graphics.Bitmap b){
                generation++;previousDashboard=null;dashboardStarted=false;pageFailed=false;ui.removeCallbacksAndMessages(null);
            }
            @Override public void onPageFinished(WebView w,String url){
                if(destroyed||!trusted(Uri.parse(url)))return;
                String path=path(url);loadedAt=SystemClock.elapsedRealtime();
                if(path.startsWith("/Self/login")){
                    loginNeeded=true;
                    if(!attemptedLogin && (bookingPending||loginRequested)){
                        attemptedLogin=true;loginRequested=false;empty("正在恢复自服务会话…");loginDialog.open();
                    }else empty("自服务尚未登录 · 点此重试");
                    return;
                }
                loginNeeded=false;attemptedLogin=false;loginDialog.close();
                if(awaitingReceipt){watchReceipt();return;}
                if(path.equals("/Self/dashboard")){
                    if(bookingPending){page.loadUrl(BOOKING);return;}
                    dashboard(generation);return;
                }
                if(path.equals("/Self/service/package") && bookingPending){plans(generation);return;}
                if(bookingPending){bookingPending=false;notice("学校未返回预约页，请稍后刷新。");}
            }
            @Override public void onReceivedError(WebView w,WebResourceRequest r,WebResourceError e){
                if(!destroyed&&r.isForMainFrame()){bookingPending=false;pageFailed=true;empty("加载失败 · 点此重试");}
            }
        });
        v("orderBtn").setOnClickListener(x->{
            if(awaitingReceipt){notice("上次预约仍在核对，请勿重复提交。");return;}
            if(loginNeeded){bookingPending=true;retryLogin();return;}
            if(bookingPending)return;
            bookingPending=true;page.loadUrl(BOOKING);
        });
        v("welcome").setOnClickListener(x->{if(awaitingReceipt)return;bookingPending=false;
            if(loginNeeded){retryLogin();return;}
            loginRequested=true;page.loadUrl(URL);});
        v("deviceTitle").setOnClickListener(x->{if(!awaitingReceipt){bookingPending=false;page.loadUrl(URL);}});
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){}
            public void onViewDetachedFromWindow(View view){destroyed=true;ui.removeCallbacksAndMessages(null);
                if(networkWatcher!=null)connectivity.unregisterNetworkCallback(networkWatcher);
                if(picker!=null)picker.dismiss();if(responseDialog!=null)responseDialog.dismiss();loginDialog.close();page.stopLoading();
                if(page.getParent() instanceof ViewGroup)((ViewGroup)page.getParent()).removeView(page);page.destroy();}
        });
        watchNetwork();
        empty("正在读取学校自服务…");page.loadUrl(URL);
    }
    private void watchNetwork(){
        if(Build.VERSION.SDK_INT<24)return;
        connectivity=(ConnectivityManager)activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        networkWatcher=new ConnectivityManager.NetworkCallback(){
            private Network last=connectivity.getActiveNetwork();
            @Override public void onLost(Network network){if(network.equals(last))last=null;}
            @Override public void onAvailable(Network network){
                if(network.equals(last))return;
                last=network;
                ui.post(()->{
                    if(destroyed || bookingPending || awaitingReceipt || picker!=null || loginNeeded)return;
                    if(pageFailed || path(page.getUrl()).equals("/Self/dashboard"))page.loadUrl(URL);
                });
            }
        };
        connectivity.registerDefaultNetworkCallback(networkWatcher);
    }
    private void retryLogin(){attemptedLogin=false;loginRequested=true;loginDialog.close();page.loadUrl(URL);}
    private void fitOriginalRows(){
        int gap=(int)(8*activity.getResources().getDisplayMetrics().density);
        for(String name:new String[]{"welcome","status","service","leftmoney","totalflow","lefttime","leftflow"}){
            TextView value=v(name);
            FrameLayout box=(FrameLayout)value.getParent();
            ViewGroup row=(ViewGroup)box.getParent();
            ViewGroup.LayoutParams rowParams=row.getLayoutParams();
            row.setMinimumHeight(Math.max(0,rowParams.height));rowParams.height=-2;row.setLayoutParams(rowParams);
            value.setSingleLine(false);value.setPadding(0,gap,0,gap);
            FrameLayout.LayoutParams valueParams=(FrameLayout.LayoutParams)value.getLayoutParams();
            valueParams.width=-1;valueParams.height=-2;valueParams.gravity=Gravity.CENTER_VERTICAL;value.setLayoutParams(valueParams);
            if(row instanceof RelativeLayout && row.getChildAt(0) instanceof TextView){
                TextView label=(TextView)row.getChildAt(0);label.setId(View.generateViewId());
                label.setTextSize(16);label.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                RelativeLayout.LayoutParams left=(RelativeLayout.LayoutParams)label.getLayoutParams();
                left.width=-2;left.height=-2;left.addRule(RelativeLayout.CENTER_VERTICAL);label.setLayoutParams(left);
                RelativeLayout.LayoutParams right=(RelativeLayout.LayoutParams)box.getLayoutParams();
                right.width=-1;right.height=-2;right.setMarginStart(gap);right.addRule(RelativeLayout.END_OF,label.getId());
                right.addRule(RelativeLayout.CENTER_VERTICAL);box.setLayoutParams(right);
                value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);value.setTextSize(16);
            }else{
                ViewGroup.LayoutParams bp=box.getLayoutParams();bp.height=-2;box.setLayoutParams(bp);value.setTextSize(17);
            }
        }
    }
    private static boolean trusted(Uri u){return u!=null && "https".equals(u.getScheme())&&HOST.equalsIgnoreCase(u.getHost())&&u.getUserInfo()==null&&(u.getPort()==443||u.getPort()==-1);}
    private static String path(String url){if(url==null)return "";Uri u=Uri.parse(url);return trusted(u)?u.getPath().replaceFirst(";[^/]*$","").replaceFirst("/$",""):"";}
    private void field(String row,CharSequence text){
        View spinner=v("loading_"+row);if(spinner!=null)spinner.setVisibility(View.GONE);
        TextView t=v(row);t.setVisibility(View.VISIBLE);t.setText(text==null||text.length()==0?"—":text);
    }
    private void empty(String header){
        field("welcome",header);
        for(String row:new String[]{"status","service","leftmoney","totalflow","lefttime","leftflow"})field(row,"—");
        ((TextView)v("deviceTitle")).setText("在线设备");((LinearLayout)v("deviceCardContainer")).removeAllViews();
    }
    private void notice(String text){if(!destroyed)Toast.makeText(activity,text,Toast.LENGTH_LONG).show();}
    private void dashboard(int token){
        if(destroyed||token!=generation)return;
        page.evaluateJavascript(dashboardScript,json->{
            if(destroyed||token!=generation)return;
            JSONObject data=obj(json);
            long elapsed=SystemClock.elapsedRealtime()-loadedAt;
            if(elapsed>=1700 && (data.length()>0 || elapsed>=15000)){
                String cycle=data.optString("cycle");
                field("welcome",cycle.isEmpty()?"点此刷新":cycle+"  ·  点此刷新");
                field("status",data.optString("status"));
                field("service",data.optString("plan"));
                field("leftmoney",data.optString("balance"));
                Usage usage=Usage.parse(data.optString("summary"),Usage.billingDate());
                showUsage(usage);
                if(!dashboardStarted){
                    dashboardStarted=true;
                    CookieManager.getInstance().flush();
                    loadTime(token);
                }
                if(json!=null && json.equals(previousDashboard))QuotaJob.record(activity,usage);
                readDevices(token,elapsed<15000 && (usage.kind==Usage.Kind.UNKNOWN || cycle.isEmpty()
                        || data.optString("plan").isEmpty() || !java.util.Objects.equals(json,previousDashboard)));
            }else if(elapsed<15000){
                ui.postDelayed(()->dashboard(token),650);
            }
            previousDashboard=json;
        });
    }
    private void readDevices(int token,boolean retry){
        page.evaluateJavascript(deviceScript+"(null)",raw->{
            if(destroyed || token!=generation)return;
            JSONArray devices=null;
            try{devices=new JSONArray(raw);}catch(JSONException ignored){}
            fillDevices(devices);
            if(retry || (devices==null && SystemClock.elapsedRealtime()-loadedAt<15000)){
                ui.postDelayed(()->dashboard(token),650);
            }
        });
    }
    private void showUsage(Usage usage){
        String total="—";
        String available=usage.available==null?"—":String.format(Locale.CHINA,"%.0f MB",usage.available);
        String note="";
        switch(usage.kind){
            case PLAN_UNLIMITED:
                total="不限量";available="不限量";note="包月不限量套餐";break;
            case MONTHLY_CAP:
                available="不限量";note="本月网费已达 150 元，本月继续上网不再额外计费";break;
            case UNLIMITED:
                available="不限量";note="学校自服务显示不限量";break;
            case NO_INCLUDED_QUOTA:
                total="0 GB";note="按使用量计费";break;
            case METERED:
                total=String.format(Locale.CHINA,"%.2f GB",(usage.used+usage.available)/1024);break;
            default: break;
        }
        field("totalflow",total);
        String used=usage.used==null?"—":String.format(Locale.CHINA,"%.0f MB",usage.used);
        String display=used+"\n可用 "+available;
        SpannableString usageText=new SpannableString(note.isEmpty()?display:display+"\n"+note);
        if(!note.isEmpty())usageText.setSpan(new RelativeSizeSpan(0.8f),display.length()+1,
                usageText.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        field("leftflow",usageText);
    }
    private static JSONObject obj(String raw){try{return new JSONObject(raw);}catch(Exception e){return new JSONObject();}}
    private void loadTime(int token){
        new Thread(()->{
            String duration=PortalService.usedMinutes(activity);
            ui.post(()->{if(!destroyed&&token==generation)field("lefttime",duration);});
        }).start();
    }
    private void fillDevices(JSONArray devices){
        LinearLayout list=v("deviceCardContainer");list.removeAllViews();
        TextView title=v("deviceTitle");
        if(devices==null){title.setText("在线设备 · 状态待确认");return;}
        title.setText(devices.length()<=3?"在线设备（共"+devices.length()+"台）":"在线设备 · 超出账号上限，请刷新核对");
        for(int i=0;i<devices.length();i++){
            JSONArray ips=devices.optJSONArray(i);if(ips==null||ips.length()==0)continue;
            String v4="",v6="";
            for(int k=0;k<ips.length();k++){
                String ip=ips.optString(k);
                if(ip.contains(":"))v6+=(v6.isEmpty()?"":"\\n")+ip;
                else v4+=(v4.isEmpty()?"":"\\n")+ip;
            }
            View card=activity.getLayoutInflater().inflate(id("item_device_card","layout"),list,false);
            TextView first=card.findViewById(id("ipv4","id"));first.setText(v4.isEmpty()?v6:v4);
            card.findViewById(id("ipv6Layout","id")).setVisibility(!v4.isEmpty()&&!v6.isEmpty()?View.VISIBLE:View.GONE);
            ((TextView)card.findViewById(id("ipv6","id"))).setText(v6);
            View action=card.findViewById(id("btnOffline","id"));
            if(action instanceof TextView)((TextView)action).setText("下线");
            action.setOnClickListener(x->{
                String[] addresses=new String[ips.length()];for(int k=0;k<addresses.length;k++)addresses[k]=ips.optString(k);
                if(addresses.length==1)confirmOffline(addresses[0]);
                else new AlertDialog.Builder(activity).setTitle("选择要下线的连接").setItems(addresses,(d,k)->confirmOffline(addresses[k])).show();
            });
            list.addView(card);
        }
    }
    private void confirmOffline(String ip){
        new AlertDialog.Builder(activity).setTitle("下线这条连接？").setMessage(ip)
            .setNegativeButton("取消",null).setPositiveButton("下线",(d,w)->deviceAction(ip)).show();
    }
    private void plans(int token){
        if(destroyed||token!=generation||!bookingPending)return;
        page.evaluateJavascript(bookingScript+"(null)",raw->{
            if(destroyed||generation!=token||!bookingPending)return;
            JSONObject data=obj(raw);JSONArray plans=data.optJSONArray("options");
            if(plans!=null&&plans.length()>0){bookingPending=false;selectPlan(plans,data.optString("effective"));return;}
            if(SystemClock.elapsedRealtime()-loadedAt<10000){ui.postDelayed(()->plans(token),500);return;}
            bookingPending=false;notice("未读取到可预约套餐。请确认自服务登录状态后重试。");
        });
    }
    private void selectPlan(JSONArray items,String effective){
        View content=activity.getLayoutInflater().inflate(id("dialog_order","layout"),null);
        Spinner spinner=content.findViewById(id("spinner","id"));
        TextView details=content.findViewById(id("des_text","id"));
        String[] names=new String[items.length()];
        for(int i=0;i<names.length;i++)names[i]=items.optJSONObject(i).optString("name");
        ArrayAdapter<String> adapter=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_item,names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);spinner.setAdapter(adapter);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> p){}
            public void onItemSelected(AdapterView<?> p,View v,int i,long id){details.setText(items.optJSONObject(i).optString("description")+
                (effective.isEmpty()?"":"\n预计生效："+effective));}
        });
        AlertDialog d=new AlertDialog.Builder(activity).setTitle("预约套餐").setView(content).setNegativeButton("取消",null)
            .setPositiveButton("下一步",(dlg,w)->{
                JSONObject chosen=items.optJSONObject(spinner.getSelectedItemPosition());
                new AlertDialog.Builder(activity).setTitle("确认预约 "+chosen.optString("name")+"？")
                  .setMessage(chosen.optString("description")+(effective.isEmpty()?"":"\n预计生效："+effective))
                  .setNegativeButton("取消",null).setPositiveButton("继续办理",(a,b)->handOff(chosen,effective)).show();
            }).create();
        picker=d;d.setOnDismissListener(x->{picker=null;});d.show();
    }
    private void handOff(JSONObject chosen,String effective){
        if(!path(page.getUrl()).equals("/Self/service/package")){Toast.makeText(activity,"预约页已变化，请重新选择。",Toast.LENGTH_SHORT).show();return;}
        JSONObject selection=new JSONObject();
        try{selection.put("name",chosen.getString("name"));selection.put("description",chosen.getString("description"));selection.put("effective",effective);}catch(JSONException e){return;}
        awaitingReceipt=true;
        page.evaluateJavascript(bookingScript+"("+selection.toString()+")",raw->{
            if(destroyed)return;
            if(!obj(raw).optBoolean("opened")){awaitingReceipt=false;notice("学校的套餐信息已变化，请重新选择。");return;}
            watchReceipt();
        });
    }
    private void watchReceipt(){if(awaitingReceipt)pollReceipt(SystemClock.elapsedRealtime()+12000);}
    private void pollReceipt(long until){
        if(destroyed||!awaitingReceipt||responseDialog!=null)return;
        page.evaluateJavascript(resultScript+"(null)",raw->{
            if(destroyed||!awaitingReceipt||responseDialog!=null)return;
            JSONObject result=obj(raw);String msg=result.optString("text");
            if(msg.isEmpty()){
                if(SystemClock.elapsedRealtime()<until)ui.postDelayed(()->pollReceipt(until),450);
                else{awaitingReceipt=false;receipt("尚未收到学校明确回执。请先查看预约日志，再决定是否重试。");}
                return;
            }
            if(!result.optBoolean("canConfirm")||msg.contains("成功")||msg.contains("失败")){
                awaitingReceipt=false;receipt(msg);return;
            }
            AlertDialog confirm=new AlertDialog.Builder(activity).setTitle("学校预约确认").setMessage(msg)
                .setPositiveButton("确认",(d,w)->answer(msg,true)).setNegativeButton("取消",(d,w)->answer(msg,false))
                .setOnCancelListener(d->answer(msg,false)).create();
            responseDialog=confirm;confirm.setOnDismissListener(d->responseDialog=null);confirm.show();
        });
    }
    private void answer(String text,boolean ok){
        if(!ok)awaitingReceipt=false;
        JSONObject a=new JSONObject();try{a.put("text",text).put("ok",ok);}catch(JSONException e){return;}
        page.evaluateJavascript(resultScript+"("+a+")",raw->{if(ok && !destroyed){
            if(obj(raw).optBoolean("acted"))ui.postDelayed(this::watchReceipt,500);
            else {awaitingReceipt=false;notice("学校确认信息已变化，请核对预约日志。");}}});
    }
    private void receipt(String msg){
        if(!destroyed)new AlertDialog.Builder(activity).setTitle("预约结果").setMessage(msg).setPositiveButton("知道了",null).show();
    }
    private void deviceAction(String ip){
        if(!path(page.getUrl()).equals("/Self/dashboard")){notice("请先刷新在线设备。");return;}
        page.evaluateJavascript(deviceScript+"("+JSONObject.quote(ip)+")",r->{if(!"true".equals(r))notice("在线记录已变化，请刷新后再试。");});
    }
}

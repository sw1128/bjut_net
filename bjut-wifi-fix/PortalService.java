package org.bjutfix;

import android.app.Service;
import android.view.View;
import android.view.ViewGroup;
import android.content.Context;
import android.content.Intent;
import android.net.*;
import android.os.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;

import java.util.concurrent.*;
import java.util.regex.Pattern;

public final class PortalService extends Service {
    private static final String CAMPUS = "https://wlgn.bjut.edu.cn/";
    private static final String DORM = "http://10.21.221.98:801/";
    private static final Pattern ONLINE = Pattern.compile("page\\.run\\(\\s*1\\s*\\)");
    private static final Pattern LOGIN = Pattern.compile("page\\.run\\(\\s*\\)");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback watcher;
    private Network wifi;
    private TextView status;
    private LinearLayout layout;
    private WebView web;
    private String account, password, formScript;
    private boolean stopped, submitted, inspecting, complete;
    private long deadline;

    static PortalService active;
    private ResultReceiver receiver;
    PortalActivity foreground;
    private boolean manualRequested;
    @Override public IBinder onBind(Intent intent) { return null; }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if(intent==null) {stopSelf();return START_NOT_STICKY;}
        receiver=intent.getParcelableExtra("receiver");
        if(active==this) {
            if(manualRequested)showManual("请完成学校要求的操作。");
            return START_NOT_STICKY;
        }
        active=this;
        layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        status.setPadding(pad, pad, pad, pad);
        status.setTextSize(17);
        layout.addView(status);
        account=intent.getStringExtra("account"); password=intent.getStringExtra("password");
        intent.removeExtra("account");intent.removeExtra("password");
        try (InputStream in = getAssets().open("portal-form.js")) {
            formScript = read(in);
        } catch (IOException ex) { end("缺少认证表单组件。"); return START_NOT_STICKY; }
        cm = (ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        message("正在查找已连接的 Wi-Fi…");
        watcher = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network net) { ui.post(() -> select(net)); }
            @Override public void onLost(Network net) { ui.post(() -> {
                if (!stopped && net.equals(wifi)) {
                    end("Wi-Fi 已断开。重新连接后再试。");
                }
            }); }
        };
        NetworkRequest request = new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        cm.registerNetworkCallback(request, watcher);
        ui.postDelayed(() -> { if (!stopped && wifi == null) end("没有找到可用的 Wi-Fi，请先连接校园无线网络。"); }, 4500);
        ui.postDelayed(() -> {if(!stopped)end("本次认证已超时，请重新点击。");}, 180000);
        return START_NOT_STICKY;
    }

    private void select(Network net) {
        if (stopped || wifi != null) return;
        if (!cm.bindProcessToNetwork(net)) { end("无法使用这条 Wi-Fi 连接。"); return; }
        wifi = net;
        message("正在通过 Wi-Fi 识别学校门户…");
        io.execute(() -> {
            String hint = redirectHost(net);
            if ("10.21.221.98".equals(hint)) { ui.post(this::dorm); return; }
            String page = campusPage(net);
            if (online(page)) { ui.post(() -> finishSuccess("BJUT Wi-Fi 已认证")); return; }
            if (login(page)) {
                if ("wlgn.bjut.edu.cn".equals(hint) || "10.21.251.3".equals(hint) || !dormReachable(net)) {
                    ui.post(this::campus); return;
                }
                ui.post(() -> choose(true)); return;
            }
            ui.post(() -> choose(false));
        });
    }

    private static HttpURLConnection connection(Network net, URL url) throws IOException {
        HttpURLConnection c = (HttpURLConnection)net.openConnection(url, java.net.Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        c.setConnectTimeout(3500);
        c.setReadTimeout(5000);
        return c;
    }

    private static String redirectHost(Network net) {
        HttpURLConnection c = null;
        try {
            c = connection(net, new URL("http://connectivitycheck.gstatic.com/generate_204"));
            c.setConnectTimeout(1600); c.setReadTimeout(1600);
            int code = c.getResponseCode();
            String loc = c.getHeaderField("Location");
            if (code >= 300 && code < 400 && loc != null) return new URL(loc).getHost();
        } catch (IOException ignored) { } finally { if (c != null) c.disconnect(); }
        return "";
    }

    private static boolean dormReachable(Network net) {
        HttpURLConnection c = null;
        try {
            c = connection(net, new URL(DORM));
            c.setConnectTimeout(1400); c.setReadTimeout(1400);
            return c.getResponseCode() > 0;
        } catch (IOException ignored) { return false; } finally { if (c != null) c.disconnect(); }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096]; int n;
        while ((n = in.read(buffer)) >= 0) {
            if (out.size()+n > 256*1024) throw new IOException("Page too large");
            out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }

    private static String campusPage(Network net) {
        HttpURLConnection c = null;
        try {
            c = connection(net, new URL(CAMPUS));
            if (c.getResponseCode() != 200) return "";
            try (InputStream in = c.getInputStream()) { return read(in); }
        } catch (IOException ignored) { return ""; } finally { if (c != null) c.disconnect(); }
    }
    private static boolean online(String page) { return page.contains("a41.js") && ONLINE.matcher(page).find(); }
    private static boolean login(String page) { return page.contains("a41.js") && LOGIN.matcher(page).find(); }
    static String usedMinutes(Context context) {
        ConnectivityManager cm=(ConnectivityManager)context.getSystemService(CONNECTIVITY_SERVICE);
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            if(caps==null||!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))continue;
            String page=campusPage(n);
            java.util.regex.Matcher m=Pattern.compile("\\btime\\s*=\\s*'\\s*(\\d+)").matcher(page);
            if(online(page)&&m.find())return m.group(1)+" 分钟";
        }
        return "—";
    }
    private void message(String text) { status.setText(text); }
    private void report(int code,String text){
        if(receiver!=null){Bundle b=new Bundle();b.putString("text",text);receiver.send(code,b);}
    }
    private void end(String text) {
        if(stopped || complete)return;
        complete=true;report(1,text);
        if(foreground!=null)foreground.finish();
        stopSelf();
    }
    private void finishSuccess(String text) { end(text); }
    private void showManual(String text) {
        if(stopped || complete)return;
        message(text);manualRequested=true;
        if(foreground==null)report(2,text);
    }
    void attach(PortalActivity activity) {
        foreground=activity;
        ViewGroup parent=(ViewGroup)layout.getParent();
        if(parent!=null)parent.removeView(layout);
        activity.setContentView(layout);
    }
    private void choose(boolean both) {
        if (stopped) return;
        showManual(both ? "检测到两个门户，请选择当前连接的 Wi-Fi。" : "未识别到无线统一门户。请选择当前连接的网络。");
        button("BJUT Wi-Fi", this::campus);
        button("宿舍 Wi-Fi", this::dorm);
    }
    private void button(String label, Runnable action) {
        Button b = new Button(this); b.setText(label); layout.addView(b);
        b.setOnClickListener(v -> { while (layout.getChildCount()>1) layout.removeViewAt(1); action.run(); });
    }
    private boolean hasCredentials() { return account != null && !account.trim().isEmpty() && password != null && !password.isEmpty(); }

    private void dorm() {
        if (stopped) return;
        if (!hasCredentials()) { end("请在助手首页填写学号和密码。"); return; }
        final Network net = wifi;
        message("正在通过宿舍 Wi-Fi 认证…");
        io.execute(() -> {
            HttpURLConnection c = null;
            String result;
            boolean accepted = false;
            try {
                String query = "eportal/portal/login?callback=dr1003&login_method=1&user_account="
                    + URLEncoder.encode(account + "@campus","UTF-8") + "&user_password=" + URLEncoder.encode(password,"UTF-8");
                c = connection(net, new URL(DORM+query));
                if (c.getResponseCode() != 200) throw new IOException();
                String body;
                try (InputStream in = c.getInputStream()) { body = read(in); }
                int open=body.indexOf('('), close=body.lastIndexOf(')');
                JSONObject response = new JSONObject(body.substring(open+1,close));
                String msg = response.optString("msg");
                accepted = response.optInt("result",0)==1 || msg.contains("认证成功") || msg.contains("已经在线");
                result = accepted ? "宿舍 Wi-Fi 已认证" : "宿舍网关未接受登录，请检查账号或打开学校登录页。";
            } catch (Exception ex) { result="无法确认宿舍认证结果，请检查当前 Wi-Fi 后重试。"; }
            finally { if(c!=null)c.disconnect(); }
            final String text = result;
            final boolean success = accepted;
            ui.post(() -> {
                if (success) finishSuccess(text);
                else end(text);
            });
        });
    }

    private static boolean allowed(Uri u) {
        return u != null && "https".equals(u.getScheme()) && "wlgn.bjut.edu.cn".equalsIgnoreCase(u.getHost())
            && u.getUserInfo()==null && (u.getPort()==-1 || u.getPort()==443 || u.getPort()==802);
    }
    private void campus() {
        if (stopped) return;
        message("正在通过 Wi-Fi 打开无线统一身份认证…");
        if (Build.VERSION.SDK_INT >= 28 && !webInitialized) {
            WebView.setDataDirectorySuffix("campus_auth");
            webInitialized = true;
        }
        web = new WebView(this);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setSaveEnabled(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return !allowed(r.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView w, String u) { return !allowed(Uri.parse(u)); }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                Uri uri=r.getUrl();
                if (allowed(uri) || "data".equals(uri.getScheme()) || "about".equals(uri.getScheme())) return null;
                return new WebResourceResponse("text/plain","UTF-8",new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onReceivedError(WebView w, WebResourceRequest r, WebResourceError e) {
                if (!stopped && r.isForMainFrame()) message("无线门户加载失败，请检查 Wi-Fi 后重试。");
            }
        });
        layout.addView(web, new LinearLayout.LayoutParams(-1,0,1));
        int width=getResources().getDisplayMetrics().widthPixels;
        int height=getResources().getDisplayMetrics().heightPixels;
        layout.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        layout.layout(0,0,width,height);
        web.onResume();
        web.loadUrl(CAMPUS);
        deadline = SystemClock.elapsedRealtime()+30000;
        ui.postDelayed(this::inspect,400);
    }
    private static boolean webInitialized;
    private void inspect() {
        if (stopped || submitted || complete || inspecting || web==null) return;
        if (SystemClock.elapsedRealtime()>deadline) {
            showManual("未找到可自动提交的学校表单，可在下方核对门户提示。"); return;
        }
        inspecting=true;
        web.evaluateJavascript(formScript+"(null)", value -> {
            inspecting=false;
            if(stopped || complete) return;
            if ("\"manual\"".equals(value)) { showManual("学校要求额外确认，请在下方完成。"); deadline=SystemClock.elapsedRealtime()+120000; ui.postDelayed(this::verify,2000); return; }
            if (!"\"ready\"".equals(value)) { ui.postDelayed(this::inspect,350); return; }
            if (!hasCredentials()) { end("已识别学校登录表单，请在助手首页填写学号和密码。"); return; }
            submitted=true;
            String args = new JSONArray().put(account.trim()).put(password).toString()
                .replace(String.valueOf((char)0x2028),"\\u2028").replace(String.valueOf((char)0x2029),"\\u2029");
            web.evaluateJavascript(formScript+"("+args+")", result -> {
                if (stopped) return;
                if (!"\"submitted\"".equals(result)) { showManual("表单已变化，请在下方核对后继续。"); return; }
                message("已提交一次，正在通过 Wi-Fi 核实登录状态…");
                deadline=SystemClock.elapsedRealtime()+18000;
                ui.postDelayed(this::verify,1100);
            });
        });
    }
    private void verify() {
        if (stopped || complete) return;
        final Network net=wifi;
        io.execute(() -> {
            boolean ok=online(campusPage(net));
            ui.post(() -> {
                if (stopped) return;
                if (ok) { finishSuccess("BJUT Wi-Fi 认证成功"); return; }
                if (SystemClock.elapsedRealtime()>=deadline) { showManual("尚未确认登录成功，请查看下方学校提示。"); return; }
                ui.postDelayed(this::verify,1500);
            });
        });
    }
    private void stopWork() {
        stopped=true;
        ui.removeCallbacksAndMessages(null);
        if(web!=null) { layout.removeView(web); web.stopLoading(); web.destroy(); web=null; }
        io.shutdownNow();
    }
    @Override public void onDestroy() {
        active=null; stopWork();
        if(foreground!=null && !foreground.isFinishing())foreground.finish();
        if (cm!=null && watcher!=null) cm.unregisterNetworkCallback(watcher);
        if (cm!=null && wifi!=null && wifi.equals(cm.getBoundNetworkForProcess())) cm.bindProcessToNetwork(null);
        super.onDestroy();
    }
}

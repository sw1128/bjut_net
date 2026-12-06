package org.bjutfix;

import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.text.Html;
import android.view.View;
import android.webkit.CookieManager;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class QuotaJob extends JobService {
    private static final int JOB=81027, NOTICE=81028;
    private static final String CHANNEL="bjut_quota_v1";
    private final AtomicInteger generation=new AtomicInteger();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("trafficMonitor",MODE_PRIVATE);}
    private static int threshold(Context c) {
        try {int n=Integer.parseInt(prefs(c).getString("warningPercentage","80"));return n>=1 && n<=100?n:80;}
        catch(NumberFormatException e){return 80;}
    }
    public static void schedule(Context c){
        JobScheduler jobs=(JobScheduler)c.getSystemService(JOB_SCHEDULER_SERVICE);
        if(!prefs(c).getBoolean("openNotification",false)){jobs.cancel(JOB);return;}
        for(JobInfo job:jobs.getAllPendingJobs())if(job.getId()==JOB)return;
        jobs.schedule(new JobInfo.Builder(JOB,new ComponentName(c,QuotaJob.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(3600000L).build());
    }
    public static void settings(Activity a){
        final EditText input=new EditText(a);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine();input.setText(String.valueOf(threshold(a)));
        LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        int p=(int)(20*a.getResources().getDisplayMetrics().density); box.setPadding(p,0,p,0);box.addView(input);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle("流量提醒").setMessage("已用比例达到指定百分比时提醒。登录学校自服务后，后台约每小时检查一次。")
            .setView(box).setPositiveButton("开启",null).setNegativeButton("取消",null)
            .setNeutralButton("关闭提醒",(d,w)->{prefs(a).edit().putBoolean("openNotification",false).remove("warningLatch").apply();schedule(a);}).create();
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            int n;try{n=Integer.parseInt(input.getText().toString().trim());}catch(NumberFormatException ex){n=0;}
            if(n<1||n>100){input.setError("请输入 1 到 100");return;}
            prefs(a).edit().putString("warningPercentage",String.valueOf(n)).putBoolean("openNotification",true).remove("warningLatch").apply();
            schedule(a);
            if(Build.VERSION.SDK_INT>=33 && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
                a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},381);
            dialog.dismiss();
        });
    }
    static synchronized void record(Context c,Usage u){
        if(!prefs(c).getBoolean("openNotification",false))return;
        if(u.kind!=Usage.Kind.METERED)return;
        int limit=threshold(c);
        if(u.percent()<limit){prefs(c).edit().remove("warningLatch").apply();return;}
        String period=new java.text.SimpleDateFormat("yyyy-MM",Locale.US).format(new java.util.Date())+"-"+limit;
        if(period.equals(prefs(c).getString("warningLatch","")))return;
        NotificationManager nm=(NotificationManager)c.getSystemService(NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=24&&!nm.areNotificationsEnabled())return;
        Notification.Builder b;
        if(Build.VERSION.SDK_INT>=26){
            nm.createNotificationChannel(new NotificationChannel(CHANNEL,"校园网流量提醒",NotificationManager.IMPORTANCE_DEFAULT));
            if(nm.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)return;
            b=new Notification.Builder(c,CHANNEL);
        }else b=new Notification.Builder(c);
        Intent launch=c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if(launch!=null)b.setContentIntent(PendingIntent.getActivity(c,JOB,launch,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        b.setSmallIcon(android.R.drawable.stat_notify_more).setAutoCancel(true).setContentTitle("校园网流量提醒")
            .setContentText(String.format(Locale.CHINA,"已用 %.1f%%，可用 %.0f MB",u.percent(),u.available));
        try{nm.notify(NOTICE,b.build());prefs(c).edit().putString("warningLatch",period).apply();}catch(SecurityException ignored){}
    }
    private Network wifi(){
        ConnectivityManager cm=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        for(Network n:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(n);
            if(caps!=null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))return n;
        }
        return null;
    }
    private Usage fetch(Network net,String cookie) throws IOException {
        HttpURLConnection c=(HttpURLConnection)net.openConnection(new URL(QuotaPanel.URL),java.net.Proxy.NO_PROXY);
        try {
            c.setInstanceFollowRedirects(false);c.setUseCaches(false);c.setConnectTimeout(5000);c.setReadTimeout(6000);
            c.setRequestProperty("Cookie",cookie);
            if(c.getResponseCode()!=200)return null;
            try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int r;
                while((r=in.read(buf))!=-1){if(out.size()+r>1024*1024)return null;out.write(buf,0,r);}
                String html=out.toString("UTF-8").replaceAll("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>"," ");
                return Usage.parse(Html.fromHtml(html).toString(),Usage.billingDate());
            }
        }finally{c.disconnect();}
    }
    @Override public boolean onStartJob(JobParameters params){
        if(!prefs(this).getBoolean("openNotification",false))return false;
        Network net=wifi(); if(net==null)return false;
        String cookie=CookieManager.getInstance().getCookie(QuotaPanel.URL);if(cookie==null||cookie.isEmpty())return false;
        final int id=generation.incrementAndGet();
        io.execute(()->{
            Usage result=null;
            try{result=fetch(net,cookie);}catch(Exception ignored){}
            final Usage u=result;
            main.post(()->{if(generation.get()!=id)return;if(u!=null)record(this,u);jobFinished(params,false);});
        });
        return true;
    }
    @Override public boolean onStopJob(JobParameters params){generation.incrementAndGet();return false;}
    @Override public void onDestroy(){generation.incrementAndGet();io.shutdownNow();super.onDestroy();}
}

package org.bjutfix;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.*;
import android.widget.Toast;
import java.lang.ref.WeakReference;

public final class PortalActivity extends Activity {
    public static void launch(Context context,String account,String password) {
        Activity main=(Activity)context;
        final WeakReference<Activity> caller=new WeakReference<>(main);
        Intent intent=new Intent(main,PortalService.class);
        intent.putExtra("account",account);
        intent.putExtra("password",password);
        intent.putExtra("receiver",new ResultReceiver(new Handler(Looper.getMainLooper())){
            @Override protected void onReceiveResult(int code,Bundle data) {
                Activity a=caller.get();
                if(a==null || a.isFinishing() || a.isDestroyed())return;
                if(code==2 && a.hasWindowFocus()) {
                    a.startActivity(new Intent(a,PortalActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
                } else {
                    Toast.makeText(a,data.getString("text"),Toast.LENGTH_SHORT).show();
                }
            }
        });
        try{main.startService(intent);}catch(IllegalStateException ex){Toast.makeText(main,"请回到助手主页后重新点击认证。",Toast.LENGTH_SHORT).show();}
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        if(PortalService.active==null){finish();return;}
        PortalService.active.attach(this);
    }
    @Override public void onDestroy(){
        PortalService service=PortalService.active;
        if(service!=null && service.foreground==this){
            service.foreground=null;
            if(isFinishing())service.stopSelf();
        }
        super.onDestroy();
    }
}

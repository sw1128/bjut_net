package org.bjutfix;

import android.app.*;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
import android.util.Base64;
import android.webkit.WebView;
import android.widget.*;
import org.json.*;

final class SelfLogin {
    private final Activity activity;
    private final WebView page;
    private final String script;
    private final Runnable canceled;
    private AlertDialog dialog;
    private boolean checking;
    private int seq;
    SelfLogin(Activity activity,WebView page,String script,Runnable canceled){
        this.activity=activity;this.page=page;this.script=script;this.canceled=canceled;
    }
    void open(){
        if(checking||dialog!=null || activity.isFinishing())return;
        checking=true;int token=++seq;
        readForm(token,0);
    }
    private boolean current(int token){
        String url=page.getUrl();return token==seq&&!activity.isFinishing()&&url!=null&&url.startsWith("https://jfself.bjut.edu.cn/Self/login");
    }
    private void readForm(int token,int tries){
        page.evaluateJavascript(script+"(null)",raw->{
            if(!current(token)){if(token==seq)checking=false;return;}
            JSONObject fields;
            try{fields=new JSONObject(raw);}catch(Exception e){fields=null;}
            if(fields==null || (fields.optBoolean("required")&&fields.optString("picture").isEmpty())){
                if(tries<12){page.postDelayed(()->readForm(token,tries+1),250);return;}
                checking=false;Toast.makeText(activity,"学校登录表单暂未就绪，请点标题重试。",0).show();return;
            }
            SharedPreferences prefs=activity.getSharedPreferences("user",Context.MODE_PRIVATE);
            String account=prefs.getString("username","").trim(),password=prefs.getString("password","");
            boolean saved=!account.isEmpty()&&!password.isEmpty(),required=fields.optBoolean("required");
            if(saved&&!required){
                submit(account,password,"",token);return;
            }
            checking=false;
            showFields(account,password,saved,required,fields.optString("picture"),token);
        });
    }
    private void showFields(String user,String pass,boolean saved,boolean required,String data,int token){
        LinearLayout box=new LinearLayout(activity);box.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*activity.getResources().getDisplayMetrics().density);
        box.setPadding(pad,0,pad,0);
        EditText account=saved?null:input(box,"学号",1,user);
        EditText password=saved?null:input(box,"密码",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,pass);
        EditText code=new EditText(activity);
        if(required){
            ImageView image=new ImageView(activity);box.addView(image,new LinearLayout.LayoutParams(-1,pad*3));
            image.setAdjustViewBounds(true);image.setContentDescription("学校验证码，点击可更换");
            picture(image,data);code.setSingleLine();code.setHint("输入图中验证码");box.addView(code);
            image.setOnClickListener(v->{code.setText("");page.evaluateJavascript(script+"({refresh:true})",ignored->image.postDelayed(()->page.evaluateJavascript(script+"(null)",res->{
                try{picture(image,new JSONObject(res).optString("picture"));}catch(Exception ex){}
            }),500));});
        }
        AlertDialog d=new AlertDialog.Builder(activity).setTitle(saved?"学校要求验证码":"登录学校自服务").setView(box)
            .setPositiveButton("继续",null).setNegativeButton("取消",(a,b)->canceled.run()).create();
        dialog=d;d.setOnCancelListener(x->canceled.run());d.setOnDismissListener(x->dialog=null);
        d.show();
        d.getButton(-1).setOnClickListener(v->{
            String u=saved?user:account.getText().toString().trim(),p=saved?pass:password.getText().toString();
            if(u.isEmpty()){account.setError("请输入学号");return;}
            if(p.isEmpty()){password.setError("请输入密码");return;}
            if(required&&code.length()==0){code.setError("请输入验证码");return;}
            if(!saved)activity.getSharedPreferences("user",Context.MODE_PRIVATE).edit().putString("username",u).putString("password",p).apply();
            d.getButton(-1).setEnabled(false);
            submit(u,p,code.getText().toString().trim(),token);
        });
    }
    private void submit(String u,String p,String code,int token){
        if(!current(token)){close();return;}
        JSONObject data=new JSONObject();
        try{data.put("account",u).put("password",p).put("code",code);}catch(JSONException ex){return;}
        page.evaluateJavascript(script+"("+data.toString()+")",res->{
            if(token!=seq)return;
            checking=false;if(dialog!=null)dialog.dismiss();
            if(res==null || !res.contains("\"sent\":true")){canceled.run();Toast.makeText(activity,"学校表单已变化，请刷新重试。",0).show();}
        });
    }
    private EditText input(LinearLayout box,String hint,int type,String value){
        EditText e=new EditText(activity);e.setSingleLine();e.setInputType(type);e.setHint(hint);e.setText(value);box.addView(e);return e;
    }
    private void picture(ImageView view,String uri){
        if(!uri.startsWith("data:image/")||uri.length()>200000)return;
        try{byte[] bytes=Base64.decode(uri.substring(uri.indexOf(',')+1),Base64.DEFAULT);
            Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(b!=null)view.setImageBitmap(b);}catch(Exception ignored){}
    }
    void close(){seq++;checking=false;if(dialog!=null)dialog.dismiss();}
}

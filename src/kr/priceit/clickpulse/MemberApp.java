package kr.priceit.clickpulse;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.*;
import java.util.concurrent.*;

public final class MemberApp extends Application {
    final Handler main=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newSingleThreadExecutor();
    volatile String message="";
    volatile boolean signing, welcome, limit;
    Runnable change;
    ChatGptAuth auth;
    Vault key, tasks;
    SharedPreferences prefs;

    @Override public void onCreate() {
        super.onCreate();
        prefs=getSharedPreferences("settings",MODE_PRIVATE);
        auth=new ChatGptAuth(new Vault(this,"login"),new Wire());
        key=new Vault(this,"memberKey");
        tasks=new Vault(this,"tasks");
    }
    void update(String value) {
        main.post(()->{
            message=value;
            if (change!=null) change.run();
        });
    }
    void failed(Exception e) {
        if (e instanceof Failure && ((Failure)e).reason==Failure.Reason.LIMIT) limit=true;
        update(Failure.message(e));
    }
    ResponsesBrain brain() throws Exception {
        String personal=key.read().optString("value","");
        if (personal.isEmpty() && !auth.signedIn()) throw new Failure(Failure.Reason.LOGIN);
        return new ResponsesBrain(auth,personal.isEmpty()?null:personal,prefs.getString("model",""));
    }
    void clearLocal() throws Exception {
        PhoneService.stop();
        prefs.edit().remove("allowed").remove("target").remove("model").remove("consent").apply();
        tasks.clear();
        key.clear();
        welcome=limit=false;
    }
}

package kr.priceit.clickpulse;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.IBinder;

public final class LoginService extends Service {
    private MemberApp app;
    private boolean active;
    private static final String CHANNEL="login";
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (active) return START_NOT_STICKY;
        app=(MemberApp)getApplication();
        active=true;
        app.signing=true;
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"ChatGPT 로그인",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.pulse)
                .setContentTitle("ChatGPT 로그인 중").setContentText("브라우저에서 끝낸 뒤 여기를 눌러 돌아오세요.")
                .setContentIntent(open).setOngoing(true).build());
        boolean another=i!=null && i.getBooleanExtra("another",false);
        app.io.execute(()->{
            String status;
            try {
                app.auth.signIn(url->{
                    Intent browser=new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_NO_HISTORY);
                    if (!app.signing) throw new Failure(Failure.Reason.CANCEL);
                    startActivity(browser);
                },another,115000);
                app.prefs.edit().remove("model").apply();
                app.welcome=!app.prefs.getBoolean("welcomed",false);
                status="ChatGPT에 연결됐어요.";
            } catch (Exception e) { status=Failure.message(e); }
            String result=status;
            app.main.post(()->{
                active=false;
                app.signing=false;
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
                app.update(result);
            });
        });
        return START_NOT_STICKY;
    }
    @Override public void onTimeout(int id) { stopSelf(); }
    @Override public void onDestroy() {
        if (active) { app.signing=false; app.auth.cancel(); }
        super.onDestroy();
    }
}

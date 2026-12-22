package kr.priceit.clickpulse;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.concurrent.*;

public final class PhoneService extends AccessibilityService {
    static volatile PhoneService live;
    private volatile AgentRun current;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout hud;
    private TextView label;
    private Button action;
    private MemberApp app;
    @Override public void onServiceConnected() {
        app=(MemberApp)getApplication();
        live=this;
        app.update(app.message.isEmpty() && app.prefs.getBoolean("consent",false)?"화면 조작이 연결됐어요.":app.message);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        // No passive collection. Abort on a foreground app switch during an active step.
        AgentRun run=current;
        if (run!=null && run.entered && e.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && e.getPackageName()!=null && !run.pkg.contentEquals(e.getPackageName())
                && !getPackageName().contentEquals(e.getPackageName()) && !floating(run,e.getPackageName())) run.stopped=true;
    }
    /**
     * The keyboard, a new-message pop-up and the notification shade open windows of their own. None of them is an app
     * switch, and every read, tap and entry checks again that the selected app is in front.
     */
    private boolean floating(AgentRun run,CharSequence name) {
        String id=android.provider.Settings.Secure.getString(getContentResolver(),android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
        if (id!=null && id.startsWith(name+"/") || "com.android.systemui".contentEquals(name)) return true;
        AccessibilityNodeInfo front=getRootInActiveWindow();
        return front!=null && run.pkg.contentEquals(AgentScreen.clean(front.getPackageName()));
    }
    @Override public void onInterrupt() { cancel(); }
    @Override public void onDestroy() {
        if (live==this) live=null;
        cancel();
        worker.shutdownNow();
        super.onDestroy();
    }
    static void stop() { if (live!=null) live.cancel(); }
    boolean busy() { return current!=null; }
    private void cancel() {
        AgentRun run=current;
        if (run!=null) {
            run.stopped=true;
            current=null;
            app.update(Failure.Reason.STOP.message);
        }
        dismiss();
    }
    void dismiss() {
        if (hud!=null) {
            getSystemService(WindowManager.class).removeViewImmediate(hud);
            hud=null;
        }
    }
    private int dp(int n) { return (int)(getResources().getDisplayMetrics().density*n+0.5); }
    private void show() throws Failure {
        dismiss();
        hud=new LinearLayout(this);
        hud.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xFF15352F); bg.setCornerRadius(dp(24));
        hud.setBackground(bg);
        hud.setElevation(dp(6));
        hud.setPadding(dp(18),dp(4),dp(6),dp(4));
        label=new TextView(this);
        label.setText("요청 확인 중");
        label.setTextSize(14); label.setTextColor(Color.WHITE); label.setMaxWidth(dp(213));
        hud.addView(label);
        action=new Button(this);
        action.setBackgroundColor(Color.TRANSPARENT);
        action.setTextColor(0xFFACF7CC); action.setText("중단");
        action.setOnClickListener(v->cancel());
        hud.addView(action);
        WindowManager.LayoutParams lp=new WindowManager.LayoutParams(-2,-2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
        lp.y=dp(40);
        lp.flags|=WindowManager.LayoutParams.FLAG_SECURE;
        try { getSystemService(WindowManager.class).addView(hud,lp); }
        catch (WindowManager.BadTokenException e) {
            // An app update while the service connects can leave it half connected. Forget the view so the next try can work.
            hud=null;
            throw new Failure(Failure.Reason.ACCESS);
        }
    }
    void status(AgentRun run,String value) {
        app.main.post(()->{ if (current==run && hud!=null) label.setText(value); });
    }
    void start(String pkg,String goal) throws Exception {
        if (current!=null) return;
        AgentRun run=new AgentRun(this,pkg,goal);
        show();
        current=run;
        worker.execute(()->{
            String result;
            try {
                result=run.work();
                if (!run.stopped) {
                    try { run.remember(); }
                    catch (Exception e) { result+="\n내 업무에는 저장하지 못했어요."; }
                }
            } catch (Exception e) {
                if (!run.stopped && e instanceof Failure && ((Failure)e).reason==Failure.Reason.LIMIT) app.limit=true;
                result="작업을 마치지 못했어요.\n"+Failure.message(e);
            }
            String report=result;
            app.main.post(()->{
                if (current!=run) return;
                current=null;
                String text=run.stopped?Failure.Reason.STOP.message:report;
                app.update(text);
                if (app.limit) { dismiss(); return; }
                if (hud==null) return;
                label.setText(text);
                action.setText("닫기");
                action.setOnClickListener(v->dismiss());
                LinearLayout view=hud;
                app.main.postDelayed(()->{ if (hud==view) dismiss(); },8500);
            });
        });
    }
}

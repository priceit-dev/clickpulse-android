package kr.priceit.clickpulse;

import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;
import org.json.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

/** One user request at a time. Every action checks the target, foreground window and stop flag. */
final class AgentRun {
    private static final int WAITS=15; // up to 3 seconds
    final MemberApp app;
    final PhoneService service;
    final String pkg, goal;
    private Command command;
    private final long begin=SystemClock.elapsedRealtime();
    volatile boolean stopped, entered;
    private int window=-1;

    AgentRun(PhoneService phone,String pkg,String goal) throws Exception {
        this.service=phone;
        app=(MemberApp)phone.getApplication();
        this.pkg=pkg;
        if (!AgentRules.supported(pkg)) throw new Failure(APP);
        this.goal=goal;

    }
    private void active() throws Failure {
        if (stopped || PhoneService.live!=service || !app.prefs.getBoolean("consent",false) ||
            !app.prefs.getStringSet("allowed",Collections.emptySet()).contains(pkg) ||
            SystemClock.elapsedRealtime()-begin>120000) throw new Failure(STOP);
        if (app.getSystemService(KeyguardManager.class).isKeyguardLocked() ||
            !app.getSystemService(PowerManager.class).isInteractive()) throw new Failure(CHANGED);
    }
    private void pause(int ms) throws Exception {
        active();
        Thread.sleep(ms);
        active();
    }
    private AgentScreen look() throws Exception {
        active();
        AgentScreen s=AgentScreen.read(service,pkg);
        if (window!=-1 && window!=s.window) throw new Failure(CHANGED);
        window=s.window;
        return s;
    }
    private void tap(AgentScreen.Item item) throws Exception {
        active();
        if (look().window!=item.window || !item.current(pkg) || !item.node.isClickable()
                || AgentRules.finalButton(item.label(),false)) throw new Failure(CHANGED);
        active();
        if (!item.node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) throw new Failure(CHANGED);
    }
    private String calculate() throws Exception {
        String expression=command.value;
        AgentScreen s=look();
        String prior=s.formula(false);
        if (!prior.isEmpty()) {
            // Clear only a completed number, never discard someone’s unfinished expression.
            if (!prior.matches("-?[0-9]+")) throw new Failure(FIELD);
            pause(120);
            s=look();
            if (!prior.equals(s.formula(false))) throw new Failure(CHANGED);
            tap(s.digit("C"));
            pause(240);
            s=look();
            if (!s.formula(false).matches("0?")) throw new Failure(FIELD);
        }
        for (int i=0;i<expression.length();i++) {
            tap(s.digit(expression.substring(i,i+1)));
            pause(150);
            s=look();
            if (!expression.substring(0,i+1).equals(s.formula(false))) throw new Failure(READ);
        }
        String result=String.valueOf(command.result());
        // Commit the calculation even when there is a preview. This leaves a number for the next run.
        tap(s.digit("="));
        for (int i=0;i<WAITS;i++) {
            pause(180);
            s=look();
            if (result.equals(s.formula(false)) || result.equals(s.formula(true))) break;
            if (i==WAITS-1) throw new Failure(READ);
        }
        return "계산기에서 확인한 값은 "+result+"입니다.";
    }
    String work() throws Exception {
        active();
        AgentApps.App target=new AgentApps(app).find(pkg);
        if (target==null) throw new Failure(APP);
        command=Command.parse(goal,target.label);
        if (command.step.equals("calculate") && !pkg.contains("calculator")) throw new Failure(APP);
        boolean read=command.step.equals("read"), write=command.step.equals("write");
        if (write && !AgentRules.replyApp(pkg)) throw new Failure(APP);
        if (write) service.status(this,"답장 초안을 쓰고 있어요");
        String value=write?app.brain().write(command.value):command.value;
        active();
        Intent launch=app.getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch==null || launch.getComponent()==null || !pkg.equals(launch.getComponent().getPackageName()))
            throw new Failure(APP);
        service.status(this,"앱을 열고 있어요");
        active();
        AccessibilityNodeInfo origin=service.getRootInActiveWindow();
        if (origin==null || !app.getPackageName().equals(AgentScreen.clean(origin.getPackageName())))
            throw new Failure(CHANGED);
        active();
        service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        boolean opened=false;
        for (int i=0;i<35;i++) {
            pause(140);
            AccessibilityNodeInfo root=service.getRootInActiveWindow();
            if (root!=null && pkg.equals(AgentScreen.clean(root.getPackageName()))) { entered=true; opened=true; break; }
        }
        if (!opened) throw new Failure(CHANGED);
        pause(420);
        if (command.step.equals("open")) {
            AgentScreen.front(service,pkg);
            return "선택한 앱을 열었어요.";
        }
        if (command.step.equals("calculate")) return calculate();
        AgentScreen s=null;
        if (read) {
            s=look();
            service.status(this,"읽을 항목을 확인하고 있어요");
            List<String> topics=s.topics();
            for (int i=0;i<WAITS && Collections.frequency(topics,command.topic)!=1;i++) {
                pause(200);
                window=-1;
                s=look();
                topics=s.topics();
            }
            if (Collections.frequency(topics,command.topic)!=1) throw new Failure(READ);
            int index=topics.indexOf(command.topic);
            AgentScreen.Item item=s.rows().get(index);
            AgentScreen now=look();
            if (!item.current(pkg) || !now.topics().equals(topics) ||
                !now.rows().get(index).key().equals(item.key()) || AgentRules.numbers(item.text).isEmpty())
                throw new Failure(READ);
            return "화면에서 확인한 내용\n"+item.text;
        }
        boolean search=command.step.equals("search");
        // Loading screens and the opening keyboard move things. Act only on what two reads in a row show unchanged.
        AgentScreen.Item field=null, seen=null;
        boolean tapped=false;
        String ask="";
        // A chat opened from its notification closes when the app is launched again, and the chat list shows instead.
        // The member then opens the chat, so writing waits longer than searching.
        long from=SystemClock.elapsedRealtime();
        while (field==null && SystemClock.elapsedRealtime()-from<(search?6000:40000)) {
            pause(200);
            window=-1; // A launch screen, our own tap or the member may open the next window of the same app.
            try { s=look(); }
            catch (Failure e) {
                if (e.reason!=CHANGED) throw e;
                seen=null; // Between two screens there is nothing to read yet.
                continue;
            }
            if (!search && SystemClock.elapsedRealtime()-from>2000) {
                String next=s.drafted()?"쓰던 글을 비우면 넣을게요":write?"답장할 대화를 열어 주세요":"입력할 칸을 열어 주세요";
                if (!next.equals(ask)) service.status(this,ask=next);
            }
            AgentScreen.Item now=s.field(search);
            if (write && now!=null && !now.replyField()) throw new Failure(FIELD);
            boolean input=now!=null;
            if (!input && search && !tapped) now=s.searchButton();
            if (now!=null && seen!=null && now.node.equals(seen.node) && now.key().equals(seen.key())) {
                try {
                    if (input) { active(); s.enter(now,value,search); field=now; }
                    else { tap(now); tapped=true; now=null; }
                } catch (Failure e) {
                    if (e.reason!=CHANGED) throw e;
                    now=null; // It moved just now, before anything was done to it. Look again.
                }
            }
            seen=now;
        }
        if (field==null) throw new Failure(FIELD);
        service.status(this,"입력한 내용을 확인하고 있어요");
        boolean typed=false;
        for (int i=0;i<WAITS && !typed;i++) { pause(200); typed=look().filled(field,value); }
        if (!typed) throw new Failure(READ);
        if (write) return "답장을 채웠어요. 내용을 확인하고 직접 보내 주세요.";
        return search?"검색어를 입력했어요. 결과가 안 보이면 직접 검색을 눌러 주세요.":
            "빈칸에 입력했어요. 내용을 확인하고 직접 보내거나 저장해 주세요.";
    }
    void remember() throws Exception {
        active();
        JSONArray old=app.tasks.read().optJSONArray("saved");
        JSONArray saved=new JSONArray().put(Wire.obj("pkg",pkg,"goal",goal));
        if (old!=null) for (int i=0;i<old.length() && saved.length()<8;i++) {
            JSONObject item=old.getJSONObject(i);
            if (!pkg.equals(item.getString("pkg")) || !goal.equals(item.getString("goal"))) saved.put(item);
        }
        active();
        app.tasks.save(Wire.obj("saved",saved));
    }
}

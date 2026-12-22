package kr.priceit.clickpulse;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class MainActivity extends Activity {
    private static final int GREEN=0xff00664f, INK=0xff162d27, MUTED=0xff526760, PAPER=0xfff6f8f7,
        TINT=0xffdff5e9, LINE=0xffd8e3de;
    private MemberApp app;
    private LinearLayout body, saved, samples, usage;
    private TextView state;
    private EditText input;
    private Button connect, access, target, send, manageUsage;
    private Voice voice;
    private boolean ready, personal, modal, active;
    private int refreshId;
    private java.util.List<AgentApps.App> available=Collections.emptyList();
    private AgentApps.App chosen(String pkg) {
        for (AgentApps.App a:available) if (a.allowed && a.pkg.equals(pkg)) return a;
        return null;
    }
    private AgentApps apps;
    private int d(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private GradientDrawable box(int color,int radius) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(d(radius));
        if (color==Color.WHITE) shape.setStroke(d(1),LINE);
        return shape;
    }
    private LinearLayout group(boolean horizontal) {
        LinearLayout view=new LinearLayout(this);
        view.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private <T extends View> T row(LinearLayout parent,T view,int gap) {
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=d(gap);
        parent.addView(view,params);
        return view;
    }
    private void flex(LinearLayout g,View v) { g.addView(v,new LinearLayout.LayoutParams(0,-2,1)); }
    private TextView text(String title,int size,int color,boolean bold) {
        TextView t=new TextView(this);
        t.setText(title); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        t.setLineSpacing(d(2),1f);
        return t;
    }
    private Button button(String title,int fill,Runnable run) {
        Button b=new Button(this);
        b.setText(title); b.setTextSize(15); b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setMinHeight(d(48)); b.setMinimumHeight(d(48));
        b.setPadding(d(14),d(10),d(14),d(10));
        b.setTextColor(fill==GREEN?Color.WHITE:GREEN);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x25117556),box(fill,14),null));
        b.setStateListAnimator(null);
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v->run.run());
        return b;
    }
    private void notice(String value) { app.message=value; state.setText(value); }
    private void toast(String value) { Toast.makeText(this,value,Toast.LENGTH_LONG).show(); }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        app=(MemberApp)getApplication();
        apps=new AgentApps(app);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);
        scroll.setBackgroundColor(PAPER);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(in.left,in.top,in.right,in.bottom);
            return i;
        });
        body=group(false); body.setGravity(Gravity.TOP); body.setPadding(d(22),d(14),d(22),d(24));
        scroll.addView(body);
        LinearLayout top=row(body,group(true),0);
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.pulse);
        mark.setClipToOutline(true); mark.setBackground(box(GREEN,10));
        top.addView(mark,d(33),d(33));
        TextView title=text("ClickPulse",19,INK,true); title.setPadding(d(9),0,0,0); flex(top,title);
        top.addView(button("설정",Color.TRANSPARENT,this::settings));
        row(body,text("무엇을 해 드릴까요?",26,INK,true),25);
        row(body,text("앱을 고르고 한 가지 일을 말하거나 적어 주세요.",14,MUTED,false),6);
        LinearLayout panel=row(body,group(false),20);
        panel.setBackground(box(Color.WHITE,22));
        panel.setPadding(d(14),d(14),d(14),d(14));
        target=row(panel,button("앱 선택",TINT,this::pick),0);
        target.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        input=new EditText(this);
        input.setId(android.R.id.edit); // Keeps the text when the phone is turned.
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setMinLines(3); input.setMaxLines(6); input.setGravity(Gravity.TOP|Gravity.START);
        input.setPadding(d(6),d(14),d(6),d(10));
        input.setTextSize(18); input.setTextColor(INK); input.setHintTextColor(0xff627970);
        input.setHint("예) 사과 검색해 줘");
        input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(240)});
        row(panel,input,0);
        usage=row(panel,group(true),0);
        usage.setVisibility(View.GONE);
        flex(usage,text("ChatGPT 구독 사용 중",13,MUTED,true));
        manageUsage=button("사용량 관리",Color.TRANSPARENT,this::usageSettings);
        manageUsage.setTextSize(14);
        usage.addView(manageUsage);
        LinearLayout actions=row(panel,group(true),0);
        flex(actions,button("말로 입력",Color.WHITE,this::speak));
        actions.addView(new Space(this),d(10),1);
        send=button("시키기",GREEN,this::run); flex(actions,send);
        samples=row(body,group(true),4);
        state=row(body,text("",14,MUTED,false),6);
        state.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        connect=row(body,button("로그인 취소",Color.WHITE,()->login(false)),12);
        connect.setVisibility(View.GONE);
        access=row(body,button("화면 조작 켜기",Color.WHITE,this::access),8);
        saved=row(body,group(false),20);
        row(body,button("개인정보처리방침 · 이용약관",Color.TRANSPARENT,this::terms),12);
        voice=new Voice(t->{ input.setText(t); notice("인식한 내용을 확인하고 시키기를 눌러 주세요."); },this::notice);
        setContentView(scroll);
    }
    @Override public void onResume() {
        super.onResume();
        active=true; app.change=this::refresh;
        refresh();
    }
    @Override public void onPause() {
        active=false; refreshId++; app.change=null;
        voice.close();
        super.onPause();
    }
    private String selected() { return app.prefs.getString("target",""); }
    private boolean enabled() { return PhoneService.live!=null && app.prefs.getBoolean("consent",false); }
    private void refresh() {
        if (!active || isFinishing() || isDestroyed()) return;
        int version=++refreshId;
        if (app.signing) {
            connect.setVisibility(View.VISIBLE);
            connect.setText("로그인 취소");
            state.setText("브라우저에서 로그인하고 앱으로 돌아오세요.");
            return;
        }
        if (PhoneService.live!=null && PhoneService.live.busy()) {
            send.setText("중단");
            state.setText(app.message);
            return;
        }
        app.io.execute(()->{
            try {
                boolean hasKey=app.key.read().has("value");
                boolean connected=hasKey || app.auth.signedIn();
                JSONArray tasks=app.tasks.read().optJSONArray("saved");
                java.util.List<AgentApps.App> list=apps.all();
                app.main.post(()->{
                    if (!active || refreshId!=version) return;
                    if (app.prefs.getBoolean("reconnect",false)) {
                        app.prefs.edit().remove("reconnect").apply();
                        app.message="저장된 연결 정보를 열 수 없어 지웠어요. 답장을 쓰려면 다시 로그인해 주세요.";
                    }
                    personal=hasKey;
                    ready=connected;
                    available=list;
                    render(tasks);
                });
            } catch (Exception e) {
                app.main.post(()->{ if (active && refreshId==version) notice(Failure.message(e)); });
            }
        });
    }
    private void render(JSONArray tasks) {
        try {
            boolean busy=PhoneService.live!=null && PhoneService.live.busy();
            AgentApps.App chosen=chosen(selected());
            target.setText(chosen==null?"사용할 앱 선택  ＋":chosen.label+"   ·   변경");
            samples.removeAllViews();
            String helper="사과 검색해 줘";
            if (chosen!=null) {
                if (chosen.pkg.contains("clock")) helper="현재 시간 읽어 줘";
                if (chosen.pkg.contains("calendar")) helper="날짜 읽어 줘";
                if (chosen.pkg.contains("calculator")) helper="38 더하기 17 계산해 줘";
                if (AgentRules.replyApp(chosen.pkg)) helper="오늘 출고된다고 답장 써 줘";
                else if (chosen.pkg.endsWith(".gm")) helper="안녕하세요 입력해 줘";
            }
            input.setHint("예) "+helper);
            for (String sample:new String[]{"열어 줘",helper}) {
                Button b=button(sample,Color.TRANSPARENT,()->{
                    input.setText(sample); input.setSelection(sample.length());
                    notice("내용을 확인하고 시키기를 눌러 주세요.");
                });
                b.setTextSize(14);
                samples.addView(b);
            }
            if (enabled() && app.message.startsWith("접근성 설정에서")) app.message="화면 조작을 켰어요. 사용할 앱을 골라 주세요.";
            connect.setVisibility(View.GONE);
            usage.setVisibility(ready && !personal?View.VISIBLE:View.GONE);
            if (app.limit && ready && !personal && !modal) {
                modal=true;
                LinearLayout options=group(false);
                options.setPadding(d(24),d(12),d(24),d(10));
                row(options,text("구독 또는 이 앱에 적용된 한도를 확인해 주세요. 답장 쓰기 외의 기능은 계속 사용할 수 있어요.",15,INK,false),4);
                AlertDialog limit=new AlertDialog.Builder(this).setTitle("ChatGPT 사용 한도에 닿았어요")
                        .setView(options).setOnDismissListener(d->{ modal=false; app.limit=false; }).create();
                row(options,button("사용량 관리",GREEN,()->{ limit.dismiss(); usageSettings(); }),16);
                row(options,button("닫기",Color.TRANSPARENT,limit::dismiss),4);
                limit.show();
            }
            access.setVisibility(enabled()?View.GONE:View.VISIBLE);
            send.setText(busy?"중단":"시키기");
            state.setText(!app.message.isEmpty()?app.message:
                    !enabled()?"화면 조작을 켜면 선택한 앱에서 일할 수 있어요.":
                    personal?"개인 API 키 사용 중 · 별도 요금이 발생할 수 있어요.":"답장 초안을 쓸 때만 AI를 사용합니다.");
            renderSaved(tasks);
            if (app.welcome && !modal) {
                modal=true;
                new AlertDialog.Builder(this).setTitle("내 ChatGPT 구독 사용량을 씁니다")
                    .setMessage("답장 초안을 만들 때 내 ChatGPT 구독 사용량이 차감됩니다. 설정에서 사용량을 관리할 수 있어요.")
                    .setPositiveButton("확인",null).setOnDismissListener(d->{
                        modal=false; app.welcome=false; app.prefs.edit().putBoolean("welcomed",true).apply();
                    }).show();
            }
        } catch (Exception e) { notice(Failure.message(e)); }
    }
    private void renderSaved(JSONArray tasks) throws Exception {
        saved.removeAllViews();
        row(saved,text("내 업무",18,INK,true),0);
        if (tasks==null || tasks.length()==0) {
            row(saved,text("마친 일은 여기에서 다시 쓸 수 있어요.",14,MUTED,false),6);
            return;
        }
        for (int i=0;i<tasks.length();i++) {
            JSONObject t=tasks.getJSONObject(i);
            String pkg=t.getString("pkg"),goal=t.getString("goal");
            AgentApps.App a=chosen(pkg);
            if (a==null) continue;
            Button use=row(saved,button(a.label+"   ·   "+goal,Color.WHITE,()->{
                app.prefs.edit().putString("target",pkg).apply();
                input.setText(goal); input.requestFocus();
                app.update("다시 시킬 내용을 확인하고 시키기를 눌러 주세요.");
            }),8);
            use.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        }
    }
    private void run() {
        if (PhoneService.live!=null && PhoneService.live.busy()) { PhoneService.stop(); return; }
        if (app.signing) { notice("브라우저에서 로그인을 마쳐 주세요."); return; }
        if (!enabled()) { access(); return; }
        if (chosen(selected())==null) { pick(); return; }
        if (input.getText().toString().trim().isEmpty()) { notice("먼저 할 일을 적거나 예시를 골라 주세요."); return; }
        voice.close();
        try {
            String pkg=selected(), goal=input.getText().toString();
            Command c=Command.parse(goal,chosen(pkg).label);
            if (c.step.equals("write")) {
                if (!AgentRules.replyApp(pkg)) { notice("답장은 메시지 앱의 대화에서만 쓸 수 있어요."); return; }
                if (!ready) { login(false); return; }
                new AlertDialog.Builder(this).setTitle("답장 초안을 만들까요?")
                    .setMessage("OpenAI에 보낼 내용\n\n"+c.value+"\n\n고객 이름이나 전화번호, 주소는 빼 주세요. 메시지 앱에 열려 있던 대화의 빈칸에 넣고 멈춰요. 대화 목록이 나오면 답장할 대화를 눌러 주세요. 전송은 직접 해 주세요.")
                    .setNegativeButton("취소",null).setPositiveButton("초안 만들기",(d,w)->startTask(pkg,goal)).show();
                return;
            }
            startTask(pkg,goal);
        } catch (Exception e) { notice(Failure.message(e)); }
    }
    private void startTask(String pkg,String goal) {
        try {
            if (!enabled() || chosen(pkg)==null) throw new Failure(Failure.Reason.APP);
            if (!pkg.equals(selected()) || !goal.contentEquals(input.getText())) throw new Failure(Failure.Reason.CHANGED);
            PhoneService.live.start(pkg,goal);
            app.update("지시를 확인하고 있어요.");
        } catch (Exception e) { notice(Failure.message(e)); }
    }
    private void speak() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},10); return;
        }
        voice.listen(this);
    }
    @Override public void onRequestPermissionsResult(int request,String[] names,int[] result) {
        super.onRequestPermissionsResult(request,names,result);
        if (request==10 && result.length>0 && result[0]==PackageManager.PERMISSION_GRANTED) voice.listen(this);
        else notice("마이크를 허용하지 않아도 글로 시킬 수 있어요.");
    }
    private void pick() {
        java.util.List<AgentApps.App> list=available;
        if (list.isEmpty()) { notice("지원하는 앱을 찾지 못했어요. 설치된 앱을 확인해 주세요."); return; }
        String[] names=new String[list.size()];
        for (int i=0;i<list.size();i++) {
            AgentApps.App a=list.get(i);
            names[i]=a.label+(a.pkg.equals(selected())?"  · 선택됨":a.allowed?"  · 허용됨":"");
        }
        new AlertDialog.Builder(this).setTitle("작업할 앱 한 개 선택")
            .setItems(names,(dlg,i)->{
                AgentApps.App a=list.get(i);
                Runnable choose=()->{ apps.choose(a,true); app.update(a.label+"에서 할 일을 입력해 주세요."); };
                if (a.allowed) choose.run();
                else new AlertDialog.Builder(this).setTitle(a.label+" 화면 조작 허용")
                    .setMessage("지시할 때 이 앱의 글자를 읽고 버튼을 누르거나 입력할 수 있습니다. 설정에서 허용을 취소할 수 있어요.")
                    .setPositiveButton("허용하고 선택",(d,w)->choose.run()).setNegativeButton("취소",null).show();
            }).setNegativeButton("닫기",null).show();
    }
    private void manage() {
        java.util.List<AgentApps.App> list=available;
        if (list.isEmpty()) { notice("지원하는 앱을 찾지 못했어요. 설치된 앱을 확인해 주세요."); return; }
        String[] names=new String[list.size()]; boolean[] enabled=new boolean[list.size()];
        for (int i=0;i<list.size();i++) { names[i]=list.get(i).label; enabled[i]=list.get(i).allowed; }
        new AlertDialog.Builder(this).setTitle("화면 조작을 허용한 앱")
                .setMultiChoiceItems(names,enabled,(dlg,i,on)->{ PhoneService.stop(); apps.choose(list.get(i),on); })
                .setOnDismissListener(d->refresh()).setPositiveButton("닫기",null).show();
    }
    private void access() {
        new AlertDialog.Builder(this).setTitle("화면 조작에 동의하시겠어요?").setMessage(Policy.ACCESS)
            .setNegativeButton("동의하지 않음",null).setPositiveButton("동의하고 계속",(d,w)->{
                app.prefs.edit().putBoolean("consent",true).apply();
                if (PhoneService.live==null) {
                    try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Exception e) { toast("휴대폰 설정의 접근성에서 ClickPulse를 켜 주세요."); }
                }
                app.update("접근성 설정에서 ClickPulse 화면 조작을 켜 주세요.");
            }).show();
    }
    private void login(boolean another) {
        if (app.signing) { app.signing=false; app.auth.cancel(); stopService(new Intent(this,LoginService.class)); return; }
        if (personal) { toast("개인 API 키를 먼저 해제해 주세요."); return; }
        LinearLayout content=group(false);
        content.setPadding(d(24),d(12),d(24),d(4));
        row(content,text("답장 초안을 만들 때만 내 ChatGPT 구독을 사용해요. 고객 이름이나 전화번호, 주소는 적지 마세요. 브라우저에서 구독 사용을 허용한 뒤 돌아와 다시 시켜 주세요.",15,INK,false),4);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("ChatGPT 연결").setView(content)
                .setNeutralButton("약관 보기",(d,w)->terms()).setNegativeButton("취소",null).create();
        Button sign=row(content,button("Continue with ChatGPT",Color.BLACK,()->{
            dialog.dismiss();
            try {
                app.signing=true;
                startForegroundService(new Intent(this,LoginService.class).putExtra("another",another));
                app.update("브라우저에서 로그인하고 앱으로 돌아오세요.");
            } catch (Exception e) { app.signing=false; notice("로그인을 시작하지 못했어요."); }
        }),18);
        sign.setTextColor(Color.WHITE);
        sign.setContentDescription("ChatGPT로 계속하기");
        sign.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.chatgpt,0,0,0);
        sign.setCompoundDrawablePadding(d(8));
        sign.setTextSize(14);
        dialog.show();
    }
    private void usageSettings() { link("https://chatgpt.com/settings/usage"); }
    private void terms() {
        new AlertDialog.Builder(this).setItems(new String[]{"개인정보처리방침","이용약관","접근성 사용 안내","OpenAI 개인정보 정책"},
            (d,i)->{
                if (i==3) { link("https://openai.com/policies/privacy-policy/"); return; }
                new AlertDialog.Builder(this).setTitle(new String[]{"개인정보처리방침","이용약관","접근성 사용 안내"}[i])
                    .setMessage(new String[]{Policy.PRIVACY,Policy.TERMS,Policy.ACCESS}[i]).setPositiveButton("닫기",null).show();
            }).show();
    }
    private void link(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); }
        catch (Exception e) { toast("브라우저에서 열 수 없어요."); }
    }
    private void settings() {
        String[] labels={personal?"개인 API 키 사용 중":ready?"ChatGPT 연결됨":"ChatGPT로 계속하기",
            "ChatGPT 사용량 관리","AI 모델 선택","허용 앱 관리",enabled()?"화면 조작 끄기":"화면 조작 켜기",
            "내 업무 모두 지우기",personal?"개인 API 키 해제":"개인 API 키 사용 · 별도 과금","개인정보처리방침 · 이용약관",
            ready?"로그아웃":"다른 ChatGPT 계정으로 연결"};
        new AlertDialog.Builder(this).setTitle("설정").setItems(labels,(dlg,i)->{
            switch (i) {
                case 0: if (!ready) login(false); else toast(labels[0]); break;
                case 1: usageSettings(); break;
                case 2: models(); break;
                case 3: manage(); break;
                case 4:
                    if (!enabled()) { access(); break; }
                    PhoneService.stop();
                    app.prefs.edit().remove("consent").remove("allowed").remove("target").apply();
                    if (PhoneService.live!=null) PhoneService.live.disableSelf();
                    app.update("화면 조작과 모든 앱 허용을 껐어요.");
                    break;
                case 5: confirm("저장된 지시를 모두 지울까요?",()->{
                    try { app.tasks.clear(); app.update("내 업무를 지웠어요."); }
                    catch (Exception e) { notice(Failure.message(e)); }
                }); break;
                case 6: key(); break;
                case 7: terms(); break;
                case 8:
                    if (!ready) { login(true); break; }
                    confirm("로그아웃하고 내 업무와 앱 허용을 지울까요?",()->{
                        try {
                            app.clearLocal();
                            if (PhoneService.live!=null) PhoneService.live.disableSelf();
                            ready=false;
                            input.setText("");
                            app.io.execute(()->{
                                try { app.update(app.auth.signOut()?"로그아웃했어요.":
                                    "폰에서 로그아웃했어요. 서버 연결 해제는 ChatGPT 설정에서 확인해 주세요."); }
                                catch (Exception e) { app.update(Failure.message(e)); }
                            });
                        } catch (Exception e) { notice(Failure.message(e)); }
                    });
                    break;
            }
        }).show();
    }
    private void confirm(String label,Runnable yes) {
        new AlertDialog.Builder(this).setTitle(label).setNegativeButton("취소",null)
            .setPositiveButton("확인",(d,w)->yes.run()).show();
    }
    private void key() {
        if (ready && !personal) { toast("ChatGPT에서 로그아웃한 뒤 개인 키를 연결할 수 있어요."); return; }
        if (personal) {
            confirm("개인 키와 내 업무를 지울까요?",()->{
                try { app.clearLocal(); input.setText(""); app.update("기기에서 키를 삭제했어요."); }
                catch (Exception e) { notice(Failure.message(e)); }
            }); return;
        }
        EditText value=new EditText(this);
        value.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        value.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        value.setHint("OpenAI API 키");
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("개인 API 키 사용")
            .setMessage("본인 키만 사용하세요. 구독과 별도로 API 요금이 발생합니다. 기기에 암호화해 저장합니다.")
            .setView(value).setNegativeButton("취소",null).setPositiveButton("과금에 동의하고 저장",(d,w)->{
                try {
                    String token=value.getText().toString().trim(); value.setText("");
                    if (!token.matches("sk-[a-zA-Z0-9_-]{16,512}")) { toast("키 형식을 확인해 주세요."); return; }
                    app.key.save(Wire.obj("value",token));
                    app.prefs.edit().remove("model").apply();
                    app.update("개인 API 키 사용 중 · 별도 과금");
                } catch (Exception e) { notice(Failure.message(e)); }
            }).create();
        dlg.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); dlg.show();
    }
    private void models() {
        if (!ready) { toast("먼저 연결해 주세요."); return; }
        notice("모델을 불러오고 있어요.");
        app.io.execute(()->{
            try {
                Map<String,String> choices=app.brain().models();
                app.main.post(()->{
                    if (isFinishing() || isDestroyed() || !active) return;
                    String[] keys=choices.keySet().toArray(new String[0]);
                    notice("현재 계정에서 사용할 모델을 선택하세요.");
                    new AlertDialog.Builder(this).setTitle("AI 모델 선택")
                        .setSingleChoiceItems(choices.values().toArray(new String[0]),
                            Math.max(0,Arrays.asList(keys).indexOf(app.prefs.getString("model",""))),(d,i)->{
                                app.prefs.edit().putString("model",keys[i]).apply(); d.dismiss();
                                notice(choices.get(keys[i])+" 모델을 선택했어요.");
                            }).show();
                });
            } catch (Exception e) { app.failed(e); }
        });
    }
}

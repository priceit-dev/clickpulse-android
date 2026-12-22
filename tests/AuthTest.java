package kr.priceit.clickpulse;

import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

public final class AuthTest {
    static int checks;
    static void check(boolean ok) { if (!ok) throw new AssertionError("check "+checks); checks++; }
    static final class Memory implements ChatGptAuth.Vault {
        String data="{}";
        public JSONObject read() throws Exception { return new JSONObject(data); }
        public void save(JSONObject v) { data=v.toString(); }
    }
    interface Task { void run() throws Exception; }
    static void expect(Failure.Reason reason,Task t) throws Exception {
        try { t.run(); throw new AssertionError("expected "+reason); }
        catch (Failure f) { if (f.reason!=reason) throw new AssertionError(reason+" vs "+f.reason); checks++; }
    }
    static void browser(String url) {
        Thread thread=new Thread(()->{
            try {
                URI u=new URI(url);
                String redirect=Wire.query(u.getRawQuery()).get("redirect_uri");
                try (Socket disconnected=new Socket("127.0.0.1",new URI(redirect).getPort())) {
                    disconnected.getOutputStream().write("GET /auth".getBytes());
                }
                HttpURLConnection bad=(HttpURLConnection)new URL(redirect+"?state=wrong&code=bad").openConnection();
                if (bad.getResponseCode()!=400) throw new AssertionError();
                bad.disconnect();
                HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
                c.setReadTimeout(4500);
                c.getInputStream().readAllBytes();
                c.disconnect();
            } catch (Exception e) { throw new AssertionError(e); }
        });
        thread.setDaemon(true);
        thread.start();
    }
    static void login(ChatGptAuth auth) throws Exception { auth.signIn(AuthTest::browser,false,4000); }
    public static void main(String[] args) throws Exception {
        try (MockOpenAI m=new MockOpenAI(0)) {
            Memory v=new Memory();
            ChatGptAuth auth=new ChatGptAuth(v,m.w);
            expect(TIMEOUT,()->auth.signIn(url->{},false,90));
            expect(CANCEL,()->auth.signIn(url->auth.cancel(),false,1000));
            m.mode="deny"; expect(CANCEL,()->login(auth));
            m.mode="missing"; expect(IDENTITY,()->login(auth));
            check(m.exchanges==0);
            for (String bad:new String[]{"signature","alg","iss","aud","exp","nonce"}) {
                m.mode=bad; expect(IDENTITY,()->login(auth));
                check(!auth.signedIn());
            }
            m.mode="scope"; expect(SCOPE,()->login(auth));
            check(!v.data.contains("access_token") && !auth.signedIn());
            String host=m.host;
            m.mode="ok"; login(auth);
            check(auth.signedIn() && host.equals(m.host) && m.again==1);
            check(m.consent && !m.initial);
            String saved=v.data;
            m.mode="sub"; expect(IDENTITY,()->login(auth));
            m.mode="mismatch"; expect(IDENTITY,()->login(auth));
            check(v.data.equals(saved) && !m.consent);
            for (String code:new String[]{"subscription_sharing_route_not_supported","subscription_sharing_unsupported_capability",
                    "chatpass_v2_scope_not_authorized","chatpass_v2_invalid_authorization_context","chatpass_v2_other"}) {
                check(Failure.api(403,new JSONObject().put("code",code)).reason==CONFIG);
                check(Failure.api(400,new JSONObject().put("code",code)).reason==CONFIG);
            }
            check(Failure.api(400,null).reason==CONFIG);
            check(Failure.api(403,null).reason==CONFIG);
            check(Failure.api(400,new JSONObject().put("code","model_not_found")).reason==MODEL);
            m.mode="unauthorized";
            ResponsesBrain b=new ResponsesBrain(auth,null,"large");
            check(b.models().size()==2 && m.refresh==1);
            check("오늘 출고합니다.".equals(b.write("오늘 출고")));
            m.mode="ok";
            v.save(v.read().put("expires",0));
            ExecutorService pool=Executors.newFixedThreadPool(12);
            try {
                List<Future<String>> jobs=new ArrayList<>();
                for (int i=0;i<24;i++) jobs.add(pool.submit(()->auth.bearer(null)));
                for (Future<String> job:jobs) check("local2".equals(job.get()));
            } finally { pool.shutdownNow(); }
            check(m.refresh==2 && v.read().getString("refresh_token").equals("rotate2"));
            m.mode="cut"; expect(INCOMPLETE,()->b.write("오늘 출고"));
            m.mode="busy"; expect(LATER,()->b.write("오늘 출고"));
            m.mode="notEligible"; expect(ACCOUNT,()->b.write("오늘 출고"));
            m.mode="late"; expect(LIMIT,()->b.write("오늘 출고"));
            int n=m.requests;
            expect(LIMIT,()->b.write("오늘 출고")); check(n==m.requests);
            m.mode="limit"; expect(LIMIT,()->new ResponsesBrain(auth,null,"").write("오늘 출고"));
            m.mode="ok"; check(auth.signOut() && !auth.signedIn() && m.revoke==1 && !v.data.contains("token"));
            m.mode="deny"; expect(CANCEL,()->login(auth)); check(!m.consent && !m.initial);
            m.mode="ok"; login(auth); check(m.consent && !m.initial); m.mode="invalid"; expect(LOGIN,()->auth.bearer("local2")); check(!auth.signedIn());
            m.mode="ok"; login(auth); m.mode="scope"; expect(SCOPE,()->auth.bearer("local3"));
            check(!auth.signedIn());
            m.mode="ok"; login(auth); check(m.consent && !m.initial); m.mode="revokeFail"; check(!auth.signOut() && !auth.signedIn());
            check(m.failed==null);
            System.out.println("AuthTest PASS checks="+checks+" mock exchanges="+m.exchanges+" refresh="+m.refresh+
                    " revoke requests="+m.revoke+" inference="+m.requests);
        }
    }
}

package kr.priceit.clickpulse;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import org.json.*;
import static kr.priceit.clickpulse.Wire.*;

/** JVM only. Ephemeral test keys, loopback HTTP, no accounts or external dependencies. */
final class MockOpenAI implements AutoCloseable {
    final HttpServer server;
    final KeyPair keys;
    final Wire w;
    static final String ID="oaiapp_mock0123", DIRECT="chatgpt.tokens.use.direct";
    volatile boolean consent,initial;
    volatile String lastNote;
    volatile String mode="ok",nonce,challenge,callback,host;
    volatile int refresh,exchanges,revoke,requests,again;
    volatile Throwable failed;
    static void require(boolean ok) { if (!ok) throw new AssertionError("mock contract"); }
    MockOpenAI(int port) throws Exception {
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        keys=gen.generateKeyPair();
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),10);
        w=new Wire(server.getAddress().getPort());
        server.createContext("/",x->{
            try { handle(x); }
            catch (Throwable t) { failed=t; t.printStackTrace(); x.sendResponseHeaders(500,-1); }
            finally { x.close(); }
        });
        server.start();
    }
    public void close() { server.stop(0); }
    static String b64(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    static String json64(JSONObject o) { return b64(o.toString().getBytes(StandardCharsets.UTF_8)); }
    private String jwt() throws Exception {
        String h=json64(obj("alg",mode.equals("alg")?"none":"RS256","kid","local"));
        JSONObject claims=obj("iss",ISSUER,"aud",ID,"nonce",nonce,"exp",System.currentTimeMillis()/1000+1800,"sub","member");
        if (mode.matches("iss|aud|nonce|sub")) claims.put(mode,"wrong");
        if (mode.equals("exp")) claims.put("exp",1);
        String message=h+"."+json64(claims);
        Signature sign=Signature.getInstance("SHA256withRSA");
        sign.initSign(keys.getPrivate());
        sign.update(message.getBytes(StandardCharsets.US_ASCII));
        byte[] signature=sign.sign();
        if (mode.equals("signature")) signature[0]^=1;
        return message+"."+b64(signature);
    }
    void send(HttpExchange x,int status,Object body) throws IOException {
        byte[] bytes=body.toString().getBytes(StandardCharsets.UTF_8);
        x.sendResponseHeaders(status,bytes.length);
        x.getResponseBody().write(bytes);
    }
    static String event(JSONObject value) { return "data: "+value+"\r\n\r\n"; }
    void handle(HttpExchange x) throws Exception {
        String route=x.getRequestURI().getPath();
        String body=new String(x.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
        if (route.startsWith("/v1/")) {
            String header=x.getRequestHeaders().getFirst("Authorization");
            require(header!=null && header.matches("Bearer (local[0-9]+|test-byok)"));
            if (mode.equals("unauthorized") && header.equals("Bearer local0")) { send(x,401,"{}"); return; }
        }
        switch(route) {
            case AUTHORIZE: {
                Map<String,String> q=query(x.getRequestURI().getRawQuery());
                require("code".equals(q.get("response_type")) && "S256".equals(q.get("code_challenge_method")));
                require(RESOURCE.equals(q.get("resource")) && q.get("scope").contains(DIRECT));
                require(q.get("ext_agent_host_id").matches("urn:uuid:[a-f0-9-]{36}"));
                host=q.get("ext_agent_host_id");
                consent="consent".equals(q.get("prompt"));
                require("openid profile email offline_access resource.invoke chatgpt.tokens.use.direct".equals(q.get("scope")));
                initial="dynamic_agent_client".equals(q.get("client_id"));
                if (initial) require(!consent);
                if (initial) require("ClickPulse".equals(q.get("agent_name_hint")));
                else { require(ID.equals(q.get("client_id")) && !q.containsKey("agent_name_hint")); again++; }
                nonce=q.get("nonce");
                challenge=q.get("code_challenge");
                callback=q.get("redirect_uri");
                require(callback.matches("http://127\\.0\\.0\\.1:[0-9]+/auth/callback"));
                String redirect=callback+"?state="+q.get("state")+
                    (mode.equals("deny") ? "&error=access_denied" : "&code=temporary"+
                    (mode.equals("mismatch") ? "&client_id=oaiapp_wrong" :
                        mode.equals("missing") || !initial ? "" : "&client_id="+ID));
                x.getResponseHeaders().set("Location",redirect);
                x.sendResponseHeaders(302,-1);
                break;
            }
            case "/api/accounts/oauth/token": {
                Map<String,String> form=query(body);
                require(ID.equals(form.get("client_id")) && RESOURCE.equals(form.get("resource")) &&
                        !form.containsKey("client_secret") && !form.containsKey("scope"));
                boolean rotate="refresh_token".equals(form.get("grant_type"));
                if (rotate) {
                    require(form.get("refresh_token").equals("rotate"+refresh));
                    refresh++;
                    if (mode.equals("invalid")) { send(x,400,obj("error","invalid_grant")); break; }
                } else {
                    require(callback.equals(form.get("redirect_uri")) && "temporary".equals(form.get("code")));
                    String hash=b64(MessageDigest.getInstance("SHA-256").digest(
                            form.get("code_verifier").getBytes(StandardCharsets.US_ASCII)));
                    require(challenge.equals(hash));
                    exchanges++;
                }
                JSONObject t=obj("access_token","local"+refresh,"refresh_token","rotate"+refresh,
                        "token_type","Bearer","expires_in",3600);
                if (!rotate) t.put("id_token",jwt());
                if (!rotate || mode.equals("scope")) t.put("scope",mode.equals("scope")?DIRECT+".bad":DIRECT);
                send(x,200,t); break;
            }
            case "/.well-known/jwks.json": {
                RSAPublicKey pub=(RSAPublicKey)keys.getPublic();
                send(x,200,obj("keys",new JSONArray().put(obj("kty","RSA","kid","local","alg","RS256",
                    "e",b64(pub.getPublicExponent().toByteArray()),"n",b64(pub.getModulus().toByteArray())))));
                break;
            }
            case "/.well-known/openid-configuration":
                send(x,200,obj("revocation_endpoint",w.auth+"/api/accounts/oauth/revoke")); break;
            case "/api/accounts/oauth/revoke": {
                Map<String,String> form=query(body);
                require(ID.equals(form.get("client_id")) && "refresh_token".equals(form.get("token_type_hint")) &&
                        form.get("token").startsWith("rotate"));
                revoke++;
                send(x,mode.equals("revokeFail")?503:200,"");
                break;
            }
            case "/v1/models":
                send(x,200,obj("models",new JSONArray()
                    .put(obj("slug","hidden","visibility","hide"))
                    .put(obj("slug","fast","display_name","Fast","visibility","list"))
                    .put(obj("slug","large","display_name","Large","visibility","list")),
                    "data",new JSONArray().put(obj("id","gpt-mock")))); break;
            case "/v1/responses": {
                requests++;
                JSONObject r=new JSONObject(body);
                require(r.getBoolean("stream") && !r.getBoolean("store") && r.length()==5 &&
                        r.getString("model").matches("fast|large|gpt-mock") && r.has("instructions"));
                JSONObject msg=new JSONObject(r.getJSONArray("input").getJSONObject(0).getString("content"));
                require(!body.matches("(?s).*(홍길동|010[- .]|테스트로|secretpayload|@example|123456789).*"));
                if (mode.equals("limit")) { send(x,429,obj("error",obj("code","subscription_sharing_usage_limit_exceeded"))); break; }
                if (mode.equals("notEligible")) { send(x,403,obj("error",obj("code","subscription_sharing_user_not_eligible"))); break; }
                if (mode.equals("busy")) { send(x,503,"{}"); break; }
                require(msg.length()==1 && msg.get("say") instanceof String && r.getJSONArray("input").length()==1);
                lastNote=msg.getString("say");
                String answer=obj("text","오늘 출고합니다.").toString();
                if (mode.equals("evil")) answer="{\"do\":[[\"tap\",5]]}";
                String part=event(obj("type","response.output_text.delta","delta",answer));
                String end=event(obj("type","response.completed","response",obj("status","completed")));
                if (mode.equals("cut")) end="data: [DONE]\n\n";
                if (mode.equals("late")) end=event(obj("type","response.failed","response",
                        obj("error",obj("code","subscription_sharing_usage_limit_exceeded"))));
                x.getResponseHeaders().set("Content-Type","text/event-stream");
                send(x,200,part+end); break;
            }
            default: send(x,404,"");
        }
    }
    public static void main(String[] args) throws Exception {
        MockOpenAI m=new MockOpenAI(Integer.parseInt(args[0]));
        System.out.println("Local fixture ready on "+m.w.auth);
    }
}

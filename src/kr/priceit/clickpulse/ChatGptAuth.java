package kr.priceit.clickpulse;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.json.*;
import static kr.priceit.clickpulse.Wire.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

final class ChatGptAuth {
    interface Vault {
        JSONObject read() throws Exception;
        void save(JSONObject record) throws Exception;
    }
    interface Browser { void open(String url) throws Exception; }
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final String DIRECT="chatgpt.tokens.use.direct";
    private static final String REQUESTED="openid profile email offline_access resource.invoke "+DIRECT;
    private final Vault vault;
    final Wire wire;
    private Callback pending;
    private long generation;
    private boolean signingIn;
    ChatGptAuth(Vault v, Wire w) { vault=v; wire=w; }
    private static String b64(byte[] data) { return Base64.getUrlEncoder().withoutPadding().encodeToString(data); }
    private static String random() {
        byte[] bytes=new byte[32]; RANDOM.nextBytes(bytes); return b64(bytes);
    }
    private static boolean allowed(String scopes) {
        return Arrays.asList(scopes.trim().split("\\s+")).contains(DIRECT);
    }
    synchronized boolean signedIn() throws Exception {
        JSONObject v=vault.read();
        return v.has("refresh_token") && allowed(v.optString("scope"));
    }
    synchronized void cancel() {
        generation++;
        if (pending!=null) try { pending.close(); } catch (IOException ignored) {}
    }
    void signIn(Browser browser, boolean another, int timeoutMs) throws Exception {
        final JSONObject saved;
        final long epoch;
        synchronized(this) {
            if (signingIn) throw new Failure(CANCEL);
            saved=vault.read();
            if (!saved.has("host")) vault.save(saved.put("host","urn:uuid:"+UUID.randomUUID()));
            epoch=++generation;
            signingIn=true;
        }
        try (Callback listener=new Callback()) {
            synchronized(this) {
                if (epoch!=generation) throw new Failure(CANCEL);
                pending=listener;
            }
            String state=random(),nonce=random(),verifier=random();
            String challenge=b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            boolean first=another || !saved.has("client_id");
            String id=first ? "dynamic_agent_client" : saved.getString("client_id");
            String args=encode("client_id",id,"ext_agent_host_id",saved.getString("host"),
                    "response_type","code","redirect_uri",listener.uri,"scope",REQUESTED,"resource",RESOURCE,
                    "state",state,"nonce",nonce,"code_challenge_method","S256","code_challenge",challenge);
            if (!first && saved.optBoolean("needsConsent"))
                args+="&"+encode("prompt","consent");
            if (first) args+="&"+encode("agent_name_hint","ClickPulse");
            if (!first && saved.has("id_token")) args+="&"+encode("id_token_hint",saved.getString("id_token"));
            browser.open(wire.auth+AUTHORIZE+"?"+args);
            Map<String,String> q=listener.receive(state,timeoutMs);
            listener.close();
            if (q.containsKey("error")) {
                boolean declined="access_denied".equals(q.get("error"));
                synchronized(this) {
                    if (declined && !first && !saved.has("refresh_token") && epoch==generation)
                        vault.save(saved.put("needsConsent",true));
                }
                throw new Failure(declined ? CANCEL : LOGIN);
            }
            if (first) id=q.get("client_id");
            else if (q.containsKey("client_id") && !id.equals(q.get("client_id"))) throw new Failure(IDENTITY);
            if (id==null || !id.matches("oaiapp_[A-Za-z0-9_-]{1,256}") ||
                    q.get("code")==null || q.get("code").isEmpty()) throw new Failure(IDENTITY);
            synchronized(this) { if (epoch!=generation) throw new Failure(CANCEL); }
            JSONObject result;
            try {
                result=token(encode("grant_type","authorization_code","client_id",id,
                    "code",q.get("code"),"code_verifier",verifier,"redirect_uri",listener.uri,"resource",RESOURCE));
            } catch (Failure e) {
                synchronized(this) {
                    if (epoch==generation && first && e.reason==LOGIN && !saved.has("client_id"))
                        vault.save(obj("host",saved.getString("host"),"client_id",id));
                }
                throw e;
            }
            String sub=Identity.verify(result.getString("id_token"),id,nonce,
                    first ? null : saved.optString("sub",null),wire);
            JSONObject account=obj("host",saved.getString("host"),"client_id",id,"sub",sub);
            synchronized(this) {
                if (epoch!=generation) throw new Failure(CANCEL);
                if (!allowed(result.optString("scope"))) {
                    if (!saved.has("refresh_token") || !first) vault.save(account.put("needsConsent",true));
                    throw new Failure(SCOPE);
                }
                store(account,result);
            }
        } finally {
            synchronized(this) { pending=null; signingIn=false; }
        }
    }
    private JSONObject token(String form) throws Exception {
        Reply reply=wire.request(wire.auth+"/api/accounts/oauth/token",null,form,false);
        if (reply.status!=200) {
            String err="";
            try { err=new JSONObject(reply.body).optString("error"); } catch (JSONException ignored) {}
            if (err.matches("invalid_grant|invalid_refresh_token|token_expired|refresh_token_(expired|invalidated|reused)"))
                throw new Failure(LOGIN);
            if ("invalid_client".equals(err)) throw new Failure(CONFIG);
            throw Failure.api(reply.status,null);
        }
        return reply.json();
    }
    private void store(JSONObject account,JSONObject token) throws Exception {
        String scope=token.optString("scope",account.optString("scope"));
        if (!allowed(scope)) throw new Failure(SCOPE);
        long ttl=token.optLong("expires_in",0);
        if (!"Bearer".equalsIgnoreCase(token.optString("token_type")) || ttl<=0 || ttl>31536000 ||
                !token.optString("access_token").matches("[!-~]+") ||
                !token.optString("refresh_token",account.optString("refresh_token")).matches("[!-~]+"))
            throw new Failure(IDENTITY);
        for (String k:new String[]{"id_token","refresh_token","access_token"})
            if (token.has(k)) account.put(k,token.getString(k));
        vault.save(account.put("scope",scope).put("expires",System.currentTimeMillis()/1000+ttl));
    }
    private JSONObject registration(JSONObject v) throws Exception {
        return obj("host",v.optString("host",null),"sub",v.optString("sub",null),"client_id",v.optString("client_id",null));
    }
    synchronized String bearer(String failedBearer) throws Exception {
        JSONObject v=vault.read();
        if (!v.has("refresh_token")) throw new Failure(LOGIN);
        if (!allowed(v.optString("scope"))) throw new Failure(SCOPE);
        if (v.getLong("expires")>System.currentTimeMillis()/1000+60 &&
                !v.getString("access_token").equals(failedBearer)) return v.getString("access_token");
        try {
            JSONObject result=token(encode("grant_type","refresh_token","client_id",v.getString("client_id"),
                    "refresh_token",v.getString("refresh_token"),"resource",RESOURCE));
            if (result.has("id_token")) Identity.verify(result.getString("id_token"),v.getString("client_id"),
                    null,v.getString("sub"),wire);
            store(v,result);
            return v.getString("access_token");
        } catch (Failure e) {
            if (e.reason==SCOPE) vault.save(registration(v).put("needsConsent",true));
            else if (e.reason==LOGIN || e.reason==IDENTITY) vault.save(registration(v));
            throw e;
        }
    }
    boolean signOut() throws Exception {
        JSONObject v;
        synchronized(this) {
            cancel();
            v=vault.read();
            vault.save(registration(v));
        }
        if (!v.has("refresh_token")) return true;
        try {
            String endpoint=wire.request(wire.auth+"/.well-known/openid-configuration",null,null,false)
                    .json().getString("revocation_endpoint");
            if (!endpoint.equals(wire.auth+"/api/accounts/oauth/revoke")) return false;
            return wire.request(endpoint,null,encode("token",v.getString("refresh_token"),
                    "token_type_hint","refresh_token","client_id",v.getString("client_id")),false).status==200;
        } catch (Exception e) { return false; }
    }
}

package kr.priceit.clickpulse;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class Wire {
    static final String ISSUER = "https://auth.openai.com";
    static final String RESOURCE = "https://api.openai.com/v1";
    static final String AUTHORIZE = "/api/accounts/authorize";
    final String auth, api;

    Wire() { auth = ISSUER; api = RESOURCE; }

    // Test endpoints are confined to this process's host. No endpoint settings in the app.
    Wire(int port) {
        auth = "http://127.0.0.1:" + port;
        api = auth + "/v1";
    }
    static String encode(String... fields) throws IOException {
        StringJoiner join = new StringJoiner("&");
        for (int i=0; i<fields.length; i+=2)
            join.add(URLEncoder.encode(fields[i], "UTF-8")+"="+URLEncoder.encode(fields[i+1], "UTF-8"));
        return join.toString();
    }
    static Map<String,String> query(String value) throws IOException {
        Map<String,String> m = new HashMap<>();
        for (String p : value.split("&")) {
            int i = p.indexOf('=');
            if (i <= 0 || m.put(URLDecoder.decode(p.substring(0,i),"UTF-8"),
                    URLDecoder.decode(p.substring(i+1),"UTF-8")) != null)
                throw new Failure(Failure.Reason.IDENTITY);
        }
        return m;
    }
    static JSONObject obj(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i=0;i<pairs.length;i+=2) o.put((String)pairs[i],pairs[i+1]);
        return o;
    }
    static final class Reply {
        final int status;
        final String body;
        Reply(int status, String body) { this.status=status; this.body=body; }
        JSONObject json() throws Exception {
            if (status!=200) {
                JSONObject error=null;
                try { error=new JSONObject(body).optJSONObject("error"); } catch (Exception ignored) {}
                throw Failure.api(status,error);
            }
            return new JSONObject(body);
        }
    }
    Reply request(String url, String bearer, String body, boolean stream) throws Exception {
        if (!(url.startsWith(auth+"/") || url.startsWith(api+"/")) ||
                (bearer!=null && !url.startsWith(api+"/"))) throw new Failure(Failure.Reason.IDENTITY);
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(stream ? 32000 : 12000);
            c.setRequestProperty("Accept", stream ? "text/event-stream" : "application/json");
            if (bearer!=null) c.setRequestProperty("Authorization","Bearer "+bearer);
            if (body!=null) {
                byte[] data=body.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", stream ? "application/json" : "application/x-www-form-urlencoded");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(data.length);
                try (OutputStream out=c.getOutputStream()) { out.write(data); }
            }
            int status=c.getResponseCode();
            if (status>=300 && status<400) throw new Failure(Failure.Reason.IDENTITY);
            try (InputStream in=status>=400 ? c.getErrorStream() : c.getInputStream()) {
                if (in==null) return new Reply(status,"");
                if (status==200 && stream) return new Reply(status,ResponsesBrain.readEvents(in));
                ByteArrayOutputStream buf=new ByteArrayOutputStream();
                byte[] block=new byte[4096];
                for (int n;(n=in.read(block))!=-1;) {
                    if (buf.size()+n>2097152) throw new Failure(Failure.Reason.INCOMPLETE);
                    buf.write(block,0,n);
                }
                return new Reply(status,buf.toString("UTF-8"));
            }
        } finally { c.disconnect(); }
    }
}

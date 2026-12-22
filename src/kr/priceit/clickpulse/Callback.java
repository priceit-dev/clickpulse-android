package kr.priceit.clickpulse;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static kr.priceit.clickpulse.Failure.Reason.*;

final class Callback implements Closeable {
    private final ServerSocket server;
    final String uri;
    Callback() throws IOException {
        server=new ServerSocket(0,6,InetAddress.getByName("127.0.0.1"));
        uri="http://127.0.0.1:"+server.getLocalPort()+"/auth/callback";
    }
    @Override public void close() throws IOException { server.close(); }
    private static String line(InputStream in) throws IOException {
        StringBuilder b=new StringBuilder();
        while (b.length()<16384) {
            int n=in.read();
            if (n<0) throw new EOFException();
            if (n=='\n') return b.toString().trim();
            if (n>127) throw new IOException();
            b.append((char)n);
        }
        throw new IOException();
    }
    private static void respond(Socket socket, boolean valid) {
        String page="<!doctype html><html lang=ko><meta charset=utf-8><meta name=viewport content=\"width=device-width, initial-scale=1\"><title>ClickPulse</title><h2>ClickPulse</h2><p>"+
                (valid ? "앱으로 돌아가 로그인 결과를 확인해 주세요." : "유효한 로그인 요청이 아닙니다.")+"</p></html>";
        byte[] body=page.getBytes(StandardCharsets.UTF_8);
        try {
            OutputStream out=socket.getOutputStream();
            out.write(("HTTP/1.1 "+(valid ? "200 OK" : "400 Bad Request")+
                "\r\nConnection: close\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n"+
                "Content-Security-Policy: default-src 'none'; frame-ancestors 'none'\r\n"+
                "Content-Type: text/html; charset=utf-8\r\nContent-Length: "+body.length+"\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
            out.write(body);
            out.flush();
        } catch (IOException ignored) { /* a browser can close after sending a valid callback */ }
    }
    Map<String,String> receive(String state,int timeoutMs) throws IOException {
        long end=System.nanoTime()+timeoutMs*1000000L;
        while (!server.isClosed()) {
            long left=(end-System.nanoTime())/1000000;
            if (left<=0) throw new Failure(TIMEOUT);
            server.setSoTimeout((int)left);
            try (Socket s=server.accept()) {
                s.setSoTimeout((int)Math.min(1800,left));
                try {
                    InputStream in=new BufferedInputStream(s.getInputStream());
                    String[] first=line(in).split(" ");
                    if (first.length!=3 || !"GET".equals(first[0]) ||
                            !first[1].startsWith("/auth/callback?")) throw new IOException();
                    int hosts=0;
                    for (int n=0;;n++) {
                        if (n>80 || System.nanoTime()>end) throw new IOException();
                        String h=line(in);
                        if (h.isEmpty()) break;
                        if (h.regionMatches(true,0,"Host:",0,5)) {
                            if (!h.substring(5).trim().equals("127.0.0.1:"+server.getLocalPort())) throw new IOException();
                            hosts++;
                        }
                    }
                    Map<String,String> q=Wire.query(first[1].substring(first[1].indexOf('?')+1));
                    if (hosts!=1 || !state.equals(q.get("state"))) throw new IOException();
                    respond(s,true);
                    return q;
                } catch (IOException | IllegalArgumentException e) {
                    respond(s,false);
                }
            } catch (SocketTimeoutException e) { throw new Failure(TIMEOUT); }
            catch (SocketException e) { if (server.isClosed()) throw new Failure(CANCEL); }
        }
        throw new Failure(CANCEL);
    }
}

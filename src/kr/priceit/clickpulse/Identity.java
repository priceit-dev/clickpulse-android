package kr.priceit.clickpulse;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import org.json.*;
import static kr.priceit.clickpulse.Failure.Reason.IDENTITY;

final class Identity {
    static void require(boolean ok) throws Failure { if (!ok) throw new Failure(IDENTITY); }
    private static byte[] bytes(String s) {
        return Base64.getUrlDecoder().decode(s);
    }
    private static JSONObject decode(String s) throws Exception {
        return new JSONObject(new String(bytes(s),StandardCharsets.UTF_8));
    }
    static String verify(String token, String audience, String nonce, String previous, Wire w) throws Exception {
        try {
            String[] parts=token.split("\\.",-1);
            require(parts.length==3 && token.length()<=65536);
            JSONObject header=decode(parts[0]);
            require("RS256".equals(header.getString("alg")) && !header.has("crit"));
            String kid=header.getString("kid");
            require(!kid.isEmpty());
            JSONArray keys=w.request(w.auth+"/.well-known/jwks.json",null,null,false).json().getJSONArray("keys");
            PublicKey key=null;
            for (int i=0;i<keys.length();i++) {
                JSONObject jwk=keys.getJSONObject(i);
                if (!kid.equals(jwk.optString("kid"))) continue;
                require(key==null && "RSA".equals(jwk.getString("kty")) &&
                        "sig".equals(jwk.optString("use","sig")) && "RS256".equals(jwk.optString("alg","RS256")));
                BigInteger n=new BigInteger(1,bytes(jwk.getString("n")));
                require(n.bitLength()>=2048 && n.bitLength()<=8192);
                key=KeyFactory.getInstance("RSA").generatePublic(new RSAPublicKeySpec(n,
                        new BigInteger(1,bytes(jwk.getString("e")))));
            }
            require(key!=null);
            Signature verifier=Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update((parts[0]+"."+parts[1]).getBytes(StandardCharsets.US_ASCII));
            require(verifier.verify(bytes(parts[2])));
            JSONObject claims=decode(parts[1]);
            long now=System.currentTimeMillis()/1000;
            require(Wire.ISSUER.equals(claims.get("iss")) && claims.get("exp") instanceof Number &&
                    claims.getLong("exp")>now && claims.optLong("nbf",0)<=now && claims.optLong("iat",0)<=now+60);
            Object aud=claims.get("aud");
            if (aud instanceof JSONArray) {
                JSONArray a=(JSONArray)aud;
                boolean present=false;
                for (int i=0;i<a.length();i++) present|=audience.equals(a.get(i));
                require(present && (a.length()==1 || audience.equals(claims.optString("azp"))));
            } else require(audience.equals(aud));
            require(!claims.has("azp") || audience.equals(claims.get("azp")));
            if (nonce!=null) require(nonce.equals(claims.get("nonce")));
            require(claims.get("sub") instanceof String);
            String subject=claims.getString("sub");
            require(!subject.isEmpty() && (previous==null || previous.equals(subject)));
            return subject;
        } catch (Failure e) { throw e; }
        catch (Exception e) { throw new Failure(IDENTITY); }
    }
}

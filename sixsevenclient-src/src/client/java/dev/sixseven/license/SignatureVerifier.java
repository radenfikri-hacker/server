package dev.sixseven.license;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

public final class SignatureVerifier {
   private SignatureVerifier() {
   }

   public static boolean verify(String payload, String signatureB64) {
      try {
         byte[] spki = Base64.getDecoder().decode("MCowBQYDK2VwAyEAa6aX+8WvSJ6wNEavdSaO0TmlOEO2b0rN5GPGYz6prqM=");
         PublicKey pk = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(spki));
         Signature sig = Signature.getInstance("Ed25519");
         sig.initVerify(pk);
         sig.update(payload.getBytes(StandardCharsets.UTF_8));
         return sig.verify(Base64.getDecoder().decode(signatureB64));
      } catch (Throwable var5) {
         return false;
      }
   }
}

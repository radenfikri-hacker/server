package dev.sixseven.license;

import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class CryptoBox {
   private CryptoBox() {
   }

   public static byte[] decrypt(byte[] blob, byte[] key) throws Exception {
      byte[] iv = Arrays.copyOfRange(blob, 0, 12);
      byte[] ctAndTag = Arrays.copyOfRange(blob, 12, blob.length);
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(2, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
      return cipher.doFinal(ctAndTag);
   }
}

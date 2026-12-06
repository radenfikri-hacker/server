package dev.sixseven.license;

import java.io.InputStream;

public final class EncryptedClassLoader extends ClassLoader {
   private final byte[] key;

   public EncryptedClassLoader(ClassLoader parent, byte[] key) {
      super(parent);
      this.key = key;
   }

   @Override
   protected Class<?> findClass(String name) throws ClassNotFoundException {
      String path = "assets/sixsevenclient/enc/" + name.replace('.', '/') + ".bin";

      try {
         Class var5;
         try (InputStream in = this.getParent().getResourceAsStream(path)) {
            if (in == null) {
               throw new ClassNotFoundException(name);
            }

            byte[] classBytes = CryptoBox.decrypt(in.readAllBytes(), this.key);
            var5 = this.defineClass(name, classBytes, 0, classBytes.length);
         }

         return var5;
      } catch (ClassNotFoundException var8) {
         throw var8;
      } catch (Exception var9) {
         throw new ClassNotFoundException(name, var9);
      }
   }
}

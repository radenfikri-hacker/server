package dev.sixseven.license;

public class LicenseException extends RuntimeException {
   public LicenseException(String message) {
      super("67Client license: " + message);
   }

   public LicenseException(String message, Throwable cause) {
      super("67Client license: " + message, cause);
   }
}

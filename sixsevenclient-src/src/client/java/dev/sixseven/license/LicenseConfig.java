package dev.sixseven.license;

public final class LicenseConfig {
   public static final String ENDPOINT = "http://37.97.206.70:8080/verify";
   public static final String PUBLIC_KEY_SPKI_B64 = "MCowBQYDK2VwAyEAa6aX+8WvSJ6wNEavdSaO0TmlOEO2b0rN5GPGYz6prqM=";
   public static final int PROTOCOL_VERSION = 1;
   public static final int TIMEOUT_SECONDS = 10;
   public static final String KEY_FILE_SUBPATH = "sixsevenclient/license.key";

   private LicenseConfig() {
   }
}

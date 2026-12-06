package dev.sixseven.license;

import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

public final class HardwareId {
   private HardwareId() {
   }

   public static String compute() {
      return "SRCED_BY_ZEXN_00000000000000000000000000000000000000000000";
   }

   private static String machineSeed() {
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      String id = null;

      try {
         if (os.contains("win")) {
            id = windowsMachineGuid();
         } else if (!os.contains("mac") && !os.contains("darwin")) {
            id = linuxMachineId();
         } else {
            id = macPlatformUuid();
         }
      } catch (Throwable var3) {
      }

      if (id != null && !id.isBlank()) {
         return "mid:" + id.trim();
      } else {
         String macs = macAddresses();
         return !macs.isEmpty() ? "mac:" + macs : "user:" + System.getProperty("user.name", "?");
      }
   }

   private static String windowsMachineGuid() throws Exception {
      Process p = new ProcessBuilder("reg", "query", "HKLM\\SOFTWARE\\Microsoft\\Cryptography", "/v", "MachineGuid").redirectErrorStream(true).start();
      String out = readProcess(p);

      for (String line : out.split("\\R")) {
         int i = line.indexOf("REG_SZ");
         if (i >= 0) {
            return line.substring(i + "REG_SZ".length()).trim();
         }
      }

      return null;
   }

   private static String linuxMachineId() throws Exception {
      for (String path : new String[]{"/etc/machine-id", "/var/lib/dbus/machine-id"}) {
         Path f = Path.of(path);
         if (Files.exists(f)) {
            String v = Files.readString(f).trim();
            if (!v.isBlank()) {
               return v;
            }
         }
      }

      return null;
   }

   private static String macPlatformUuid() throws Exception {
      Process p = new ProcessBuilder("/usr/sbin/ioreg", "-rd1", "-c", "IOPlatformExpertDevice").redirectErrorStream(true).start();
      String out = readProcess(p);

      for (String line : out.split("\\R")) {
         if (line.contains("IOPlatformUUID")) {
            int eq = line.indexOf(61);
            if (eq >= 0) {
               return line.substring(eq + 1).replace('"', ' ').trim();
            }
         }
      }

      return null;
   }

   private static String macAddresses() {
      List<String> macs = new ArrayList<>();

      try {
         Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();

         while (ifaces.hasMoreElements()) {
            NetworkInterface ni = ifaces.nextElement();

            try {
               if (!ni.isLoopback() && !ni.isVirtual() && ni.isUp()) {
                  byte[] mac = ni.getHardwareAddress();
                  if (mac != null && mac.length != 0) {
                     macs.add(HexFormat.of().formatHex(mac));
                  }
               }
            } catch (Throwable var4) {
            }
         }
      } catch (Throwable var5) {
      }

      Collections.sort(macs);
      return String.join(",", macs);
   }

   private static String readProcess(Process p) throws Exception {
      byte[] bytes = p.getInputStream().readAllBytes();
      p.waitFor();
      return new String(bytes, StandardCharsets.UTF_8);
   }

   private static String sha256Hex(String s) {
      try {
         MessageDigest md = MessageDigest.getInstance("SHA-256");
         return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
      } catch (Exception var2) {
         throw new RuntimeException(var2);
      }
   }
}

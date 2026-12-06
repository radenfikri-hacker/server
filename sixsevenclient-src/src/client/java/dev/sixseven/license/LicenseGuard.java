package dev.sixseven.license;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

public final class LicenseGuard {
   private static final SecureRandom RNG = new SecureRandom();

   private LicenseGuard() {
   }

   public static byte[] enforce(Logger log) {
      return null;
   }

   private static byte[] check(Logger log) throws Exception {
      String key = readKey();
      String hwid = HardwareId.compute();
      String nonce = randomNonce();
      String endpoint = System.getProperty("sixseven.license.endpoint", "http://37.97.206.70:8080/verify");
      JsonObject reqBody = new JsonObject();
      reqBody.addProperty("key", key);
      reqBody.addProperty("hwid", hwid);
      reqBody.addProperty("nonce", nonce);
      reqBody.addProperty("version", 1);
      HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10L)).build();
      HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint))
         .timeout(Duration.ofSeconds(10L))
         .header("content-type", "application/json")
         .POST(BodyPublishers.ofString(reqBody.toString(), StandardCharsets.UTF_8))
         .build();

      HttpResponse<String> resp;
      try {
         resp = http.send(request, BodyHandlers.ofString(StandardCharsets.UTF_8));
      } catch (Exception var16) {
         throw new LicenseException("could not reach the license server — check your connection.", var16);
      }

      if (resp.statusCode() != 200) {
         throw new LicenseException("license server returned HTTP " + resp.statusCode() + ".");
      } else {
         JsonObject envelope = JsonParser.parseString(resp.body()).getAsJsonObject();
         String payload = envelope.get("payload").getAsString();
         String signature = envelope.get("signature").getAsString();
         if (!SignatureVerifier.verify(payload, signature)) {
            throw new LicenseException("response signature invalid — possible tampering.");
         } else {
            JsonObject p = JsonParser.parseString(payload).getAsJsonObject();
            if (!nonce.equals(optString(p, "nonce"))) {
               throw new LicenseException("nonce mismatch — replayed response.");
            } else if (!hwid.equals(optString(p, "hwid"))) {
               throw new LicenseException("hwid mismatch in response.");
            } else {
               String status = optString(p, "status");
               if (!"ALLOW".equals(status)) {
                  throw new LicenseException(humanReason(optString(p, "reason")));
               } else {
                  if (p.has("expires_at") && !p.get("expires_at").isJsonNull()) {
                     long exp = p.get("expires_at").getAsLong();
                     if (exp < System.currentTimeMillis()) {
                        throw new LicenseException("license expired.");
                     }
                  }

                  String tier = optString(p, "tier");
                  log.info("[license] verified OK (tier={})", tier == null ? "?" : tier);
                  String contentKey = optString(p, "content_key");
                  return contentKey == null ? null : Base64.getDecoder().decode(contentKey);
               }
            }
         }
      }
   }

   private static String humanReason(String reason) {
      if (reason == null) {
         return "license denied.";
      } else {
         return switch (reason) {
            case "hwid_mismatch" -> "this device is not authorized for your license. Reset your HWID via Discord.";
            case "expired" -> "your license has expired.";
            case "revoked" -> "your license was revoked.";
            case "banned" -> "your license is banned.";
            case "invalid_key" -> "invalid license key.";
            default -> "license denied (" + reason + ").";
         };
      }
   }

   private static String readKey() {
      String prop = System.getProperty("sixseven.license.key");
      if (prop != null && !prop.isBlank()) {
         return prop.trim();
      } else {
         try (InputStream in = LicenseGuard.class.getClassLoader().getResourceAsStream("assets/sixsevenclient/build.json")) {
            if (in != null) {
               JsonObject o = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
               String k = optString(o, "license_key");
               if (k != null && !k.isBlank() && !k.equals("OWNER")) {
                  return k.trim();
               }
            }
         } catch (Exception var8) {
         }

         Path file = FabricLoader.getInstance().getConfigDir().resolve("sixsevenclient/license.key");

         try {
            if (Files.exists(file)) {
               String k = Files.readString(file, StandardCharsets.UTF_8).trim();
               if (!k.isBlank()) {
                  return k;
               }
            }
         } catch (Exception var5) {
         }

         throw new LicenseException("no license key found. Put your key in " + file);
      }
   }

   private static String randomNonce() {
      byte[] b = new byte[16];
      RNG.nextBytes(b);
      return HexFormat.of().formatHex(b);
   }

   private static String optString(JsonObject o, String k) {
      return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
   }
}

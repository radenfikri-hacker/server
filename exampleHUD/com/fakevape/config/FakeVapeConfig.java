package com.fakevape.config;

import com.fakevape.util.ColorUtil;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;

public class FakeVapeConfig {
   private static final FakeVapeConfig INSTANCE = new FakeVapeConfig();
   private static final Gson GSON = (new GsonBuilder()).setPrettyPrinting().create();
   private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("fakevape.json");
   public static final float MIN_SIZE = 0.5F;
   public static final float MAX_SIZE = 2.0F;
   public boolean enabled = true;
   public ColorMode colorMode;
   public float hue;
   public float sat;
   public float rainbowSpeed;
   public float rainbowSpread;
   public float size;
   public float moduleSize;
   public float posX;
   public float posY;
   public SortMode sortMode;
   public List<String> modules;

   public static FakeVapeConfig get() {
      return INSTANCE;
   }

   private FakeVapeConfig() {
      this.colorMode = ColorMode.RAINBOW;
      this.hue = 0.83F;
      this.sat = 0.85F;
      this.rainbowSpeed = 0.35F;
      this.rainbowSpread = 0.05F;
      this.size = 1.0F;
      this.moduleSize = 1.0F;
      this.posX = 1.0F;
      this.posY = 0.0F;
      this.sortMode = SortMode.CUSTOM;
      this.modules = new ArrayList();
      this.resetModules();
   }

   public void resetModules() {
      this.modules = new ArrayList(List.of("Killaura", "Trajectories", "AutoClicker", "NameTags", "AutoArmor", "ChestStealer", "AimAssist", "FastPlace", "Fullbright", "HitBoxes", "ItemESP", "Velocity", "Chams", "Reach", "Sprint", "Strafe", "Timer"));
   }

   public int staticColor() {
      return ColorUtil.hsv(this.hue, this.sat, 1.0F);
   }

   public List<String> sortedModules() {
      List<String> out = new ArrayList(this.modules);
      switch (this.sortMode) {
         case AZ:
            out.sort(String.CASE_INSENSITIVE_ORDER);
            break;
         case ZA:
            out.sort(String.CASE_INSENSITIVE_ORDER);
            Collections.reverse(out);
            break;
         case LENGTH:
            out.sort((a, b) -> Integer.compare(b.length(), a.length()));
      }

      return out;
   }

   public void load() {
      try {
         if (!Files.exists(PATH, new LinkOption[0])) {
            this.save();
            return;
         }

         Data d = (Data)GSON.fromJson(Files.readString(PATH), Data.class);
         if (d == null) {
            return;
         }

         this.enabled = d.enabled;
         this.colorMode = (ColorMode)parseEnum(d.colorMode, ColorMode.class, this.colorMode);
         this.sortMode = (SortMode)parseEnum(d.sortMode, SortMode.class, this.sortMode);
         this.hue = d.hue;
         this.sat = d.sat;
         this.rainbowSpeed = d.rainbowSpeed;
         if (d.rainbowSpread > 0.0F) {
            this.rainbowSpread = d.rainbowSpread;
         }

         if (d.size > 0.0F) {
            this.size = Math.max(0.5F, Math.min(2.0F, d.size));
         }

         if (d.moduleSize > 0.0F) {
            this.moduleSize = Math.max(0.5F, Math.min(2.0F, d.moduleSize));
         }

         this.posX = Math.max(0.0F, Math.min(1.0F, d.posX));
         this.posY = Math.max(0.0F, Math.min(1.0F, d.posY));
         if (d.modules != null) {
            this.modules = new ArrayList(d.modules);
         }
      } catch (Exception var2) {
      }

   }

   public void save() {
      try {
         Data d = new Data();
         d.enabled = this.enabled;
         d.colorMode = this.colorMode.name();
         d.sortMode = this.sortMode.name();
         d.hue = this.hue;
         d.sat = this.sat;
         d.rainbowSpeed = this.rainbowSpeed;
         d.rainbowSpread = this.rainbowSpread;
         d.size = this.size;
         d.moduleSize = this.moduleSize;
         d.posX = this.posX;
         d.posY = this.posY;
         d.modules = this.modules;
         if (PATH.getParent() != null) {
            Files.createDirectories(PATH.getParent());
         }

         Files.writeString(PATH, GSON.toJson(d));
      } catch (Exception var2) {
      }

   }

   private static <E extends Enum<E>> E parseEnum(String s, Class<E> cls, E def) {
      if (s == null) {
         return def;
      } else {
         try {
            return (E)Enum.valueOf(cls, s);
         } catch (Exception var4) {
            return def;
         }
      }
   }

   private static final class Data {
      boolean enabled = true;
      String colorMode;
      float hue;
      float sat;
      float rainbowSpeed;
      float rainbowSpread;
      float size;
      float moduleSize;
      float posX;
      float posY;
      String sortMode;
      List<String> modules;

      private Data() {
         this.colorMode = ColorMode.RAINBOW.name();
         this.hue = 0.83F;
         this.sat = 0.85F;
         this.rainbowSpeed = 0.35F;
         this.rainbowSpread = 0.05F;
         this.size = 1.0F;
         this.moduleSize = 1.0F;
         this.posX = 1.0F;
         this.posY = 0.0F;
         this.sortMode = SortMode.CUSTOM.name();
      }
   }
}

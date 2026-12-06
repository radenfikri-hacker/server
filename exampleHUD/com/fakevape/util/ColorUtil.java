package com.fakevape.util;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

public final class ColorUtil {
   private ColorUtil() {
   }

   public static float clamp01(float x) {
      return x < 0.0F ? 0.0F : (x > 1.0F ? 1.0F : x);
   }

   public static int hsv(float hue, float sat, float val) {
      float h = (hue % 1.0F + 1.0F) % 1.0F;
      return ARGB.opaque(Mth.hsvToRgb(h, clamp01(sat), clamp01(val)));
   }

   public static float rainbowBase(float speed) {
      double cps = 0.05 + 0.95 * (double)clamp01(speed);
      double t = (double)System.currentTimeMillis() / (double)1000.0F * cps;
      return (float)(t - Math.floor(t));
   }
}

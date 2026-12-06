package com.fakevape.config;

public enum ColorMode {
   STATIC("Static"),
   RAINBOW("Rainbow");

   public final String label;

   private ColorMode(String label) {
      this.label = label;
   }

   public ColorMode next() {
      return this == STATIC ? RAINBOW : STATIC;
   }

   // $FF: synthetic method
   private static ColorMode[] $values() {
      return new ColorMode[]{STATIC, RAINBOW};
   }
}

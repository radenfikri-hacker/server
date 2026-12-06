package com.fakevape.config;

public enum SortMode {
   CUSTOM("Custom"),
   AZ("A-Z"),
   ZA("Z-A"),
   LENGTH("Length");

   public final String label;

   private SortMode(String label) {
      this.label = label;
   }

   public SortMode next() {
      SortMode[] values = values();
      return values[(this.ordinal() + 1) % values.length];
   }

   // $FF: synthetic method
   private static SortMode[] $values() {
      return new SortMode[]{CUSTOM, AZ, ZA, LENGTH};
   }
}

package dev.sixseven.hud.components;

import dev.sixseven.hud.HudComponent;
import dev.sixseven.render.nanovg.NVGRenderer;
import dev.sixseven.theme.Theme;
import dev.sixseven.theme.ThemeManager;
import dev.sixseven.util.Colors;
import java.util.function.BooleanSupplier;

public class WatermarkHud extends HudComponent {
   private static final float HEIGHT = 30.0F;
   private static final float PAD = 13.0F;
   private static final float LOGO_SIZE = 18.0F;
   private static final float TEXT_SIZE = 14.0F;
   private final ThemeManager themes;

   public WatermarkHud(ThemeManager themes, BooleanSupplier visible) {
      super("67 src'ed", 0.006F, 0.01F, visible);
      this.themes = themes;
   }

   @Override
   public float measureWidth(NVGRenderer vg) {
      return 13.0F + vg.textWidth("67", 18.0F) + 7.0F + vg.textWidth("src'ed", 14.0F) + 13.0F;
   }

   @Override
   public float measureHeight(NVGRenderer vg) {
      return 30.0F;
   }

   @Override
   public void render(NVGRenderer vg, float x, float y, float w, float h) {
      Theme theme = this.themes.current();
      float cy = y + h / 2.0F;
      float breathe = (float)(0.5 + 0.5 * Math.sin(System.nanoTime() / 8.0E8));
      float drift = (float)(0.5 + 0.5 * Math.sin(System.nanoTime() / 4.8E8));
      int gradTop = Colors.lerp(theme.accentBright(), theme.accent(), drift);
      int gradBottom = Colors.lerp(theme.accent(), theme.accentBright(), drift);
      vg.glow(x, y, w, h, h / 2.0F, 8.0F, Colors.withAlpha(theme.accent(), 0.1F + 0.1F * breathe));
      vg.rectGradient(x, y, w, h, h / 2.0F, Colors.withAlpha(-15264995, 0.88F), Colors.withAlpha(-15856878, 0.88F), true);
      vg.rectOutline(x, y, w, h, h / 2.0F, 1.0F, Colors.withAlpha(Colors.lerp(theme.accent(), theme.accentBright(), breathe), 0.55F));
      float tx = x + 13.0F;
      vg.textGlow("67", tx, cy, 18.0F, Colors.withAlpha(theme.accent(), 0.45F + 0.3F * breathe));
      vg.textGradient("67", tx, cy, 18.0F, gradTop, gradBottom);
      tx += vg.textWidth("67", 18.0F) + 7.0F;
      vg.circle(tx - 4.5F, cy, 1.4F, Colors.withAlpha(theme.textMuted(), 0.8F));
      vg.text("src'ed", tx, cy, 14.0F, Colors.withAlpha(-856073, 0.92F));
   }
}

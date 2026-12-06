package com.fakevape.hud;

import com.fakevape.FakeVapeClient;
import com.fakevape.config.ColorMode;
import com.fakevape.config.FakeVapeConfig;
import com.fakevape.util.ColorUtil;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2fStack;

public final class OverlayRenderer {
   public static final float LOGO_SCALE = 0.5F;
   public static final int MARGIN = 4;
   public static final int ROW_H = 11;
   public static final int LOGO_GAP = 2;
   public static final int LOGO_TO_LIST = 4;

   private OverlayRenderer() {
   }

   public static void renderHud(GuiGraphicsExtractor g) {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      if (cfg.enabled) {
         render(g, Minecraft.getInstance().font, g.guiWidth(), g.guiHeight());
      }
   }

   public static void render(GuiGraphicsExtractor g, Font font, int screenW, int screenH) {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      List<String> mods = cfg.sortedModules();
      boolean rainbow = cfg.colorMode == ColorMode.RAINBOW;
      float base = rainbow ? ColorUtil.rainbowBase(cfg.rainbowSpeed) : 0.0F;
      int logoColor = rainbow ? ColorUtil.hsv(base, 0.9F, 1.0F) : cfg.staticColor();
      Metrics m = measure(cfg, font, mods);
      Box box = place(cfg, Math.round(m.boxW * cfg.size), Math.round(m.boxH * cfg.size), screenW, screenH);
      float ms = cfg.moduleSize;
      boolean right = box.alignRight;
      boolean bottom = box.alignBottom;
      Matrix3x2fStack pose = g.pose();
      pose.pushMatrix();
      pose.translate((float)box.x, (float)box.y);
      pose.scale(cfg.size, cfg.size);
      float logoLeft = right ? m.boxW - m.logoW : 0.0F;
      float logoTop = bottom ? m.boxH - m.logoH : 0.0F;
      int vapeX = Math.round(logoLeft);
      int vapeY = Math.round(logoTop);
      int v4X = Math.round(logoLeft + m.vapeW + 2.0F);
      int v4Y = Math.round(logoTop + (m.vapeH - m.v4H) / 2.0F);
      blitScaled(g, FakeVapeClient.VAPE_TEX, vapeX, vapeY, 178, 47, logoColor);
      blitScaled(g, FakeVapeClient.V4_TEX, v4X, v4Y, 71, 41, ARGB.white(1.0F));

      for(int i = 0; i < mods.size(); ++i) {
         int color = rainbow ? ColorUtil.hsv((float)i * cfg.rainbowSpread - base, 0.9F, 1.0F) : cfg.staticColor();
         Component comp = styled((String)mods.get(i));
         float tw = (float)font.width(comp) * ms;
         float tx = right ? m.boxW - tw : 0.0F;
         float ty = bottom ? logoTop - 4.0F - (float)(i + 1) * m.rowH : m.logoH + 4.0F + (float)i * m.rowH;
         pose.pushMatrix();
         pose.translate(tx, ty);
         pose.scale(ms, ms);
         g.text(font, comp, 0, 0, color, true);
         pose.popMatrix();
      }

      pose.popMatrix();
   }

   public static int[] boxRect(Font font, int screenW, int screenH) {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      Metrics m = measure(cfg, font, cfg.sortedModules());
      Box b = place(cfg, Math.round(m.boxW * cfg.size), Math.round(m.boxH * cfg.size), screenW, screenH);
      return new int[]{b.x, b.y, b.w, b.h};
   }

   private static Metrics measure(FakeVapeConfig cfg, Font font, List<String> mods) {
      Metrics m = new Metrics();
      m.vapeW = 89.0F;
      m.vapeH = 23.5F;
      m.v4W = 35.5F;
      m.v4H = 20.5F;
      m.logoW = m.vapeW + 2.0F + m.v4W;
      m.logoH = Math.max(m.vapeH, m.v4H);
      float ms = cfg.moduleSize;
      m.rowH = 11.0F * ms;
      float maxModW = 0.0F;

      for(String s : mods) {
         maxModW = Math.max(maxModW, (float)font.width(styled(s)) * ms);
      }

      m.boxW = Math.max(m.logoW, maxModW);
      float listH = mods.isEmpty() ? 0.0F : 4.0F + (float)mods.size() * m.rowH;
      m.boxH = m.logoH + listH;
      return m;
   }

   private static Box place(FakeVapeConfig cfg, int w, int h, int screenW, int screenH) {
      Box b = new Box();
      b.w = w;
      b.h = h;
      int x = Math.round(cfg.posX * (float)screenW - (float)w / 2.0F);
      int y = Math.round(cfg.posY * (float)screenH - (float)h / 2.0F);
      int maxX = Math.max(4, screenW - w - 4);
      int maxY = Math.max(4, screenH - h - 4);
      b.x = Mth.clamp(x, 4, maxX);
      b.y = Mth.clamp(y, 4, maxY);
      b.alignRight = cfg.posX > 0.5F;
      b.alignBottom = cfg.posY > 0.5F;
      return b;
   }

   private static Component styled(String s) {
      return Component.literal(s).withStyle(Style.EMPTY.withFont(FakeVapeClient.FONT));
   }

   private static void blitScaled(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h, int color) {
      Matrix3x2fStack pose = g.pose();
      pose.pushMatrix();
      pose.translate((float)x, (float)y);
      pose.scale(0.5F, 0.5F);
      g.blit(RenderPipelines.GUI_TEXTURED, tex, 0, 0, 0.0F, 0.0F, w, h, w, h, color);
      pose.popMatrix();
   }

   private static final class Metrics {
      float vapeW;
      float vapeH;
      float v4W;
      float v4H;
      float logoW;
      float logoH;
      float rowH;
      float boxW;
      float boxH;
   }

   private static final class Box {
      int x;
      int y;
      int w;
      int h;
      boolean alignRight;
      boolean alignBottom;
   }
}

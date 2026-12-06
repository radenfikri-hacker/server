package com.fakevape.screen;

import com.fakevape.config.FakeVapeConfig;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.NativeImage.Format;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

public class ColorWheelWidget extends AbstractWidget {
   private static final int TEX_SIZE = 128;
   private static final Identifier WHEEL_ID = Identifier.fromNamespaceAndPath("fakevape", "color_wheel");
   private static boolean built = false;

   public ColorWheelWidget(int x, int y, int size) {
      super(x, y, size, size, Component.literal("Color wheel"));
      ensureTexture();
   }

   private static void ensureTexture() {
      if (!built) {
         NativeImage img = new NativeImage(Format.RGBA, 128, 128, false);
         float c = 63.5F;
         float radius = 63.0F;

         for(int py = 0; py < 128; ++py) {
            for(int px = 0; px < 128; ++px) {
               float dx = (float)px - c;
               float dy = (float)py - c;
               float dist = (float)Math.sqrt((double)(dx * dx + dy * dy));
               if (dist <= radius) {
                  float hue = (float)((Math.atan2((double)dy, (double)dx) / (Math.PI * 2D) + (double)1.0F) % (double)1.0F);
                  float sat = dist / radius;
                  img.setPixel(px, py, ARGB.opaque(Mth.hsvToRgb(hue, sat, 1.0F)));
               } else {
                  img.setPixel(px, py, 0);
               }
            }
         }

         DynamicTexture tex = new DynamicTexture(() -> "fakevape_color_wheel", img);
         Minecraft.getInstance().getTextureManager().register(WHEEL_ID, tex);
         built = true;
      }
   }

   protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
      g.blit(RenderPipelines.GUI_TEXTURED, WHEEL_ID, this.getX(), this.getY(), 0.0F, 0.0F, this.getWidth(), this.getHeight(), this.getWidth(), this.getHeight(), -1);
      FakeVapeConfig cfg = FakeVapeConfig.get();
      float radius = (float)this.getWidth() / 2.0F - 1.0F;
      float cx = (float)this.getX() + (float)this.getWidth() / 2.0F;
      float cy = (float)this.getY() + (float)this.getHeight() / 2.0F;
      double ang = (double)cfg.hue * Math.PI * (double)2.0F;
      int ix = Math.round((float)((double)cx + Math.cos(ang) * (double)cfg.sat * (double)radius));
      int iy = Math.round((float)((double)cy + Math.sin(ang) * (double)cfg.sat * (double)radius));
      g.fill(ix - 3, iy - 3, ix + 3, iy + 3, -16777216);
      g.fill(ix - 2, iy - 2, ix + 2, iy + 2, -1);
   }

   private void apply(double mx, double my) {
      float radius = (float)this.getWidth() / 2.0F - 1.0F;
      float cx = (float)this.getX() + (float)this.getWidth() / 2.0F;
      float cy = (float)this.getY() + (float)this.getHeight() / 2.0F;
      float dx = (float)(mx - (double)cx);
      float dy = (float)(my - (double)cy);
      float dist = (float)Math.sqrt((double)(dx * dx + dy * dy));
      FakeVapeConfig cfg = FakeVapeConfig.get();
      cfg.sat = Mth.clamp(dist / radius, 0.0F, 1.0F);
      cfg.hue = (float)((Math.atan2((double)dy, (double)dx) / (Math.PI * 2D) + (double)1.0F) % (double)1.0F);
   }

   public void onClick(MouseButtonEvent event, boolean doubleClick) {
      this.apply(event.x(), event.y());
   }

   protected void onDrag(MouseButtonEvent event, double dx, double dy) {
      this.apply(event.x(), event.y());
   }

   protected void updateWidgetNarration(NarrationElementOutput output) {
   }
}

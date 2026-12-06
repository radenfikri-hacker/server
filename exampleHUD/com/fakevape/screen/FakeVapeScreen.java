package com.fakevape.screen;

import com.fakevape.config.FakeVapeConfig;
import com.fakevape.hud.OverlayRenderer;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class FakeVapeScreen extends Screen {
   private static final int PANEL_W = 300;
   private static final int PANEL_H = 276;
   private static final int VISIBLE_ROWS = 5;
   private static final int ROW_H = 20;
   private int panelX;
   private int panelY;
   private int panelX1;
   private int panelY1;
   private int colAx;
   private int colBx;
   private int listTop;
   private int scrollOffset = 0;
   private EditBox addBox;
   private boolean dragging = false;
   private double dragOffX;
   private double dragOffY;

   public FakeVapeScreen() {
      super(Component.literal("FakeVape V4"));
   }

   protected void init() {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      Font font = this.font;
      this.panelX = 8;
      this.panelY = Math.max(22, (this.height - 276) / 2);
      this.panelX1 = this.panelX + 300;
      this.panelY1 = this.panelY + 276;
      this.colAx = this.panelX + 8;
      this.colBx = this.panelX + 168;
      this.listTop = this.panelY + 22;
      this.clampScroll();

      for(int row = 0; row < 5; ++row) {
         int idx = this.scrollOffset + row;
         if (idx >= cfg.modules.size()) {
            break;
         }

         int rowY = this.listTop + row * 20;
         EditBox box = new EditBox(font, this.colAx, rowY, 96, 16, Component.literal("module name"));
         box.setMaxLength(48);
         box.setValue((String)cfg.modules.get(idx));
         box.setResponder((s) -> {
            if (idx < cfg.modules.size()) {
               cfg.modules.set(idx, s);
            }

         });
         this.addRenderableWidget(box);
         this.addRenderableWidget(Button.builder(Component.literal("^"), (b) -> this.moveUp(idx)).bounds(this.colAx + 98, rowY, 12, 16).build());
         this.addRenderableWidget(Button.builder(Component.literal("v"), (b) -> this.moveDown(idx)).bounds(this.colAx + 112, rowY, 12, 16).build());
         this.addRenderableWidget(Button.builder(Component.literal("x"), (b) -> this.delete(idx)).bounds(this.colAx + 126, rowY, 14, 16).build());
      }

      int addY = this.listTop + 100 + 4;
      this.addBox = new EditBox(font, this.colAx, addY, 106, 16, Component.literal("new module"));
      this.addBox.setMaxLength(48);
      this.addBox.setHint(Component.literal("new module..."));
      this.addRenderableWidget(this.addBox);
      this.addRenderableWidget(Button.builder(Component.literal("Add"), (b) -> this.addModule()).bounds(this.colAx + 110, addY, 30, 16).build());
      int wheelY = this.panelY + 22;
      this.addRenderableWidget(new ColorWheelWidget(this.colBx, wheelY, 100));
      int slY = wheelY + 104;
      float span = 1.5F;
      float sizeFrac = (cfg.size - 0.5F) / span;
      float modFrac = (cfg.moduleSize - 0.5F) / span;
      this.addRenderableWidget(new FvSlider(this.colBx, slY, 120, 13, (double)sizeFrac, (v) -> {
         double var10000 = (double)0.5F + v * (double)span;
         return "Size: " + Math.round(var10000 * (double)100.0F) + "%";
      }, (v) -> cfg.size = (float)((double)0.5F + v * (double)span)));
      this.addRenderableWidget(new FvSlider(this.colBx, slY + 16, 120, 13, (double)modFrac, (v) -> {
         double var10000 = (double)0.5F + v * (double)span;
         return "Module size: " + Math.round(var10000 * (double)100.0F) + "%";
      }, (v) -> cfg.moduleSize = (float)((double)0.5F + v * (double)span)));
      this.addRenderableWidget(new FvSlider(this.colBx, slY + 32, 120, 13, (double)cfg.rainbowSpeed, (v) -> "Rainbow speed: " + pct(v), (v) -> cfg.rainbowSpeed = v.floatValue()));
      int btnY = slY + 50;
      this.addRenderableWidget(Button.builder(modeLabel(), (b) -> {
         cfg.colorMode = cfg.colorMode.next();
         b.setMessage(modeLabel());
      }).bounds(this.colBx, btnY, 120, 16).build());
      this.addRenderableWidget(Button.builder(sortLabel(), (b) -> {
         cfg.sortMode = cfg.sortMode.next();
         b.setMessage(sortLabel());
      }).bounds(this.colBx, btnY + 18, 120, 16).build());
      this.addRenderableWidget(Button.builder(globalLabel(), (b) -> {
         cfg.enabled = !cfg.enabled;
         b.setMessage(globalLabel());
      }).bounds(this.colBx, btnY + 36, 120, 16).build());
      int bottomY = this.panelY + 246;
      this.addRenderableWidget(Button.builder(Component.literal("Reset modules"), (b) -> {
         cfg.resetModules();
         this.scrollOffset = 0;
         this.rebuildWidgets();
      }).bounds(this.colAx, bottomY, 120, 18).build());
      this.addRenderableWidget(Button.builder(Component.literal("Done"), (b) -> this.onClose()).bounds(this.colBx, bottomY, 120, 18).build());
   }

   private void moveUp(int idx) {
      List<String> m = FakeVapeConfig.get().modules;
      if (idx > 0 && idx < m.size()) {
         Collections.swap(m, idx, idx - 1);
         this.rebuildWidgets();
      }

   }

   private void moveDown(int idx) {
      List<String> m = FakeVapeConfig.get().modules;
      if (idx >= 0 && idx < m.size() - 1) {
         Collections.swap(m, idx, idx + 1);
         this.rebuildWidgets();
      }

   }

   private void delete(int idx) {
      List<String> m = FakeVapeConfig.get().modules;
      if (idx >= 0 && idx < m.size()) {
         m.remove(idx);
         this.clampScroll();
         this.rebuildWidgets();
      }

   }

   private void addModule() {
      String s = this.addBox.getValue().trim();
      if (!s.isEmpty()) {
         FakeVapeConfig cfg = FakeVapeConfig.get();
         cfg.modules.add(s);
         this.scrollOffset = Math.max(0, cfg.modules.size() - 5);
         this.rebuildWidgets();
      }

   }

   private void clampScroll() {
      int max = Math.max(0, FakeVapeConfig.get().modules.size() - 5);
      this.scrollOffset = Mth.clamp(this.scrollOffset, 0, max);
   }

   public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      if (cfg.modules.size() > 5 && mx >= (double)this.colAx && mx <= (double)this.colBx && my >= (double)this.listTop && my <= (double)(this.listTop + 100)) {
         int max = cfg.modules.size() - 5;
         this.scrollOffset = Mth.clamp(this.scrollOffset - (int)Math.signum(scrollY), 0, max);
         this.rebuildWidgets();
         return true;
      } else {
         return super.mouseScrolled(mx, my, scrollX, scrollY);
      }
   }

   public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
      FakeVapeConfig cfg = FakeVapeConfig.get();
      Font font = this.font;
      g.fill(this.panelX, this.panelY, this.panelX1, this.panelY1, -804516848);
      g.outline(this.panelX, this.panelY, this.panelX1 - this.panelX, this.panelY1 - this.panelY, -14013899);
      g.text(font, Component.literal("FakeVape V4  -  Settings"), this.panelX + 8, Math.max(6, this.panelY - 13), -1, true);
      g.text(font, Component.literal("Modules"), this.colAx, this.panelY + 8, -4671288, true);
      g.text(font, Component.literal("Appearance"), this.colBx, this.panelY + 8, -4671288, true);
      int swX = this.colBx + 102;
      int swY = this.panelY + 22;
      g.fill(swX - 1, swY - 1, swX + 17, swY + 17, -16777216);
      g.fill(swX, swY, swX + 16, swY + 16, cfg.staticColor());
      if (cfg.modules.size() > 5) {
         int trackX = this.colAx + 144;
         int trackTop = this.listTop;
         int trackH = 100;
         g.fill(trackX, trackTop, trackX + 3, trackTop + trackH, 1090519039);
         int max = cfg.modules.size() - 5;
         int thumbH = Math.max(10, trackH * 5 / cfg.modules.size());
         int thumbY = trackTop + (max == 0 ? 0 : (trackH - thumbH) * this.scrollOffset / max);
         g.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, -1056964609);
      }

      super.extractRenderState(g, mouseX, mouseY, a);
      int[] r = OverlayRenderer.boxRect(font, this.width, this.height);
      int pad = 3;
      int fx0 = r[0] - pad;
      int fy0 = r[1] - pad;
      int fx1 = r[0] + r[2] + pad;
      int fy1 = r[1] + r[3] + pad;
      boolean hot = this.dragging || mouseX >= fx0 && mouseX < fx1 && mouseY >= fy0 && mouseY < fy1;
      g.fill(fx0, fy0, fx1, fy1, hot ? 872415231 : 419430399);
      g.outline(fx0, fy0, fx1 - fx0, fy1 - fy0, hot ? -1 : -1862270977);
      OverlayRenderer.render(g, font, this.width, this.height);
      Component cap = Component.literal("⇆ drag to move");
      int capW = font.width(cap);
      int capX = Mth.clamp(fx1 - capW, 2, this.width - capW - 2);
      int capY = fy0 >= 12 ? fy0 - 10 : fy1 + 2;
      g.text(font, cap, capX, capY, hot ? -1 : -1056964609, true);
   }

   public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
      if (super.mouseClicked(event, doubleClick)) {
         return true;
      } else {
         if (event.button() == 0) {
            int[] r = OverlayRenderer.boxRect(this.font, this.width, this.height);
            double mx = event.x();
            double my = event.y();
            if (mx >= (double)r[0] && mx <= (double)(r[0] + r[2]) && my >= (double)r[1] && my <= (double)(r[1] + r[3])) {
               this.dragging = true;
               this.dragOffX = (double)r[0] + (double)r[2] / (double)2.0F - mx;
               this.dragOffY = (double)r[1] + (double)r[3] / (double)2.0F - my;
               return true;
            }
         }

         return false;
      }
   }

   public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
      if (this.dragging) {
         FakeVapeConfig cfg = FakeVapeConfig.get();
         cfg.posX = (float)Mth.clamp((event.x() + this.dragOffX) / (double)this.width, (double)0.0F, (double)1.0F);
         cfg.posY = (float)Mth.clamp((event.y() + this.dragOffY) / (double)this.height, (double)0.0F, (double)1.0F);
         return true;
      } else {
         return super.mouseDragged(event, dragX, dragY);
      }
   }

   public boolean mouseReleased(MouseButtonEvent event) {
      if (this.dragging && event.button() == 0) {
         this.dragging = false;
         return true;
      } else {
         return super.mouseReleased(event);
      }
   }

   private static String pct(double v) {
      return Math.round(v * (double)100.0F) + "%";
   }

   private static Component modeLabel() {
      return Component.literal("Color: " + FakeVapeConfig.get().colorMode.label);
   }

   private static Component sortLabel() {
      return Component.literal("Sort: " + FakeVapeConfig.get().sortMode.label);
   }

   private static Component globalLabel() {
      return Component.literal("HUD: " + (FakeVapeConfig.get().enabled ? "ON" : "OFF"));
   }

   public boolean isPauseScreen() {
      return false;
   }

   public void removed() {
      FakeVapeConfig.get().save();
   }
}

package com.fakevape.screen;

import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class FvSlider extends AbstractWidget {
   private double value;
   private final Function<Double, String> label;
   private final Consumer<Double> onChange;

   public FvSlider(int x, int y, int w, int h, double value, Function<Double, String> label, Consumer<Double> onChange) {
      super(x, y, w, h, Component.literal("slider"));
      this.value = Mth.clamp(value, (double)0.0F, (double)1.0F);
      this.label = label;
      this.onChange = onChange;
      this.updateMessage();
   }

   private void updateMessage() {
      this.setMessage(Component.literal((String)this.label.apply(this.value)));
   }

   protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
      int x = this.getX();
      int y = this.getY();
      int w = this.getWidth();
      int h = this.getHeight();
      g.fill(x, y, x + w, y + h, -1072162784);
      g.fill(x, y + h / 2 - 1, x + w, y + h / 2 + 1, -12961211);
      int knobX = x + (int)Math.round(this.value * (double)(w - 4));
      g.fill(knobX, y, knobX + 4, y + h, -1);
      Font font = Minecraft.getInstance().font;
      Component msg = this.getMessage();
      int tw = font.width(msg);
      g.text(font, msg, x + (w - tw) / 2, y + (h - 9) / 2, -1, true);
   }

   private void apply(double mx) {
      double v = Mth.clamp((mx - (double)this.getX()) / (double)Math.max(1, this.getWidth() - 4), (double)0.0F, (double)1.0F);
      this.value = v;
      this.updateMessage();
      this.onChange.accept(v);
   }

   public void onClick(MouseButtonEvent event, boolean doubleClick) {
      this.apply(event.x());
   }

   protected void onDrag(MouseButtonEvent event, double dx, double dy) {
      this.apply(event.x());
   }

   protected void updateWidgetNarration(NarrationElementOutput output) {
   }
}

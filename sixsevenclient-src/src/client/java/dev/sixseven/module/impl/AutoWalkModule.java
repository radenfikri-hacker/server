package dev.sixseven.module.impl;

import dev.sixseven.mixin.KeyMappingAccessor;
import dev.sixseven.module.Category;
import dev.sixseven.module.Module;
import dev.sixseven.settings.BooleanSetting;
import dev.sixseven.settings.ModeSetting;
import net.minecraft.class_304;
import net.minecraft.class_310;
import net.minecraft.class_315;
import net.minecraft.class_3675.class_306;
import net.minecraft.class_3675.class_307;

public class AutoWalkModule extends Module {
   public final ModeSetting mode = this.addSetting(
      new ModeSetting(
         "Mode",
         "Walking mode.",
         "Simple",
         "Simple",
         "Smart"
      )
   );
   public final ModeSetting direction = this.addSetting(
      new ModeSetting(
         "Direction",
         "The direction to walk in Simple mode.",
         "Forwards",
         "Forwards",
         "Backwards",
         "Left",
         "Right"
      )
   );
   public final BooleanSetting disableOnInput = this.addSetting(
      new BooleanSetting("Disable On Input", "Disable the module on manual movement input.", false)
   );
   public final BooleanSetting disableOnY = this.addSetting(
      new BooleanSetting("Disable On Y Change", "Disable the module if you move vertically.", false)
   );
   public final BooleanSetting waitForChunks = this.addSetting(
      new BooleanSetting("No Unloaded Chunks", "Do not walk into unloaded chunks.", true)
   );

   public AutoWalkModule() {
      super("AutoWalk", "Automatically walks forward.", Category.MISC);
      this.direction.visibleWhen(() -> this.mode.is("Simple"));
      this.disableOnY.visibleWhen(() -> this.mode.is("Simple"));
      this.waitForChunks.visibleWhen(() -> this.mode.is("Simple"));
   }

   @Override
   protected void onDisable() {
      this.release(class_310.method_1551());
   }

   @Override
   public void onTick() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 != null && mc.field_1687 != null) {
         this.release(mc);
         if (this.mode.is("Smart")) {
            mc.field_1690.field_1894.method_23481(true);
            mc.field_1690.field_1867.method_23481(true);
            if (mc.field_1724.field_5976 && mc.field_1724.method_24828()) {
               mc.field_1690.field_1903.method_23481(true);
            }
         } else if (this.disableOnY.get() && mc.field_1724.field_6036 != mc.field_1724.method_23318()) {
            this.toggle();
         } else if (!this.waitForChunks.get() || this.chunkAheadLoaded(mc)) {
            String var2 = this.direction.get();
            switch (var2) {
               case "Forwards":
                  mc.field_1690.field_1894.method_23481(true);
                  break;
               case "Backwards":
                  mc.field_1690.field_1881.method_23481(true);
                  break;
               case "Left":
                  mc.field_1690.field_1913.method_23481(true);
                  break;
               case "Right":
                  mc.field_1690.field_1849.method_23481(true);
            }
         }
      } else {
         this.release(mc);
      }
   }

   @Override
   public boolean onKeyPress(int keyCode) {
      class_310 mc = class_310.method_1551();
      if (this.disableOnInput.get() && mc.field_1755 == null && this.isMovementKey(mc, keyCode)) {
         this.toggle();
      }

      return false;
   }

   private boolean chunkAheadLoaded(class_310 mc) {
      double yawRad = Math.toRadians(mc.field_1724.method_36454());
      double fx = -Math.sin(yawRad);
      double fz = Math.cos(yawRad);
      String direction = this.direction.get();
      double dx;
      double dz;
      switch (direction) {
         case "Backwards":
            dx = -fx;
            dz = -fz;
            break;
         case "Left":
            dx = -fz;
            dz = fx;
            break;
         case "Right":
            dx = fz;
            dz = -fx;
            break;
         default:
            dx = fx;
            dz = fz;
      }

      int bx = (int)Math.floor(mc.field_1724.method_23317() + dx * 2.0);
      int bz = (int)Math.floor(mc.field_1724.method_23321() + dz * 2.0);
      return mc.field_1687.method_2935().method_12123(bx >> 4, bz >> 4);
   }

   private void release(class_310 mc) {
      if (mc.field_1690 != null) {
         mc.field_1690.field_1894.method_23481(false);
         mc.field_1690.field_1881.method_23481(false);
         mc.field_1690.field_1913.method_23481(false);
         mc.field_1690.field_1849.method_23481(false);
         mc.field_1690.field_1903.method_23481(false);
         mc.field_1690.field_1867.method_23481(false);
      }
   }

   private boolean isMovementKey(class_310 mc, int keyCode) {
      class_315 o = mc.field_1690;
      return matches(o.field_1894, keyCode)
         || matches(o.field_1881, keyCode)
         || matches(o.field_1913, keyCode)
         || matches(o.field_1849, keyCode)
         || matches(o.field_1903, keyCode)
         || matches(o.field_1832, keyCode);
   }

   private static boolean matches(class_304 km, int keyCode) {
      class_306 key = ((KeyMappingAccessor)km).sixsevenclient$getKey();
      return key.method_1442() == class_307.field_1668 && key.method_1444() == keyCode;
   }
}

package dev.sixseven.module.impl;

import dev.sixseven.SixSevenClient;
import dev.sixseven.module.Category;
import dev.sixseven.module.Module;
import dev.sixseven.settings.BooleanSetting;
import dev.sixseven.settings.KeybindSetting;
import dev.sixseven.settings.ModeSetting;
import net.minecraft.class_2338;
import net.minecraft.class_239;
import net.minecraft.class_310;
import net.minecraft.class_3965;
import net.minecraft.class_239.class_240;

public class CoordSnapperModule extends Module {
   public final ModeSetting format = this.addSetting(
      new ModeSetting(
         "Format",
         "Clipboard format.",
         "X Y Z",
         "X Y Z",
         "JSON",
         "Command"
      )
   );
   public final ModeSetting target = this.addSetting(
      new ModeSetting(
         "Target",
         "Which coordinates to copy.",
         "Looked-at Block",
         "Looked-at Block",
         "Player"
      )
   );
   public final KeybindSetting copyKey = this.addSetting(
      new KeybindSetting("Copy Key", "Press to copy the coordinates.", -1)
   );
   public final BooleanSetting notify = this.addSetting(
      new BooleanSetting("Notify", "Show a confirmation when copied.", true)
   );
   private String lastCopied = "";

   public CoordSnapperModule() {
      super("CoordSnapper", "Copies looked-at coordinates with one key.", Category.MISC);
   }

   public String lastCopied() {
      return this.lastCopied;
   }

   @Override
   public boolean onKeyPress(int keyCode) {
      if (!this.copyKey.matches(keyCode)) {
         return false;
      } else {
         this.snap();
         return true;
      }
   }

   private void snap() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 != null) {
         class_2338 pos = this.resolvePos(mc);
         if (pos == null) {
            if (this.notify.get()) {
               SixSevenClient.notifications().pushInfo("CoordSnapper \u00b7 no block in view");
            }
         } else {
            String var4 = this.format.get();

            String text = switch (var4) {
               case "JSON" -> "{\"x\": "
                  + pos.method_10263()
                  + ", \"y\": "
                  + pos.method_10264()
                  + ", \"z\": "
                  + pos.method_10260()
                  + "}";
               case "Command" -> "/tp " + pos.method_10263() + " " + pos.method_10264() + " " + pos.method_10260();
               default -> pos.method_10263() + " " + pos.method_10264() + " " + pos.method_10260();
            };
            mc.field_1774.method_1455(text);
            this.lastCopied = text;
            if (this.notify.get()) {
               SixSevenClient.notifications().pushInfo("Copied · " + text);
            }
         }
      }
   }

   private class_2338 resolvePos(class_310 mc) {
      if (this.target.is("Player")) {
         return mc.field_1724.method_24515();
      } else {
         class_239 hit = mc.field_1765;
         return hit instanceof class_3965 block && hit.method_17783() == class_240.field_1332 ? block.method_17777() : null;
      }
   }
}

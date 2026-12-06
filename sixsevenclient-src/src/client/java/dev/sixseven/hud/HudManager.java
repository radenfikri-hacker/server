package dev.sixseven.hud;

import com.google.gson.JsonObject;
import dev.sixseven.hud.components.ArmorHud;
import dev.sixseven.hud.components.ArrayListHud;
import dev.sixseven.hud.components.InfoHud;
import dev.sixseven.hud.components.KeystrokesHud;
import dev.sixseven.hud.components.PotionsHud;
import dev.sixseven.hud.components.RadarHud;
import dev.sixseven.hud.components.RegionMapHud;
import dev.sixseven.hud.components.SpotifyHud;
import dev.sixseven.hud.components.StaffListHud;
import dev.sixseven.hud.components.WatermarkHud;
import dev.sixseven.module.ModuleManager;
import dev.sixseven.module.Modules;
import dev.sixseven.notification.NotificationManager;
import dev.sixseven.render.nanovg.NVGRenderer;
import dev.sixseven.spotify.SpotifyService;
import dev.sixseven.theme.ThemeManager;
import dev.sixseven.util.CpsTracker;
import dev.sixseven.util.TpsTracker;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.class_2338;
import net.minecraft.class_2350;
import net.minecraft.class_310;
import net.minecraft.class_640;
import net.minecraft.class_746;

public class HudManager {
   private final List<HudComponent> components = new ArrayList<>();

   public HudManager(ModuleManager modules, ThemeManager themes, SpotifyService spotify, NotificationManager notifications) {
      Modules.HudModule hud = modules.hud;
      this.components.add(new WatermarkHud(themes, () -> hud.isEnabled() && hud.watermark.get()));
      this.components.add(new ArrayListHud(modules, hud, themes, () -> hud.isEnabled() && hud.arrayList.get()));
      this.components
         .add(
            new InfoHud(
               "fps",
               themes,
               "FPS",
               () -> Integer.toString(class_310.method_1551().method_47599()),
               0.006F,
               0.985F,
               () -> hud.isEnabled() && hud.fps.get()
            )
         );
      this.components
         .add(
            new InfoHud(
               "ping", themes, "Ping", HudManager::pingString, 0.055F, 0.985F, () -> hud.isEnabled() && hud.ping.get()
            )
         );
      this.components
         .add(
            new InfoHud(
               "coords",
               themes,
               "XYZ",
               HudManager::coordsString,
               0.115F,
               0.985F,
               () -> hud.isEnabled() && hud.coordinates.get()
            )
         );
      this.components
         .add(
            new InfoHud(
               "direction",
               themes,
               "Facing",
               HudManager::directionString,
               0.24F,
               0.985F,
               () -> hud.isEnabled() && hud.direction.get()
            )
         );
      this.components
         .add(
            new InfoHud(
               "tps",
               themes,
               "TPS",
               () -> String.format("%.1f", TpsTracker.get()),
               0.33F,
               0.985F,
               () -> hud.isEnabled() && hud.tps.get()
            )
         );
      this.components
         .add(
            new InfoHud(
               "cps",
               themes,
               "CPS",
               () -> CpsTracker.get(0) + " | " + CpsTracker.get(1),
               0.4F,
               0.985F,
               () -> hud.isEnabled() && hud.cps.get()
            )
         );
      this.components.add(new ArmorHud(themes, () -> hud.isEnabled() && hud.armor.get()));
      this.components.add(new PotionsHud(themes, () -> hud.isEnabled() && hud.potions.get()));
      this.components.add(new KeystrokesHud(themes, () -> hud.isEnabled() && hud.keystrokes.get()));
      this.components.add(new RadarHud(hud, modules.susChunkFinder, themes, () -> hud.isEnabled() && hud.radar.get()));
      this.components.add(new RegionMapHud(modules.regionMap, themes));
      this.components.add(new StaffListHud(modules.staffList, themes));
      this.components.add(new SpotifyHud(modules.spotify, spotify, themes));
      this.components.add(notifications);
   }

   private static String coordsString() {
      class_746 player = class_310.method_1551().field_1724;
      if (player == null) {
         return "0, 0, 0";
      } else {
         class_2338 pos = player.method_24515();
         return pos.method_10263() + ", " + pos.method_10264() + ", " + pos.method_10260();
      }
   }

   private static String pingString() {
      class_310 mc = class_310.method_1551();
      if (mc.field_1724 != null && mc.method_1562() != null) {
         class_640 info = mc.method_1562().method_2871(mc.field_1724.method_5667());
         return info == null ? "0ms" : info.method_2959() + "ms";
      } else {
         return "0ms";
      }
   }

   private static String directionString() {
      class_746 player = class_310.method_1551().field_1724;
      if (player == null) {
         return "N";
      } else {
         class_2350 dir = player.method_5735();

         return switch (dir) {
            case field_11043 -> "N  -Z";
            case field_11035 -> "S  +Z";
            case field_11039 -> "W  -X";
            case field_11034 -> "E  +X";
            default -> dir.method_10151().toUpperCase();
         };
      }
   }

   public List<HudComponent> getComponents() {
      return this.components;
   }

   public List<HudManager.Placement> layout(NVGRenderer vg, float uiWidth, float uiHeight, boolean includeHidden) {
      List<HudManager.Placement> placements = new ArrayList<>();

      for (HudComponent component : this.components) {
         if (includeHidden || component.visible()) {
            float scale = component.getScale();
            float w = component.measureWidth(vg) * scale;
            float h = component.measureHeight(vg) * scale;
            float x = component.getFx() * (uiWidth - w);
            float y = component.getFy() * (uiHeight - h);
            placements.add(new HudManager.Placement(component, x, y, w, h));
         }
      }

      return placements;
   }

   public void render(NVGRenderer vg, float uiWidth, float uiHeight) {
      for (HudManager.Placement p : this.layout(vg, uiWidth, uiHeight, false)) {
         this.renderPlacement(vg, p);
      }
   }

   public void renderPlacement(NVGRenderer vg, HudManager.Placement p) {
      float scale = p.component().getScale();
      vg.save();
      vg.translate(Math.round(p.x()), Math.round(p.y()));
      vg.scale(scale);
      p.component().render(vg, 0.0F, 0.0F, p.w() / scale, p.h() / scale);
      vg.restore();
   }

   public JsonObject toJson() {
      JsonObject json = new JsonObject();

      for (HudComponent component : this.components) {
         JsonObject entry = new JsonObject();
         entry.addProperty("fx", component.getFx());
         entry.addProperty("fy", component.getFy());
         entry.addProperty("scale", component.getScale());
         json.add(component.getId(), entry);
      }

      return json;
   }

   public void fromJson(JsonObject json) {
      for (HudComponent component : this.components) {
         JsonObject entry = json.getAsJsonObject(component.getId());
         if (entry != null && entry.has("fx") && entry.has("fy")) {
            component.setPosition(entry.get("fx").getAsFloat(), entry.get("fy").getAsFloat());
            if (entry.has("scale")) {
               component.setScale(entry.get("scale").getAsFloat());
            }
         }
      }
   }

   public record Placement(HudComponent component, float x, float y, float w, float h) {
      public boolean contains(float px, float py) {
         return px >= this.x && px <= this.x + this.w && py >= this.y && py <= this.y + this.h;
      }
   }
}

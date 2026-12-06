package com.fakevape;

import com.fakevape.command.FakeVapeCommand;
import com.fakevape.config.FakeVapeConfig;
import com.fakevape.hud.OverlayRenderer;
import com.fakevape.screen.FakeVapeScreen;
import com.mojang.blaze3d.platform.InputConstants.Type;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyMapping.Category;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

public class FakeVapeClient implements ClientModInitializer {
   public static final String MOD_ID = "fakevape";
   public static final Identifier FONT_ID = Identifier.fromNamespaceAndPath("fakevape", "proxima");
   public static final FontDescription FONT;
   public static final Identifier VAPE_TEX;
   public static final Identifier V4_TEX;
   public static final int VAPE_W = 178;
   public static final int VAPE_H = 47;
   public static final int V4_W = 71;
   public static final int V4_H = 41;
   public static final Identifier HUD_ID;
   private boolean keyWasDown = false;

   public void onInitializeClient() {
      FakeVapeConfig.get().load();
      KeyMapping openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fakevape.open", Type.KEYSYM, -1, Category.register(Identifier.fromNamespaceAndPath("fakevape", "fakevape"))));
      FakeVapeCommand.register();
      HudElementRegistry.addLast(HUD_ID, (graphics, delta) -> OverlayRenderer.renderHud(graphics));
      ClientTickEvents.END_CLIENT_TICK.register((ClientTickEvents.EndTick)(client) -> {
         if (openKey.isDown()) {
            if (!this.keyWasDown) {
               this.keyWasDown = true;
               if (client.screen == null) {
                  client.setScreen(new FakeVapeScreen());
               }
            }
         } else {
            this.keyWasDown = false;
         }

      });
   }

   static {
      FONT = new FontDescription.Resource(FONT_ID);
      VAPE_TEX = Identifier.fromNamespaceAndPath("fakevape", "textures/gui/vape.png");
      V4_TEX = Identifier.fromNamespaceAndPath("fakevape", "textures/gui/v4.png");
      HUD_ID = Identifier.fromNamespaceAndPath("fakevape", "overlay");
   }
}

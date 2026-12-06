package com.fakevape.command;

import com.fakevape.config.FakeVapeConfig;
import com.fakevape.screen.FakeVapeScreen;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

public final class FakeVapeCommand {
   private FakeVapeCommand() {
   }

   public static void register() {
      ClientCommandRegistrationCallback.EVENT.register((ClientCommandRegistrationCallback)(dispatcher, registryAccess) -> dispatcher.register((LiteralArgumentBuilder)((LiteralArgumentBuilder)ClientCommands.literal("fakevape").executes((ctx) -> {
            open();
            return 1;
         })).then(ClientCommands.literal("toggle").executes((ctx) -> {
            FakeVapeConfig cfg = FakeVapeConfig.get();
            cfg.enabled = !cfg.enabled;
            cfg.save();
            ((FabricClientCommandSource)ctx.getSource()).sendFeedback(Component.literal("[FakeVape] HUD " + (cfg.enabled ? "enabled" : "disabled")));
            return 1;
         }))));
   }

   private static void open() {
      Minecraft mc = Minecraft.getInstance();
      mc.execute(() -> mc.setScreen(new FakeVapeScreen()));
   }
}

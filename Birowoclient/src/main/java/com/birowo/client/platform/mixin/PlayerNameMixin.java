package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;

import com.birowo.client.platform.combat.NameHiderController;

@Mixin(PlayerEntity.class)
public abstract class PlayerNameMixin {
	@Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true, require = 1, expect = 1)
	private void birowo$replaceLocalDisplayName(CallbackInfoReturnable<Text> info) {
		info.setReturnValue(NameHiderController.replaceLocalName(this, info.getReturnValue()));
	}
}

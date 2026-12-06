package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.hud.InGameOverlayRenderer;
import net.minecraft.client.render.GameRenderer;

import com.birowo.client.platform.render.TotemAnimationController;

@Mixin(GameRenderer.class)
public abstract class GameRendererTotemAnimationMixin {
	@Shadow
	@Final
	private InGameOverlayRenderer overlayRenderer;

	@Inject(method = "tick", at = @At("TAIL"), require = 1, expect = 1)
	private void birowo$advanceFloatingTotemAnimation(CallbackInfo info) {
		InGameOverlayRendererAccessor accessor = (InGameOverlayRendererAccessor) overlayRenderer;
		for (int tick = 0; tick < TotemAnimationController.extraTicks(); tick++) {
			accessor.birowo$tickFloatingItemTimer();
		}
	}
}

package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.PlayerLikeEntity;
import net.minecraft.util.math.MathHelper;

import com.birowo.client.features.combat.AimAssistFeature;

@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {
	@Inject(method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
			at = @At("RETURN"), require = 1, expect = 1)
	private void birowo$spinLocalCharacter(PlayerLikeEntity entity, PlayerEntityRenderState state, float tickDelta,
			CallbackInfo info) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (entity != client.player || client.options.getPerspective() == Perspective.FIRST_PERSON) {
			return;
		}

		if (AimAssistFeature.visualHeadRotationActive()) {
			state.bodyYaw = AimAssistFeature.visualHeadYaw();
			state.relativeHeadYaw = 0.0F;
			state.pitch = MathHelper.clamp(AimAssistFeature.visualHeadPitch(), -90.0F, 90.0F);
		}
	}
}

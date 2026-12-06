package com.birowo.client.platform.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Hand;

import com.birowo.client.platform.combat.CriticalsController;
import com.birowo.client.platform.rotation.AimAssistRotationController;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Makes the movement packets carry the rotation the server is meant to see.
 *
 * <p>Vanilla builds the movement packet from the rotation of the player entity. A silent rotation
 * needs the packet to carry a different angle than the one the player is looking with, otherwise
 * the server sees the player look away from the target in the very tick the target is attacked.
 *
 * <p>AimAssist supplies its rotation to the movement packet expressions, so the game still
 * compares and records the exact angles it sends without changing the player's camera rotation.
 * Other features continue to use the shared server-rotation holder.
 *
 * <p>Verified against Minecraft 1.21.11 (Yarn 1.21.11+build.6).
 */
@Mixin(ClientPlayerEntity.class)
public abstract class ClientPlayerEntityMixin {
	@Inject(method = "swingHand", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$cancelCriticalsSwing(Hand hand, CallbackInfo info) {
		if ((Object) this == MinecraftClient.getInstance().player && CriticalsController.cancelSwing()) {
			info.cancel();
		}
	}

	@ModifyExpressionValue(method = "sendMovementPackets", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/network/ClientPlayerEntity;getYaw()F"), require = 1)
	private float birowo$useSilentAimPacketYaw(float original) {
		if (AimAssistRotationController.active()) {
			return AimAssistRotationController.packetYaw(original);
		}
		return ServerRotation.active() ? ServerRotation.yaw() : original;
	}

	@ModifyExpressionValue(method = "sendMovementPackets", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/network/ClientPlayerEntity;getPitch()F"), require = 1)
	private float birowo$useSilentAimPacketPitch(float original) {
		if (AimAssistRotationController.active()) {
			return AimAssistRotationController.packetPitch(original);
		}
		return ServerRotation.active() ? ServerRotation.pitch() : original;
	}
}

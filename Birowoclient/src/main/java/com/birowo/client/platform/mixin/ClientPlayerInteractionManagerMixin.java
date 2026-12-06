package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import com.birowo.client.features.render.PlayerActivityDebugFeature;
import com.birowo.client.features.combat.AimAssistFeature;
import com.birowo.client.features.combat.ShieldBreakerFeature;
import com.birowo.client.features.combat.TriggerBotFeature;
import com.birowo.client.platform.combat.CriticalsController;
import com.birowo.client.platform.combat.CrystalOptimizerController;
import com.birowo.client.platform.combat.BacktrackController;
import com.birowo.client.platform.combat.SafeAnchorController;
import com.birowo.client.platform.combat.WtapController;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
	@Inject(method = "attackBlock", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$trackOwnBlockBreak(BlockPos pos, Direction direction,
			CallbackInfoReturnable<Boolean> info) {
		PlayerActivityDebugFeature.observeLocalBlockBreak(pos);
	}

	@Inject(method = "updateBlockBreakingProgress", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$trackOwnBlockBreakProgress(BlockPos pos, Direction direction,
			CallbackInfoReturnable<Boolean> info) {
		PlayerActivityDebugFeature.observeLocalBlockBreak(pos);
	}

	@Inject(method = "interactBlock", at = @At("HEAD"), require = 1, expect = 1)
	private void birowo$trackPlacedAnchor(ClientPlayerEntity player, Hand hand, BlockHitResult hit,
			CallbackInfoReturnable<ActionResult> info) {
		SafeAnchorController.onBlockInteraction(player, hand, hit);
	}

	@Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true, require = 1, expect = 1)
	private void birowo$applyCriticals(PlayerEntity player, Entity target, CallbackInfo info) {
		if (player == MinecraftClient.getInstance().player) {
			ShieldBreakerFeature.beforeAttack(player, target);
		}
		if (player == MinecraftClient.getInstance().player) {
			BacktrackController.onAttack(target);
		}
		if (player == MinecraftClient.getInstance().player
				&& CriticalsController.beforeAttack((net.minecraft.client.network.ClientPlayerEntity) player, target)) {
			info.cancel();
		}
		CrystalOptimizerController.onAttack(player, target);
	}

	@Inject(method = "attackEntity", at = @At("RETURN"), require = 1, expect = 1)
	private void birowo$startWtapRelease(PlayerEntity player, Entity target, CallbackInfo info) {
		if (player == MinecraftClient.getInstance().player) {
			AimAssistFeature.onEntityAttacked(target);
			TriggerBotFeature.onAttackRegistered(target);
			ShieldBreakerFeature.afterAttack(player);
		}
		if (player == MinecraftClient.getInstance().player && target instanceof PlayerEntity targetPlayer) {
			WtapController.onAttack(player, targetPlayer);
		}
	}
}

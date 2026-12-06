package com.birowo.client.features.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Breaks a shield held by the player under the crosshair, optionally switching to a hotbar axe.
 */
public final class ShieldBreakerFeature extends Feature {
	private static ShieldBreakerFeature instance;

	private enum Mode {
		CLICK,
		NORMAL
	}

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.CLICK));
	private final ConfigValue<Integer> reactionDelay = setting(
			ConfigValues.ofInt("reaction_delay", 0, 0, 500));
	private final ConfigValue<Integer> attackDelay = setting(
			ConfigValues.ofInt("attack_delay", 0, 0, 500));
	private final ConfigValue<Boolean> autoSwap = setting(ConfigValues.ofBoolean("auto_swap", true));
	private final ConfigValue<Integer> swapBackDelay = setting(
			ConfigValues.ofInt("swap_back_delay", 1, 0, 20));
	private final ConfigValue<Boolean> swapBack = setting(ConfigValues.ofBoolean("swap_back", false));

	private PlayerEntity currentTarget;
	private long targetSince;
	private long nextAttackAt;
	private long restoreAt;
	private int previousSlot = -1;
	private int swappedToSlot = -1;
	private boolean clickSwapPending;

	public ShieldBreakerFeature() {
		super("shieldbreaker", "ShieldBreaker", "Breaks a blocking player's shield with an axe.",
				FeatureCategory.COMBAT);
		instance = this;
		mode.format(value -> value == Mode.CLICK ? "Click" : "Normal");
		reactionDelay.format(value -> value + " ms");
		attackDelay.format(value -> value + " ms");
		swapBackDelay.format(value -> value + " ticks");
	}

	@Override
	protected void onEnable() {
		resetTimers();
	}

	@Override
	protected void onDisable() {
		restoreSlot();
		currentTarget = null;
		resetTimers();
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || !client.isWindowFocused()) {
			restoreSlot();
			currentTarget = null;
			resetTimers();
			return;
		}

		long now = System.nanoTime();
		PlayerEntity target = shieldTarget(client);
		boolean shouldPrepare = target != null && mode.value() == Mode.NORMAL;

		if (swapBack.value() && previousSlot >= 0 && restoreAt > 0L && now >= restoreAt) {
			restoreSlot();
			if (mode.value() == Mode.NORMAL && target != null) {
				return;
			}
		}

		if (!shouldPrepare) {
			currentTarget = null;
			targetSince = 0L;
			if (swapBack.value() && previousSlot >= 0) {
				if (restoreAt == 0L) {
					restoreAt = now + swapBackDelay.value() * 50_000_000L;
				}
				if (now >= restoreAt) {
					restoreSlot();
				}
			}
			return;
		}

		if (target != currentTarget) {
			currentTarget = target;
			targetSince = now;
			restoreAt = 0L;
		}

		boolean holdingAxe = client.player.getMainHandStack().getItem() instanceof AxeItem;
		if (!holdingAxe && (!autoSwap.value() || !selectAxe(client))) {
			return;
		}
		if (mode.value() == Mode.CLICK) {
			return;
		}

		if (now - targetSince < reactionDelay.value() * 1_000_000L || now < nextAttackAt
				|| client.player.getAttackCooldownProgress(0.0F) < 0.9F) {
			return;
		}
		if (client.options.attackKey.isPressed()) {
			return;
		}

		client.interactionManager.attackEntity(client.player, target);
		client.player.swingHand(Hand.MAIN_HAND);
		nextAttackAt = now + attackDelay.value() * 1_000_000L;
	}

	public static void beforeAttack(PlayerEntity player, Entity target) {
		ShieldBreakerFeature feature = instance;
		if (feature == null || !feature.enabled() || !feature.autoSwap.value()) {
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != player || !(target instanceof PlayerEntity targetPlayer)
				|| feature.shieldTarget(client) != targetPlayer
				|| player.getMainHandStack().getItem() instanceof AxeItem
				|| !feature.selectAxe(client)) {
			return;
		}
		feature.clickSwapPending = true;
	}

	public static void afterAttack(PlayerEntity player) {
		ShieldBreakerFeature feature = instance;
		if (feature == null || MinecraftClient.getInstance().player != player
				|| (!feature.clickSwapPending
						&& (feature.mode.value() != Mode.NORMAL || feature.previousSlot < 0))) {
			return;
		}
		feature.clickSwapPending = false;
		if (feature.swapBack.value()) {
			feature.restoreAt = System.nanoTime() + feature.swapBackDelay.value() * 50_000_000L;
		}
	}

	private PlayerEntity shieldTarget(MinecraftClient client) {
		if (!(client.crosshairTarget instanceof EntityHitResult hit)
				|| !(hit.getEntity() instanceof PlayerEntity target)
				|| target == client.player
				|| !target.isAlive()
				|| !target.isBlocking()
				|| !target.isUsingItem()
				|| !target.getActiveItem().isOf(Items.SHIELD)
				|| client.player.squaredDistanceTo(target) > 36.0D) {
			return null;
		}

		Vec3d targetPosition = new Vec3d(target.getX(), target.getY(), target.getZ());
		Vec3d toAttacker = client.player.getEyePos().subtract(targetPosition);
		Vec3d horizontalToAttacker = new Vec3d(toAttacker.x, 0.0D, toAttacker.z);
		if (horizontalToAttacker.lengthSquared() == 0.0D) {
			return target;
		}

		Vec3d facing = target.getRotationVec(1.0F);
		Vec3d horizontalFacing = new Vec3d(facing.x, 0.0D, facing.z);
		return horizontalFacing.dotProduct(horizontalToAttacker) >= 0.0D ? target : null;
	}

	private boolean selectAxe(MinecraftClient client) {
		for (int slot = 0; slot < 9; slot++) {
			if (!(client.player.getInventory().getStack(slot).getItem() instanceof AxeItem)) {
				continue;
			}
			if (previousSlot < 0) {
				previousSlot = client.player.getInventory().getSelectedSlot();
			}
			swappedToSlot = slot;
			client.player.getInventory().setSelectedSlot(slot);
			return true;
		}
		return false;
	}

	private void restoreSlot() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (previousSlot >= 0 && client.player != null
				&& client.player.getInventory().getSelectedSlot() == swappedToSlot) {
			client.player.getInventory().setSelectedSlot(previousSlot);
		}
		previousSlot = -1;
		swappedToSlot = -1;
		restoreAt = 0L;
		clickSwapPending = false;
	}

	private void resetTimers() {
		targetSince = 0L;
		nextAttackAt = 0L;
		restoreAt = 0L;
	}
}

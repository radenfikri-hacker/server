package com.birowo.client.features.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

/**
 * Attacks the entity under the crosshair through the interaction manager.
 *
 * <p>The cooldown threshold is checked before the attack. The post-attack delay starts only
 * after the interaction manager completes the attack, including attacks deferred by silent aim.
 */
public final class TriggerBotFeature extends Feature {
	private static TriggerBotFeature instance;

	/**
	 * The smallest number of ticks between two attacks.
	 */
	private static final int MINIMUM_DELAY = 1;

	/**
	 * The greatest distance at which a target is attacked, in blocks.
	 */
	private static final int MAXIMUM_RANGE = 6;

	private final ConfigValue<Boolean> playersOnly = setting(ConfigValues.ofBoolean("players_only", true));

	private final ConfigValue<Boolean> cooldown = setting(ConfigValues.ofBoolean("cooldown", true));

	private final ConfigValue<Integer> charge = setting(ConfigValues.ofInt("charge", 100, 0, 100));

	private final ConfigValue<Integer> delay = setting(ConfigValues.ofInt("delay", 0, 0, 20));

	private final ConfigValue<Integer> range = setting(ConfigValues.ofInt("range", 4, 1, 6));

	/**
	 * How many ticks are left before the next attack.
	 */
	private int waiting;
	private Entity pendingTarget;

	public TriggerBotFeature() {
		super("triggerbot", "TriggerBot", "Attacks the target the player is looking at.",
				FeatureCategory.COMBAT);
		instance = this;
	}

	@Override
	protected void onEnable() {
		waiting = 0;
		pendingTarget = null;
	}

	@Override
	protected void onDisable() {
		waiting = 0;
		pendingTarget = null;
	}

	@Override
	public void onTick() {
		waiting = Math.max(0, waiting - 1);

		MinecraftClient client = MinecraftClient.getInstance();

		if (client.player == null || client.world == null || client.interactionManager == null) {
			return;
		}

		// The interface and the screens of the game take the mouse away, so nothing is attacked
		// while one of them is open.
		if (client.currentScreen != null) {
			return;
		}

		HitResult hit = client.crosshairTarget;

		if (!(hit instanceof EntityHitResult entityHit)) {
			return;
		}

		Entity target = entityHit.getEntity();

		if (target == client.player || !target.isAlive()) {
			return;
		}

		if (target instanceof PlayerEntity player) {
			if (player.isCreative() || player.isSpectator()) {
				return;
			}
		} else if (playersOnly.value()) {
			return;
		}
		double reach = Math.min(range.value(), MAXIMUM_RANGE);

		if (client.player.squaredDistanceTo(target) > reach * reach) {
			return;
		}

		// Follow Prestige's cooldown gate using the player's actual attack charge.
		if (cooldown.value() && !charged(client)) {
			return;
		}

		if (waiting > 0) {
			return;
		}

		attack(client, target);
	}

	/**
	 * Whether the weapon of the player is charged enough to be swung.
	 *
	 * <p>The game counts how many ticks have passed since the last attack and divides them by
	 * the time the weapon needs to be charged. A weapon that is fully charged deals its full
	 * damage; one that is not deals less, and the amount it deals grows with every tick.
	 *
	 * @param client the client the player belongs to
	 * @return whether the weapon is charged enough
	 */
	private boolean charged(MinecraftClient client) {
		return cooldownReady(client.player.getAttackCooldownProgress(0.0F), charge.value());
	}

	static boolean cooldownReady(float progress, int charge) {
		int needed = Math.max(0, Math.min(100, charge));
		return progress >= needed / 100.0F;
	}

	public static void onAttackRegistered(Entity target) {
		TriggerBotFeature feature = instance;
		if (feature != null && feature.enabled() && target != null && feature.pendingTarget == target) {
			feature.waiting = Math.max(MINIMUM_DELAY, feature.delay.value()) - 1;
			feature.pendingTarget = null;
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.player != null) {
				client.player.swingHand(Hand.MAIN_HAND);
			}
		}
	}

	/**
	 * Sends the attack through the interaction manager so silent-rotation and combat hooks can
	 * validate or defer it before it reaches the server.
	 *
	 * @param client the client the player belongs to
	 * @param target the entity that is attacked
	 */
	private void attack(MinecraftClient client, Entity target) {
		if (client.interactionManager != null && client.player != null) {
			pendingTarget = target;
			client.interactionManager.attackEntity(client.player, target);
		}
	}
}

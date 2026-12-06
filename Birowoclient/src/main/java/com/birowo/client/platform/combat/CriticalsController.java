package com.birowo.client.platform.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.math.Vec3d;

/**
 * Applies the attack timing and movement offsets used by Criticals.
 */
public final class CriticalsController {
	private static volatile boolean enabled;
	private static volatile Mode mode = Mode.LEGIT;
	private static Entity pendingTarget;
	private static int ticksUntilAttack;
	private static boolean replayingAttack;

	private CriticalsController() {
	}

	public static void configure(boolean enabled, Mode mode) {
		CriticalsController.enabled = enabled;
		CriticalsController.mode = mode == null ? Mode.LEGIT : mode;
	}

	public static boolean beforeAttack(ClientPlayerEntity player, Entity target) {
		if (!enabled || replayingAttack || pendingTarget != null || !canCrit(player) || target == null) {
			return false;
		}

		if (mode == Mode.SILENT) {
			sendOffset(player, 0.0625D);
			sendOffset(player, 0.0D);
			return false;
		}

		pendingTarget = target;
		if (mode == Mode.LEGIT) {
			player.jump();
			ticksUntilAttack = 6;
		} else {
			Vec3d velocity = player.getVelocity();
			player.setVelocity(velocity.x, velocity.y + 0.15D, velocity.z);
			ticksUntilAttack = 1;
		}
		return true;
	}

	public static boolean cancelSwing() {
		return enabled && !replayingAttack && pendingTarget != null && ticksUntilAttack > 0;
	}

	public static void tick() {
		if (pendingTarget == null) {
			return;
		}
		if (ticksUntilAttack > 0) {
			ticksUntilAttack--;
			return;
		}

		MinecraftClient client = MinecraftClient.getInstance();
		Entity target = pendingTarget;
		pendingTarget = null;
		if (enabled && client.player != null && client.world != null && client.interactionManager != null
				&& target.isAlive() && client.crosshairTarget != null
				&& client.crosshairTarget.getType() == net.minecraft.util.hit.HitResult.Type.ENTITY) {
			replayingAttack = true;
			try {
				client.interactionManager.attackEntity(client.player, target);
			} finally {
				replayingAttack = false;
			}
		}
		ticksUntilAttack = 0;
	}

	public static void reset() {
		pendingTarget = null;
		ticksUntilAttack = 0;
		replayingAttack = false;
	}

	private static void sendOffset(ClientPlayerEntity player, double yOffset) {
		player.networkHandler.sendPacket(new PlayerMoveC2SPacket.PositionAndOnGround(
				player.getX(), player.getY() + yOffset, player.getZ(), false, player.horizontalCollision));
	}

	private static boolean canCrit(ClientPlayerEntity player) {
		return player.isOnGround() && !player.isSubmergedInWater() && !player.isInLava() && !player.isClimbing();
	}

	public enum Mode {
		LEGIT,
		MINIMAL,
		SILENT
	}
}

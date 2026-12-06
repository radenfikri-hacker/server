package com.birowo.client.platform.combat;

import java.util.concurrent.ThreadLocalRandom;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;

/**
 * Schedules a randomized forward-input release after a qualifying player attack.
 */
public final class WtapController {
	private static boolean enabled;
	private static double chance;
	private static double minimumHoldMillis;
	private static double maximumHoldMillis;
	private static double minimumReactionMillis;
	private static double maximumReactionMillis;
	private static boolean tapPending;
	private static boolean forwardReleased;
	private static long reactionUntil;
	private static long releaseUntil;

	private WtapController() {
	}

	public static void configure(boolean enabled, double chance, double minimumHoldMillis,
			double maximumHoldMillis, double minimumReactionMillis, double maximumReactionMillis) {
		WtapController.enabled = enabled;
		WtapController.chance = Math.max(0.0D, Math.min(100.0D, chance));
		WtapController.minimumHoldMillis = Math.max(0.0D, Math.min(minimumHoldMillis, maximumHoldMillis));
		WtapController.maximumHoldMillis = Math.max(minimumHoldMillis, maximumHoldMillis);
		WtapController.minimumReactionMillis = Math.max(0.0D,
				Math.min(minimumReactionMillis, maximumReactionMillis));
		WtapController.maximumReactionMillis = Math.max(minimumReactionMillis, maximumReactionMillis);
		if (!enabled) {
			clear();
		}
	}

	public static void onAttack(PlayerEntity attacker, PlayerEntity target) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!enabled || tapPending || forwardReleased || attacker == null || attacker != client.player
				|| target == null || target == attacker || !attacker.isSprinting()
				|| !client.options.forwardKey.isPressed()
				|| ThreadLocalRandom.current().nextFloat() * 100.0F > chance) {
			return;
		}
		reactionUntil = System.nanoTime() + randomDuration(minimumReactionMillis, maximumReactionMillis);
		tapPending = true;
	}

	public static void tick() {
		if (!enabled) {
			clear();
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.currentScreen != null || !isForwardPhysicallyPressed(client)) {
			clear();
			return;
		}

		long now = System.nanoTime();
		if (tapPending && now >= reactionUntil) {
			tapPending = false;
			forwardReleased = true;
			releaseUntil = now + randomDuration(minimumHoldMillis, maximumHoldMillis);
		} else if (forwardReleased && now >= releaseUntil) {
			forwardReleased = false;
			releaseUntil = 0L;
		}
	}

	public static boolean suppressForward() {
		return enabled && forwardReleased;
	}

	private static long randomDuration(double minimumMillis, double maximumMillis) {
		double durationMillis = minimumMillis >= maximumMillis ? minimumMillis
				: ThreadLocalRandom.current().nextDouble(minimumMillis, Math.nextUp(maximumMillis));
		return (long) (durationMillis * 1_000_000.0D);
	}

	private static boolean isForwardPhysicallyPressed(MinecraftClient client) {
		if (client.getWindow() == null) {
			return false;
		}
		return GLFW.glfwGetKey(client.getWindow().getHandle(), GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS;
	}

	private static void clear() {
		tapPending = false;
		forwardReleased = false;
		reactionUntil = 0L;
		releaseUntil = 0L;
	}
}

package com.birowo.client.platform.render;

public final class TotemAnimationController {
	private static volatile int extraTicks;

	private TotemAnimationController() {
	}

	public static void configure(int ticks) {
		extraTicks = Math.max(0, Math.min(20, ticks));
	}

	public static int extraTicks() {
		return extraTicks;
	}
}

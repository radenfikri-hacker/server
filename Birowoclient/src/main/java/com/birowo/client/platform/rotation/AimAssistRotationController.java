package com.birowo.client.platform.rotation;

/**
 * Owns silent rotations for AimAssist only.
 */
public final class AimAssistRotationController {
	private static volatile boolean active;
	private static volatile float yaw;
	private static volatile float pitch;

	private AimAssistRotationController() {
	}

	public static void set(float yaw, float pitch) {
		AimAssistRotationController.yaw = yaw;
		AimAssistRotationController.pitch = pitch;
		active = true;
	}

	public static void clear() {
		active = false;
	}

	public static boolean active() {
		return active;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	public static float packetYaw(float original) {
		return active ? yaw : original;
	}

	public static float packetPitch(float original) {
		return active ? pitch : original;
	}

}

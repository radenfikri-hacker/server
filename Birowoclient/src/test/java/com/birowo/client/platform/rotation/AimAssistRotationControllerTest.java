package com.birowo.client.platform.rotation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AimAssistRotationControllerTest {
	@AfterEach
	void resetController() {
		AimAssistRotationController.clear();
	}

	@Test
	void usesAimAssistRotationForMovementPackets() {
		AimAssistRotationController.set(45.0F, 20.0F);

		assertTrue(AimAssistRotationController.active());
		assertEquals(45.0F, AimAssistRotationController.packetYaw(0.0F));
		assertEquals(20.0F, AimAssistRotationController.packetPitch(0.0F));
	}

	@Test
	void leavesMovementPacketRotationAloneWhenAimAssistIsInactive() {
		AimAssistRotationController.clear();

		assertFalse(AimAssistRotationController.active());
		assertEquals(10.0F, AimAssistRotationController.packetYaw(10.0F));
		assertEquals(-5.0F, AimAssistRotationController.packetPitch(-5.0F));
	}
}

package com.birowo.client.features.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class PlayerActivityDebugFeatureTest {
	@Test
	void reportsChangedBlockCountAndActualVerticalRange() {
		int[] before = new int[2 * 4096];
		int[] after = before.clone();
		after[10 << 8] = 1;
		after[4096 + (12 << 8)] = 2;

		assertEquals(new PlayerActivityDebugFeature.ChangeSummary(2, 70, 88),
				PlayerActivityDebugFeature.summarizeChanges(before, after, 60));
	}

	@Test
	void countsOnlyItemEntitiesNotPreviouslySeenInTheChunk() {
		UUID dropped = UUID.randomUUID();
		var seen = new HashMap<UUID, Long>();

		assertTrue(PlayerActivityDebugFeature.isNewDrop(dropped, seen, 100L));
		assertFalse(PlayerActivityDebugFeature.isNewDrop(dropped, seen, 200L));
		assertEquals(200L, seen.get(dropped));
	}

	@Test
	void ranksOnlyRepeatedOrCombinedActivitySignals() {
		assertEquals(1, PlayerActivityDebugFeature.activityScore(5, 0, 0, 2));
		assertTrue(PlayerActivityDebugFeature.activityScore(6, 0, 0, 3) >= 2);
		assertTrue(PlayerActivityDebugFeature.activityScore(0, 0, 2, 0) >= 2);
		assertTrue(PlayerActivityDebugFeature.activityScore(6, 3, 0, 0) >= 2);
	}

	@Test
	void suppressesWeakActivityAndUsesScoreBasedChunkColors() {
		assertFalse(PlayerActivityDebugFeature.isSignificantActivity(1));
		assertTrue(PlayerActivityDebugFeature.isSignificantActivity(2));
		assertTrue(PlayerActivityDebugFeature.activityColor(2)
				!= PlayerActivityDebugFeature.activityColor(3));
		assertTrue(PlayerActivityDebugFeature.activityColor(5)
				!= PlayerActivityDebugFeature.activityColor(8));
	}

	@Test
	void identifiesPistonSoundEvents() {
		assertTrue(PlayerActivityDebugFeature.isPistonSound("minecraft:block.piston.extend"));
		assertFalse(PlayerActivityDebugFeature.isPistonSound("minecraft:block.chest.open"));
	}

	@Test
	void categorizesChestOpenPistonAndOtherUndergroundSounds() {
		assertTrue(PlayerActivityDebugFeature.isChestOpenSound("minecraft:block.chest.open"));
		assertTrue(PlayerActivityDebugFeature.isChestOpenSound("minecraft:block.ender_chest.open"));
		assertFalse(PlayerActivityDebugFeature.isChestOpenSound("minecraft:block.chest.close"));
		assertEquals(PlayerActivityDebugFeature.SoundCategory.PISTON,
				PlayerActivityDebugFeature.soundCategory("minecraft:block.piston.extend"));
		assertEquals(PlayerActivityDebugFeature.SoundCategory.CHEST_OPEN,
				PlayerActivityDebugFeature.soundCategory("minecraft:block.chest.open"));
		assertEquals(PlayerActivityDebugFeature.SoundCategory.OTHER,
				PlayerActivityDebugFeature.soundCategory("minecraft:block.stone.break"));
	}

	@Test
	void ignoresSurfaceActivity() {
		assertTrue(PlayerActivityDebugFeature.isUnderground(55, 60));
		assertFalse(PlayerActivityDebugFeature.isUnderground(56, 60));
	}

	@Test
	void ignoresBlockChangesAtRecentlyMinedPositionsOnly() {
		Map<Long, Long> ownBreaks = new HashMap<>();
		ownBreaks.put(123L, 1_000L);

		assertTrue(PlayerActivityDebugFeature.isRecentSelfBreak(123L, ownBreaks, 2_000L));
		assertFalse(PlayerActivityDebugFeature.isRecentSelfBreak(456L, ownBreaks, 2_000L));
		assertFalse(PlayerActivityDebugFeature.isRecentSelfBreak(123L, ownBreaks, 20_000L));
	}
}

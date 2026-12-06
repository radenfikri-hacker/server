package com.birowo.client.features.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.util.math.BlockPos;

class ChunkFinderFeatureTest {
	@Test
	void sensitivityControlsSignalScoreThreshold() {
		assertFalse(ChunkFinderFeature.reachesThreshold(29, 6));
		assertTrue(ChunkFinderFeature.reachesThreshold(30, 6));
	}

	@Test
	void clampsSensitivityToSupportedRange() {
		assertFalse(ChunkFinderFeature.reachesThreshold(4, 0));
		assertTrue(ChunkFinderFeature.reachesThreshold(5, 0));
		assertFalse(ChunkFinderFeature.reachesThreshold(49, 11));
		assertTrue(ChunkFinderFeature.reachesThreshold(50, 11));
	}

	@Test
	void amethystLightSignalsCarryMoreWeightThanGrowthSignals() {
		assertTrue(ChunkFinderFeature.scoreForSignals(1, 0, 0, 0, 0, 0)
				> ChunkFinderFeature.scoreForSignals(0, 1, 0, 0, 0, 0));
	}

	@Test
	void nearbyAmethystCellsCanJoinOneGeodeAcrossChunkEdges() {
		assertTrue(ChunkFinderFeature.withinAmethystCluster(new BlockPos(15, 20, 0),
				new BlockPos(20, 24, 5)));
		assertFalse(ChunkFinderFeature.withinAmethystCluster(new BlockPos(15, 20, 0),
				new BlockPos(21, 20, 0)));
	}

	@Test
	void signalCountsAreCappedToAvoidOneFeatureDominatingTheScore() {
		assertEquals(152, ChunkFinderFeature.scoreForSignals(100, 100, 100, 100, 100, 100));
	}

	@Test
	void aCandidateMustHaveASignalAndReachTheThreshold() {
		assertFalse(ChunkFinderFeature.isCandidate(20, 0, 1));
		assertFalse(ChunkFinderFeature.isCandidate(4, 1, 1));
		assertTrue(ChunkFinderFeature.isCandidate(5, 1, 1));
	}

	@Test
	void usesDistinctColorsForIncreasingEvidence() {
		assertTrue(ChunkFinderFeature.colorForScore(7) != ChunkFinderFeature.colorForScore(5));
		assertTrue(ChunkFinderFeature.colorForScore(12) != ChunkFinderFeature.colorForScore(7));
		assertTrue(ChunkFinderFeature.colorForScore(18) != ChunkFinderFeature.colorForScore(12));
	}

	@Test
	void colorBandsProgressFromGreenToRedAsEvidenceGetsStronger() {
		assertEquals(0xFF61D477, ChunkFinderFeature.colorForScore(5));
		assertEquals(0xFFFFD34D, ChunkFinderFeature.colorForScore(7));
		assertEquals(0xFFFF8C42, ChunkFinderFeature.colorForScore(12));
		assertEquals(0xFFFF4A4A, ChunkFinderFeature.colorForScore(18));
	}
}

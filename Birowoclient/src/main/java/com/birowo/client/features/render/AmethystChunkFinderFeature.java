package com.birowo.client.features.render;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.ScreenProjection;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.ViewProjection;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Spreads a score from loaded chunks containing amethyst buds and marks scored neighbours.
 */
public final class AmethystChunkFinderFeature extends Feature implements WorldRenderable, HudRenderable {
	private static final int MAX_MARK_DISTANCE = 50;
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final int FILL_COLOR = 0x50C882FF;
	private static final int EDGE_COLOR = 0xFFC882FF;
	private static final int LABEL_COLOR = 0xFFFFAABE;

	private final ConfigValue<Integer> spreadRadius = setting(ConfigValues.ofInt("spread_radius", 4, 2, 16));
	private final ConfigValue<Integer> sensitivity = setting(ConfigValues.ofInt("sensitivity", 3, 1, 20));
	private final ConfigValue<Boolean> numbers = setting(ConfigValues.ofBoolean("numbers", true));
	private final ConfigValue<Boolean> autoAdjust = setting(ConfigValues.ofBoolean("auto_adjust", false));

	private final Map<Long, Integer> scoreByChunk = new HashMap<>();
	private final Map<Long, Integer> contributionByChunk = new HashMap<>();
	private final Set<Long> scannedChunks = new HashSet<>();
	private final Map<Long, Integer> visibleScores = new HashMap<>();
	private ClientWorld world;
	private ChunkPos lastUndergroundChunk;
	private ChunkPos logoffChunk;
	private ChunkPos lastPlayerChunk;
	private int knownSpreadRadius = spreadRadius.value();
	private List<ChunkPos> pending = List.of();
	private int pendingIndex;
	private int scanRefreshTicks;
	private boolean refreshPending = true;

	public AmethystChunkFinderFeature() {
		super("amethyst-chunk-finder", "Amethyst Chunk Finder",
				"Scores nearby loaded chunks by adjacent amethyst-bud evidence.",
				FeatureCategory.RENDER);
	}

	@Override
	protected void onEnable() {
		reset();
		world = null;
		knownSpreadRadius = spreadRadius.value();
	}

	@Override
	protected void onDisable() {
		reset();
		world = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			if (lastUndergroundChunk != null) {
				logoffChunk = lastUndergroundChunk;
			}
			reset();
			world = null;
			return;
		}

		if (client.world != world || spreadRadius.value() != knownSpreadRadius) {
			if (client.world != world && lastUndergroundChunk != null) {
				logoffChunk = lastUndergroundChunk;
			}
			reset();
			world = client.world;
			knownSpreadRadius = spreadRadius.value();
			lastPlayerChunk = client.player.getChunkPos();
		} else {
			ChunkPos playerChunk = client.player.getChunkPos();
			if (!playerChunk.equals(lastPlayerChunk)) {
				lastPlayerChunk = playerChunk;
				pending = List.of();
				pendingIndex = 0;
				refreshPending = true;
				scanRefreshTicks = 0;
			}
		}

		if (client.player.getY() <= 0.0D) {
			lastUndergroundChunk = client.player.getChunkPos();
		}

		removeUnloaded(client.world);
		scanNearbyChunks(client);
		updateVisible(client);
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || visibleScores.isEmpty()) {
			return;
		}

		Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		VertexConsumer fills = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());

		for (long key : visibleScores.keySet()) {
			int x = ChunkPos.getPackedX(key) << 4;
			int z = ChunkPos.getPackedZ(key) << 4;
			double minX = x - camera.x;
			double minY = 63.0D - camera.y;
			double minZ = z - camera.z;
			double maxX = minX + 16.0D;
			double maxY = minY + 0.1D;
			double maxZ = minZ + 16.0D;

			ShapeRenderer.drawBoxFill(fills, entry, minX, minY, minZ, maxX, maxY, maxZ, FILL_COLOR, FILL_COLOR);
			ShapeRenderer.drawBoxEdges(lines, entry, minX, minY, minZ, maxX, maxY, maxZ, EDGE_COLOR, 1.0F);
			ShapeRenderer.drawBoxEdges(lines, entry, minX + 0.12D, minY, minZ + 0.12D,
					maxX - 0.12D, maxY, maxZ - 0.12D, EDGE_COLOR, 1.0F);
		}
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}

		if (numbers.value() && !visibleScores.isEmpty()) {
			ChunkPos playerChunk = client.player.getChunkPos();
			for (Map.Entry<Long, Integer> entry : visibleScores.entrySet()) {
				int chunkX = ChunkPos.getPackedX(entry.getKey());
				int chunkZ = ChunkPos.getPackedZ(entry.getKey());
				int distance = Math.max(Math.abs(chunkX - playerChunk.x), Math.abs(chunkZ - playerChunk.z));
				int alpha = distance < 5 ? (int) (0xFF * distance / 5.0D) : 0xFF;
				if (alpha == 0) {
					continue;
				}

				Vec3d point = new Vec3d(chunkX * 16.0D + 8.0D, 64.5D, chunkZ * 16.0D + 8.0D);
				ScreenProjection.ScreenPoint projected = ViewProjection.project(client, point,
						client.getWindow().getScaledWidth(), client.getWindow().getScaledHeight());
				if (projected == null) {
					continue;
				}

				String label = Integer.toString(entry.getValue());
				int textWidth = client.textRenderer.getWidth(label);
				context.drawText(client.textRenderer, label, (int) projected.x() - textWidth / 2,
						(int) projected.y() - client.textRenderer.fontHeight / 2,
						alpha << 24 | LABEL_COLOR & 0xFFFFFF, true);
			}
		}

	}

	private void scanNearbyChunks(MinecraftClient client) {
		if (pendingIndex >= pending.size()) {
			if (!refreshPending && ++scanRefreshTicks < 20) {
				return;
			}
			scanRefreshTicks = 0;
			refreshPending = false;
			pending = pendingChunks(client);
			pendingIndex = 0;
		}

		long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
		while (pendingIndex < pending.size() && System.nanoTime() < deadline) {
			scanChunk(client, pending.get(pendingIndex++));
		}

		if (pendingIndex >= pending.size()) {
			pending = List.of();
			pendingIndex = 0;
		}
	}

	private List<ChunkPos> pendingChunks(MinecraftClient client) {
		ChunkPos centre = client.player.getChunkPos();
		int radius = Math.min(client.options.getViewDistance().getValue() + 2, 32);
		List<ChunkPos> pendingChunks = new ArrayList<>();

		for (int x = centre.x - radius; x <= centre.x + radius; x++) {
			for (int z = centre.z - radius; z <= centre.z + radius; z++) {
				long key = ChunkPos.toLong(x, z);
				if (scannedChunks.contains(key) || !client.world.isChunkLoaded(x, z)) {
					continue;
				}
				pendingChunks.add(new ChunkPos(x, z));
			}
		}

		pendingChunks.sort((left, right) -> Long.compare(distanceSquared(left, centre), distanceSquared(right, centre)));
		return pendingChunks;
	}

	private static long distanceSquared(ChunkPos left, ChunkPos right) {
		long dx = (long) left.x - right.x;
		long dz = (long) left.z - right.z;
		return dx * dx + dz * dz;
	}

	private void scanChunk(MinecraftClient client, ChunkPos nearest) {
		long key = nearest.toLong();
		scannedChunks.add(key);
		WorldChunk chunk = client.world.getChunkManager().getChunk(nearest.x, nearest.z, ChunkStatus.FULL, false)
				instanceof WorldChunk loaded ? loaded : null;
		if (chunk == null) {
			scannedChunks.remove(key);
			return;
		}

		int contribution = containsBud(chunk) ? 1 : 0;
		contributionByChunk.put(key, contribution);
		if (contribution != 0) {
			addContribution(nearest.x, nearest.z, contribution);
		}
	}

	private static boolean containsBud(WorldChunk chunk) {
		for (ChunkSection section : chunk.getSectionArray()) {
			if (section == null || section.isEmpty()) {
				continue;
			}
			for (int index = 0; index < 4096; index++) {
				BlockState state = section.getBlockState(index & 15, index >>> 8, index >>> 4 & 15);
				if (state.isOf(Blocks.SMALL_AMETHYST_BUD) || state.isOf(Blocks.MEDIUM_AMETHYST_BUD)
						|| state.isOf(Blocks.LARGE_AMETHYST_BUD)) {
					return true;
				}
			}
		}
		return false;
	}

	private void addContribution(int chunkX, int chunkZ, int amount) {
		int radius = spreadRadius.value();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int x = chunkX + dx;
				int z = chunkZ + dz;
				long key = ChunkPos.toLong(x, z);
				scoreByChunk.compute(key, (ignored, current) -> {
					int next = (current == null ? 0 : current) + amount;
					return next <= 0 ? null : next;
				});
			}
		}
	}

	private void removeUnloaded(ClientWorld currentWorld) {
		var iterator = contributionByChunk.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<Long, Integer> entry = iterator.next();
			int x = ChunkPos.getPackedX(entry.getKey());
			int z = ChunkPos.getPackedZ(entry.getKey());
			if (currentWorld.isChunkLoaded(x, z)) {
				continue;
			}

			if (entry.getValue() > 0) {
				addContribution(x, z, -entry.getValue());
			}
			scannedChunks.remove(entry.getKey());
			iterator.remove();
		}
	}

	private void updateVisible(MinecraftClient client) {
		visibleScores.clear();
		ChunkPos centre = client.player.getChunkPos();
		for (Map.Entry<Long, Integer> entry : scoreByChunk.entrySet()) {
			long key = entry.getKey();
			int x = ChunkPos.getPackedX(key);
			int z = ChunkPos.getPackedZ(key);
			if (Math.max(Math.abs(x - centre.x), Math.abs(z - centre.z)) > MAX_MARK_DISTANCE
					|| entry.getValue() < sensitivity.value()
					|| !client.world.isChunkLoaded(x, z)) {
				continue;
			}
			int logoffRange = logoffChunk == null ? 0 : spreadRadius.value() + 1;
			if (logoffChunk != null && Math.abs(x - logoffChunk.x) <= logoffRange
					&& Math.abs(z - logoffChunk.z) <= logoffRange) {
				continue;
			}
			visibleScores.put(key, entry.getValue());
		}

		if (autoAdjust.value()) {
			keepComponentMaxima();
		}
	}

	private void keepComponentMaxima() {
		Set<Long> seen = new HashSet<>();
		Set<Long> retained = new HashSet<>();
		for (long start : visibleScores.keySet()) {
			if (!seen.add(start)) {
				continue;
			}

			List<Long> component = new ArrayList<>();
			ArrayDeque<Long> queue = new ArrayDeque<>();
			queue.add(start);
			int maximum = 0;
			while (!queue.isEmpty()) {
				long current = queue.removeFirst();
				component.add(current);
				maximum = Math.max(maximum, visibleScores.get(current));
				int x = ChunkPos.getPackedX(current);
				int z = ChunkPos.getPackedZ(current);
				long[] neighbours = {
						ChunkPos.toLong(x + 1, z), ChunkPos.toLong(x - 1, z),
						ChunkPos.toLong(x, z + 1), ChunkPos.toLong(x, z - 1)
				};
				for (long neighbour : neighbours) {
					if (visibleScores.containsKey(neighbour) && seen.add(neighbour)) {
						queue.addLast(neighbour);
					}
				}
			}

			for (long key : component) {
				if (visibleScores.get(key) == maximum) {
					retained.add(key);
				}
			}
		}

		visibleScores.keySet().retainAll(retained);
	}

	private void reset() {
		scoreByChunk.clear();
		contributionByChunk.clear();
		scannedChunks.clear();
		visibleScores.clear();
		pending = List.of();
		pendingIndex = 0;
		scanRefreshTicks = 0;
		refreshPending = true;
	}
}

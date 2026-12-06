package com.birowo.client.features.render;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.gui.GuiTheme;
import com.birowo.client.platform.screen.GuiShapes;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Summarizes underground block, farm, item-drop and sound activity in loaded Overworld chunks.
 */
public final class PlayerActivityDebugFeature extends Feature implements WorldRenderable, HudRenderable {
	private static final int SECTION_VOLUME = 4096;
	private static final int SNAPSHOT_CAPACITY = 32;
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final long MARK_LIFETIME_MS = 90_000L;
	private static final long SELF_BREAK_IGNORE_MS = 15_000L;
	private static final long NOTIFICATION_COOLDOWN_MS = 5_000L;
	private static final int MAX_CHANGES_RECORDED = 64;
	private static final int[] ACTIVITY_COLORS = { 0xFF52D6D0, 0xFFFFD34D, 0xFFFF8C42, 0xFFFF4A4A };
	private static volatile PlayerActivityDebugFeature activeInstance;

	private final ConfigValue<Integer> usage = setting(ConfigValues.ofInt("usage", 5, 0, 10));
	private final ConfigValue<Boolean> showMapped = setting(ConfigValues.ofBoolean("show_mapped_chunks", false));
	private final ConfigValue<Boolean> notifications = setting(ConfigValues.ofBoolean("notifications", false));

	private final LinkedHashMap<Long, ChunkSnapshot> snapshots = new LinkedHashMap<>(64, 0.75F, true);
	private final LinkedHashMap<Long, ActivityMarker> activity = new LinkedHashMap<>();
	private final Map<UUID, Long> knownDrops = new HashMap<>();
	private final Map<Long, Long> lastNotification = new HashMap<>();
	private final Map<Long, Long> selfBrokenBlocks = new HashMap<>();
	private ClientWorld world;
	private List<ChunkPos> candidates = List.of();
	private ScanCursor scan;
	private int ticks;
	private long scanSequence;
	private String alert = "";
	private long alertUntil;
	private boolean dropBaselineReady;
	private long lastGlobalNotification;

	public PlayerActivityDebugFeature() {
		super("player-activity-debug", "PlayerActivityDebug",
				"Ranks recent underground block, farm, item-drop and sound activity in loaded chunks.",
				FeatureCategory.RENDER);
	}

	@Override
	protected void onEnable() {
		reset();
		world = null;
		activeInstance = this;
	}

	@Override
	protected void onDisable() {
		reset();
		world = null;
		if (activeInstance == this) {
			activeInstance = null;
		}
	}

	static int activityScore(int blockChanges, int farmChanges, int droppedItems, int soundEvents) {
		int boundedFarmChanges = Math.min(blockChanges, farmChanges);
		int blockScore = blockChanges < 6 ? 0
				: 1 + Math.min(3, boundedFarmChanges / 3)
						+ Math.min(2, Math.max(0, blockChanges - boundedFarmChanges) / 12);
		return blockScore + Math.min(3, droppedItems) + Math.min(3, soundEvents / 2);
	}

	static boolean isSignificantActivity(int score) {
		return score >= 2;
	}

	static int activityColor(int score) {
		int band = score >= 8 ? 3 : score >= 5 ? 2 : score >= 3 ? 1 : 0;
		return ACTIVITY_COLORS[band];
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| !client.world.getRegistryKey().equals(World.OVERWORLD)) {
			reset();
			world = null;
			return;
		}
		if (client.world != world) {
			reset();
			world = client.world;
			candidates = candidateChunks(client);
		}

		long now = System.currentTimeMillis();
		recordItemDrops(client, now);
		selfBrokenBlocks.entrySet().removeIf(entry -> now - entry.getValue() > SELF_BREAK_IGNORE_MS);
		if (++ticks >= 20) {
			ticks = 0;
			candidates = candidateChunks(client);
		}
		if (candidates.isEmpty()) {
			scan = null;
		}

		activity.entrySet().removeIf(entry -> now - entry.getValue().updatedAt > MARK_LIFETIME_MS);
		lastNotification.entrySet().removeIf(entry -> now - entry.getValue() > MARK_LIFETIME_MS);

		int perTick = Math.max(1, (10 - usage.value()) / 3 + 1);
		long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
		int started = 0;
		int completed = 0;
		while (!candidates.isEmpty() && started < perTick && completed < perTick
				&& System.nanoTime() < deadline) {
			if (scan == null) {
				ChunkPos pos = candidates.get((int) Math.floorMod(scanSequence++, candidates.size()));
				WorldChunk chunk = client.world.getChunkManager().getChunk(pos.x, pos.z, ChunkStatus.FULL, false)
						instanceof WorldChunk loaded ? loaded : null;
				if (chunk == null || !client.world.isChunkLoaded(pos.x, pos.z)) {
					continue;
				}
				scan = new ScanCursor(pos.toLong(), chunk, client.world);
				started++;
			}

			WorldChunk loaded = client.world.getChunkManager().getChunk(
					ChunkPos.getPackedX(scan.key), ChunkPos.getPackedZ(scan.key), ChunkStatus.FULL, false)
					instanceof WorldChunk loadedChunk ? loadedChunk : null;
			if (loaded != scan.chunk) {
				scan = null;
				continue;
			}
			if (!scan.advance(deadline)) {
				break;
			}

			long key = scan.key;
			WorldChunk scannedChunk = scan.chunk;
			int[] surfaceY = scan.surfaceY;
			int[] fresh = scan.finish();
			scan = null;
			completed++;
			ChunkSnapshot previous = snapshots.get(key);
			ChangeSummary changes = previous != null && previous.chunk().get() == scannedChunk
					? summarizeUndergroundChanges(previous.states(), fresh, scannedChunk.getBottomY(), surfaceY,
							scannedChunk.getPos(), selfBrokenBlocks, now)
					: ChangeSummary.NONE;
			if (changes.count() > 0) {
				ActivityMarker marker = activity.computeIfAbsent(key, unused -> new ActivityMarker());
				marker.add(changes, DropSummary.NONE, SoundSummary.NONE, now);
				notifyActivity(key, marker, now);
			}
			snapshots.put(key, new ChunkSnapshot(scannedChunk, fresh, surfaceY));
			trimSnapshots();
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| !client.world.getRegistryKey().equals(World.OVERWORLD)) {
			return;
		}

		Vec3d camera = client.gameRenderer.getCamera().getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		VertexConsumer fills = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		if (showMapped.value()) {
			for (long key : snapshots.keySet()) {
				drawChunkSlab(lines, entry, camera, ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key),
						0xFF000000);
			}
		}

		for (Map.Entry<Long, ActivityMarker> result : visibleActivity()) {
			int chunkX = ChunkPos.getPackedX(result.getKey());
			int chunkZ = ChunkPos.getPackedZ(result.getKey());
			if (!client.world.isChunkLoaded(chunkX, chunkZ)) {
				continue;
			}
			ActivityMarker marker = result.getValue();
			int color = activityColor(marker.score());
			drawActivitySlab(lines, fills, entry, camera, chunkX, chunkZ, marker, color);
		}
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null
				|| !client.world.getRegistryKey().equals(World.OVERWORLD)) {
			return;
		}

		int rowHeight = client.textRenderer.fontHeight + 6;
		int y = 8;
		List<Map.Entry<Long, ActivityMarker>> visible = visibleActivity();
		if (!visible.isEmpty()) {
			String title = "RECENT CHUNK ACTIVITY";
			int titleWidth = client.textRenderer.getWidth(title);
			GuiShapes.fillRounded(context, 8, y, titleWidth + 18, rowHeight, 5, 0xE00B1018);
			GuiShapes.fillRounded(context, 10, y + 3, 2, rowHeight - 6, 1, GuiTheme.ACCENT);
			context.drawTextWithShadow(client.textRenderer, title, 16, y + 3, 0xFFFFFFFF);
			y += rowHeight + 3;
		}

		int line = 0;
		for (Map.Entry<Long, ActivityMarker> result : visible) {
			long key = result.getKey();
			int chunkX = ChunkPos.getPackedX(key);
			int chunkZ = ChunkPos.getPackedZ(key);
			if (!client.world.isChunkLoaded(chunkX, chunkZ)) {
				continue;
			}
			ActivityMarker marker = result.getValue();
			String label = "CHUNK " + chunkX + "," + chunkZ + " | " + marker.summary();
			int labelWidth = client.textRenderer.getWidth(label);
			int color = activityColor(marker.score());
			int rowY = y + line * (rowHeight + 2);
			GuiShapes.fillRounded(context, 8, rowY, labelWidth + 14, rowHeight, 5, 0xD90B1018);
			GuiShapes.fillRounded(context, 10, rowY + 3, 2, rowHeight - 6, 1, color);
			context.drawTextWithShadow(client.textRenderer, label, 16, rowY + 3, 0xFFFFFFFF);
			line++;
		}

		int width = client.getWindow().getScaledWidth();
		if (notifications.value() && System.currentTimeMillis() <= alertUntil) {
			int textWidth = client.textRenderer.getWidth(alert);
			int x = (width - textWidth) / 2;
			context.fill(x - 8, 24, x + textWidth + 8, 44, 0xD0000000);
			context.drawText(client.textRenderer, alert, x, 30, 0xFFFFFFFF, true);
		}
	}

	private void notifyActivity(long key, ActivityMarker marker, long now) {
		Long last = lastNotification.get(key);
		if (!isSignificantActivity(marker.score()) || !notifications.value()
				|| last != null && now - last < NOTIFICATION_COOLDOWN_MS
				|| now - lastGlobalNotification < NOTIFICATION_COOLDOWN_MS) {
			return;
		}
		lastNotification.put(key, now);
		lastGlobalNotification = now;
		alert = "Activity in chunk " + ChunkPos.getPackedX(key) + ", " + ChunkPos.getPackedZ(key)
				+ ": " + marker.summary();
		alertUntil = now + 3_000L;
	}

	private static void drawChunkSlab(VertexConsumer lines, MatrixStack.Entry entry, Vec3d camera,
			int chunkX, int chunkZ, int color) {
		double x = (chunkX << 4) - camera.x;
		double y = 63.0D - camera.y;
		double z = (chunkZ << 4) - camera.z;
		ShapeRenderer.drawBoxEdges(lines, entry, x, y, z, x + 16.0D, y + 0.1D, z + 16.0D, color, 1.0F);
	}

	private static void drawActivitySlab(VertexConsumer lines, VertexConsumer fills, MatrixStack.Entry entry,
			Vec3d camera, int chunkX, int chunkZ, ActivityMarker marker, int color) {
		double x = (chunkX << 4) - camera.x;
		double y = marker.getMinY() - camera.y;
		double z = (chunkZ << 4) - camera.z;
		double top = Math.max(y + 1.0D, marker.getMaxY() + 1.0D - camera.y);
		int fill = (color & 0x00FFFFFF) | 0x50000000;
		ShapeRenderer.drawBoxFill(fills, entry, x, y, z, x + 16.0D, top, z + 16.0D, fill, fill);
		ShapeRenderer.drawBoxEdges(lines, entry, x, y, z, x + 16.0D, top, z + 16.0D, color, 1.4F);
	}


	private List<ChunkPos> candidateChunks(MinecraftClient client) {
		ChunkPos centre = client.player.getChunkPos();
		int radius = Math.max(1, Math.min(32 - 2 * usage.value(),
				client.options.getViewDistance().getValue()));
		List<ChunkPos> chunks = new ArrayList<>();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				int x = centre.x + dx;
				int z = centre.z + dz;
				if (client.world.isChunkLoaded(x, z)) {
					chunks.add(new ChunkPos(x, z));
				}
			}
		}
		chunks.sort((left, right) -> Integer.compare(
				Math.max(Math.abs(left.x - centre.x), Math.abs(left.z - centre.z)),
				Math.max(Math.abs(right.x - centre.x), Math.abs(right.z - centre.z))));
		return chunks;
	}

	static ChangeSummary summarizeChanges(int[] previous, int[] current, int bottomY) {
		int count = 0;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		int sectionCount = Math.min(previous.length, current.length) / SECTION_VOLUME;
		for (int section = 0; section < sectionCount; section++) {
			int offset = section * SECTION_VOLUME;
			for (int index = 0; index < SECTION_VOLUME; index++) {
				if (previous[offset + index] == current[offset + index]) {
					continue;
				}
				count = Math.min(MAX_CHANGES_RECORDED, count + 1);
				int y = bottomY + section * 16 + (index >>> 8);
				minY = Math.min(minY, y);
				maxY = Math.max(maxY, y);
			}
		}
		return count == 0 ? ChangeSummary.NONE : new ChangeSummary(count, minY, maxY);
	}

	static ChangeSummary summarizeUndergroundChanges(int[] previous, int[] current, int bottomY,
			int[] surfaceY, ChunkPos chunkPos, Map<Long, Long> ignoredBlocks, long now) {
		int count = 0;
		int farmChanges = 0;
		int minY = Integer.MAX_VALUE;
		int maxY = Integer.MIN_VALUE;
		int sectionCount = Math.min(previous.length, current.length) / SECTION_VOLUME;
		for (int section = 0; section < sectionCount; section++) {
			int offset = section * SECTION_VOLUME;
			for (int index = 0; index < SECTION_VOLUME; index++) {
				int before = previous[offset + index];
				int after = current[offset + index];
				if (before == after) {
					continue;
				}
				int localX = index & 15;
				int localY = index >>> 8;
				int localZ = index >>> 4 & 15;
				int y = bottomY + section * 16 + localY;
				if (y > surfaceY[localX | localZ << 4] - 5) {
					continue;
				}
				long blockKey = BlockPos.asLong(chunkPos.getStartX() + localX, y,
						chunkPos.getStartZ() + localZ);
				if (isRecentSelfBreak(blockKey, ignoredBlocks, now)) {
					continue;
				}
				count = Math.min(MAX_CHANGES_RECORDED, count + 1);
				Block beforeBlock = Block.getStateFromRawId(before).getBlock();
				Block afterBlock = Block.getStateFromRawId(after).getBlock();
				if (isFarmBlock(beforeBlock) || isFarmBlock(afterBlock)) {
					farmChanges = Math.min(MAX_CHANGES_RECORDED, farmChanges + 1);
				}
				minY = Math.min(minY, y);
				maxY = Math.max(maxY, y);
			}
		}
		return count == 0 ? ChangeSummary.NONE : new ChangeSummary(count, farmChanges, minY, maxY);
	}

	private static boolean isFarmBlock(Block block) {
		return block instanceof CropBlock || block == Blocks.SUGAR_CANE || block == Blocks.BAMBOO
				|| block == Blocks.BAMBOO_SAPLING || block == Blocks.KELP
				|| block == Blocks.KELP_PLANT || block == Blocks.COCOA
				|| block == Blocks.SWEET_BERRY_BUSH || block == Blocks.CACTUS
				|| block == Blocks.MELON || block == Blocks.PUMPKIN;
	}

	private void recordItemDrops(MinecraftClient client, long now) {
		for (Entity entity : client.world.getEntities()) {
			if (!(entity instanceof ItemEntity item)) {
				continue;
			}
			UUID id = item.getUuid();
			boolean isNew = isNewDrop(id, knownDrops, now);
			if (dropBaselineReady && isNew
					&& isUnderground(client.world, item.getX(), item.getY(), item.getZ())) {
				long key = item.getChunkPos().toLong();
				int y = item.getBlockY();
				ActivityMarker marker = activity.computeIfAbsent(key, unused -> new ActivityMarker());
				marker.add(ChangeSummary.NONE, new DropSummary(1, y, y), SoundSummary.NONE, now);
				trimActivity();
				notifyActivity(key, marker, now);
			}
		}
		dropBaselineReady = true;
		knownDrops.entrySet().removeIf(entry -> now - entry.getValue() > MARK_LIFETIME_MS);
	}

	static boolean isNewDrop(UUID id, Map<UUID, Long> seen, long now) {
		return seen.put(id, now) == null;
	}

	public static void observeSound(double x, double y, double z, String soundId) {
		PlayerActivityDebugFeature feature = activeInstance;
		MinecraftClient client = MinecraftClient.getInstance();
		if (feature == null || client.world == null || client.player == null
				|| !client.world.getRegistryKey().equals(World.OVERWORLD)
				|| !isUnderground(client.world, x, y, z)) {
			return;
		}

		long now = System.currentTimeMillis();
		BlockPos pos = BlockPos.ofFloored(x, y, z);
		long key = new ChunkPos(pos).toLong();
		SoundCategory category = soundCategory(soundId);
		ActivityMarker marker = feature.activity.computeIfAbsent(key, unused -> new ActivityMarker());
		marker.add(ChangeSummary.NONE, DropSummary.NONE,
				new SoundSummary(1, pos.getY(), pos.getY(),
						category == SoundCategory.PISTON ? 1 : 0,
						category == SoundCategory.CHEST_OPEN ? 1 : 0), now);
		feature.trimActivity();
		feature.notifyActivity(key, marker, now);
	}

	public static void observeLocalBlockBreak(BlockPos pos) {
		PlayerActivityDebugFeature feature = activeInstance;
		if (feature != null && pos != null) {
			feature.selfBrokenBlocks.put(pos.asLong(), System.currentTimeMillis());
		}
	}

	static boolean isRecentSelfBreak(long blockKey, Map<Long, Long> ignoredBlocks, long now) {
		Long selfBreakAt = ignoredBlocks.get(blockKey);
		return selfBreakAt != null && now - selfBreakAt <= SELF_BREAK_IGNORE_MS;
	}

	static boolean isPistonSound(String soundId) {
		return soundId != null && soundId.toLowerCase(java.util.Locale.ROOT).contains("piston");
	}

	static boolean isChestOpenSound(String soundId) {
		return soundId != null && soundId.toLowerCase(java.util.Locale.ROOT).contains("chest")
				&& soundId.toLowerCase(java.util.Locale.ROOT).endsWith(".open");
	}

	static SoundCategory soundCategory(String soundId) {
		if (isPistonSound(soundId)) {
			return SoundCategory.PISTON;
		}
		if (isChestOpenSound(soundId)) {
			return SoundCategory.CHEST_OPEN;
		}
		return SoundCategory.OTHER;
	}

	private static boolean isUnderground(ClientWorld world, double x, double y, double z) {
		int blockX = (int) Math.floor(x);
		int blockY = (int) Math.floor(y);
		int blockZ = (int) Math.floor(z);
		return isUnderground(blockY, world.getTopY(Heightmap.Type.MOTION_BLOCKING, blockX, blockZ));
	}

	static boolean isUnderground(int y, int surfaceY) {
		return y <= surfaceY - 5;
	}

	private List<Map.Entry<Long, ActivityMarker>> visibleActivity() {
		List<Map.Entry<Long, ActivityMarker>> visible = new ArrayList<>();
		for (Map.Entry<Long, ActivityMarker> entry : activity.entrySet()) {
			if (isSignificantActivity(entry.getValue().score())) {
				visible.add(entry);
			}
		}
		visible.sort((left, right) -> {
			int score = Integer.compare(right.getValue().score(), left.getValue().score());
			return score != 0 ? score : Long.compare(right.getValue().updatedAt, left.getValue().updatedAt);
		});
		return visible.size() <= 3 ? visible : visible.subList(0, 3);
	}

	private void trimActivity() {
		while (activity.size() > SNAPSHOT_CAPACITY) {
			activity.remove(activity.keySet().iterator().next());
		}
	}

	private void trimSnapshots() {
		int capacity = Math.max(12, SNAPSHOT_CAPACITY - usage.value() * 2);
		while (snapshots.size() > capacity) {
			Long oldest = snapshots.keySet().iterator().next();
			snapshots.remove(oldest);
			activity.remove(oldest);
			knownDrops.remove(oldest);
			lastNotification.remove(oldest);
		}
	}

	private void reset() {
		snapshots.clear();
		activity.clear();
		knownDrops.clear();
		lastNotification.clear();
		selfBrokenBlocks.clear();
		candidates = List.of();
		scan = null;
		ticks = 0;
		scanSequence = 0L;
		alert = "";
		alertUntil = 0L;
		dropBaselineReady = false;
		lastGlobalNotification = 0L;
	}

	private record ChunkSnapshot(WeakReference<WorldChunk> chunk, int[] states, int[] surfaceY) {
		private ChunkSnapshot(WorldChunk chunk, int[] states, int[] surfaceY) {
			this(new WeakReference<>(chunk), states, surfaceY);
		}
	}

	static record ChangeSummary(int count, int farmChanges, int minY, int maxY) {
		static final ChangeSummary NONE = new ChangeSummary(0, 0, 0, 0);

		ChangeSummary(int count, int minY, int maxY) {
			this(count, 0, minY, maxY);
		}
	}

	static record DropSummary(int count, int minY, int maxY) {
		private static final DropSummary NONE = new DropSummary(0, 0, 0);
	}

	static record SoundSummary(int count, int minY, int maxY, int pistonCount, int chestOpenCount) {
		private static final SoundSummary NONE = new SoundSummary(0, 0, 0, 0, 0);
	}

	enum SoundCategory {
		PISTON,
		CHEST_OPEN,
		OTHER
	}

	private static final class ActivityMarker {
		private int blockChanges;
		private int farmChanges;
		private int droppedItems;
		private int soundEvents;
		private int pistonEvents;
		private int chestOpenEvents;
		private int minY = Integer.MAX_VALUE;
		private int maxY = Integer.MIN_VALUE;
		private long updatedAt;

		private void add(ChangeSummary changes, DropSummary drops, SoundSummary sounds, long now) {
			blockChanges = Math.min(MAX_CHANGES_RECORDED, blockChanges + changes.count());
			farmChanges = Math.min(MAX_CHANGES_RECORDED, farmChanges + changes.farmChanges());
			droppedItems = Math.min(MAX_CHANGES_RECORDED, droppedItems + drops.count());
			soundEvents = Math.min(MAX_CHANGES_RECORDED, soundEvents + sounds.count());
			pistonEvents = Math.min(MAX_CHANGES_RECORDED, pistonEvents + sounds.pistonCount());
			chestOpenEvents = Math.min(MAX_CHANGES_RECORDED, chestOpenEvents + sounds.chestOpenCount());
			if (changes.count() > 0) {
				minY = Math.min(minY, changes.minY());
				maxY = Math.max(maxY, changes.maxY());
			}
			if (drops.count() > 0) {
				minY = Math.min(minY, drops.minY());
				maxY = Math.max(maxY, drops.maxY());
			}
			if (sounds.count() > 0) {
				minY = Math.min(minY, sounds.minY());
				maxY = Math.max(maxY, sounds.maxY());
			}
			updatedAt = now;
		}

		private int score() {
			return activityScore(blockChanges, farmChanges, droppedItems, soundEvents);
		}

		private String summary() {
			List<String> signals = new ArrayList<>(3);
			if (farmChanges > 0) {
				signals.add("farm " + farmChanges);
			}
			if (blockChanges > 0) {
				signals.add("blocks " + blockChanges);
			}
			if (droppedItems > 0) {
				signals.add("drops " + droppedItems);
			}
			if (soundEvents > 0) {
				int otherEvents = soundEvents - pistonEvents - chestOpenEvents;
				List<String> soundTypes = new ArrayList<>(3);
				if (pistonEvents > 0) {
					soundTypes.add("piston " + pistonEvents);
				}
				if (chestOpenEvents > 0) {
					soundTypes.add("chest open " + chestOpenEvents);
				}
				if (otherEvents > 0) {
					soundTypes.add("other " + otherEvents);
				}
				signals.add("sounds " + soundEvents + " (" + String.join(", ", soundTypes) + ")");
			}
			return String.join(", ", signals) + " | score " + score();
		}

		private int getMinY() {
			return minY == Integer.MAX_VALUE ? 0 : minY;
		}

		private int getMaxY() {
			return maxY == Integer.MIN_VALUE ? getMinY() : maxY;
		}
	}

	private static final class ScanCursor {
		private final long key;
		private final WorldChunk chunk;
		private final ChunkSection[] sections;
		private final int[] states;
		private final int airId;
		private final int[] surfaceY = new int[256];
		private int sectionIndex;
		private int blockIndex;

		private ScanCursor(long key, WorldChunk chunk, ClientWorld world) {
			this.key = key;
			this.chunk = chunk;
			this.sections = chunk.getSectionArray();
			this.states = new int[sections.length * SECTION_VOLUME];
			this.airId = Block.getRawIdFromState(net.minecraft.block.Blocks.AIR.getDefaultState());
			ChunkPos pos = chunk.getPos();
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					surfaceY[x | z << 4] = world.getTopY(Heightmap.Type.MOTION_BLOCKING,
							pos.getStartX() + x, pos.getStartZ() + z);
				}
			}
		}

		private boolean advance(long deadline) {
			while (sectionIndex < sections.length) {
				ChunkSection section = sections[sectionIndex];
				if (section == null || section.isEmpty()) {
					if (System.nanoTime() >= deadline) {
						return false;
					}
					java.util.Arrays.fill(states, sectionIndex * SECTION_VOLUME,
							(sectionIndex + 1) * SECTION_VOLUME, airId);
					sectionIndex++;
					blockIndex = 0;
					continue;
				}
				int offset = sectionIndex * SECTION_VOLUME;
				while (blockIndex < SECTION_VOLUME) {
					if ((blockIndex & 255) == 0 && System.nanoTime() >= deadline) {
						return false;
					}
					int index = blockIndex++;
					states[offset + index] = Block.getRawIdFromState(section.getBlockState(
							index & 15, index >>> 8, index >>> 4 & 15));
				}
				sectionIndex++;
				blockIndex = 0;
			}
			return true;
		}

		private int[] finish() {
			return states;
		}
	}
}

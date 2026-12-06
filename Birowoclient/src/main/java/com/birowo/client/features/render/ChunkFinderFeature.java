package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.Comparator;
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
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.ScreenProjection;
import com.birowo.client.platform.render.CameraView;
import com.birowo.client.platform.render.HudRenderable;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.ViewProjection;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Marks suspicious chunk signals from world and block-light data already received by the client.
 */
public final class ChunkFinderFeature extends Feature implements WorldRenderable, HudRenderable {
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final long SCAN_REFRESH_MS = 3_000L;
	private static final int MAX_VISIBLE_FINDINGS = 32;
	private static final int MAX_VISIBLE_ZONES = 12;
	private static final int[] SCORE_COLORS = { 0xFF61D477, 0xFFFFD34D, 0xFFFF8C42, 0xFFFF4A4A };
	private static final int AMETHYST = 1;
	private static final int KELP = 1 << 1;
	private static final int BAMBOO = 1 << 2;
	private static final int BERRIES = 1 << 3;
	private static final int VINES = 1 << 4;
	private static final int DRIPSTONE = 1 << 5;

	private final ConfigValue<Boolean> tracer = setting(ConfigValues.ofBoolean("tracer", false));
	private final ConfigValue<Boolean> toast = setting(ConfigValues.ofBoolean("toast", true));
	private final ConfigValue<Boolean> amethyst = setting(ConfigValues.ofBoolean("amethyst", true));
	private final ConfigValue<Boolean> kelp = setting(ConfigValues.ofBoolean("kelp", true));
	private final ConfigValue<Boolean> bamboo = setting(ConfigValues.ofBoolean("bamboo", true));
	private final ConfigValue<Boolean> berries = setting(ConfigValues.ofBoolean("berries", true));
	private final ConfigValue<Boolean> vines = setting(ConfigValues.ofBoolean("vines", true));
	private final ConfigValue<Boolean> dripstone = setting(ConfigValues.ofBoolean("dripstone", true));
	private final ConfigValue<Boolean> smartMode = setting(ConfigValues.ofBoolean("smart_mode", true));
	private final ConfigValue<Boolean> centroidMarker = setting(ConfigValues.ofBoolean("centroid_marker", true));
	private final ConfigValue<Boolean> outline = setting(ConfigValues.ofBoolean("outline", true));
	private final ConfigValue<Integer> sensitivity = setting(ConfigValues.ofInt("sensitivity", 3, 1, 10));
	private final ConfigValue<Integer> mergeRadius = setting(ConfigValues.ofInt("merge_radius", 3, 1, 8));
	private final ConfigValue<Integer> scanSpeed = setting(ConfigValues.ofInt("scan_speed", 10, 2, 24));
	private final ConfigValue<Integer> renderY = setting(ConfigValues.ofInt("render_y", 100, -64, 320));
	private final ConfigValue<Integer> fillOpacity = setting(ConfigValues.ofInt("fill_opacity", 90, 0, 255));
	private final ConfigValue<Integer> outlineOpacity = setting(ConfigValues.ofInt("outline_opacity", 200, 0, 255));

	private final Map<Long, BaseEvidence> findings = new HashMap<>();
	private final Map<Long, Integer> effectiveScores = new HashMap<>();
	private ClientWorld world;
	private List<ChunkPos> pending = List.of();
	private ScanCursor scan;
	private int scanIndex;
	private int rebuildTick;
	private boolean findingsDirty;
	private long lastScanAt;
	private long alertUntil;
	private String alertText = "";

	public ChunkFinderFeature() {
		super("larp-chunkfinder-v2", "Chunkfinder",
				"Finds suspicious chunk signals from amethyst light and unusual plant growth in loaded chunks.",
				FeatureCategory.RENDER);
	}

	@Override
	protected void onEnable() {
		reset();
		world = null;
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
			reset();
			world = null;
			return;
		}
		if (client.world != world) {
			reset();
			world = client.world;
		}

		rebuildTick++;
		Set<Long> loaded = collectLoadedChunkKeys(client);
		findingsDirty |= findings.keySet().removeIf(key -> !loaded.contains(key));

		if (pending.isEmpty() && scan == null && System.currentTimeMillis() - lastScanAt >= SCAN_REFRESH_MS) {
			pending = collectLoadedChunks(client, loaded);
			scanIndex = 0;
			lastScanAt = System.currentTimeMillis();
		}

		long now = System.currentTimeMillis();
		long deadline = System.nanoTime() + SCAN_BUDGET_NANOS;
		int started = 0;
		int completed = 0;
		while (System.nanoTime() < deadline && started < scanSpeed.value() && completed < scanSpeed.value()) {
			if (scan == null) {
				if (scanIndex >= pending.size()) {
					break;
				}
				ChunkPos pos = pending.get(scanIndex++);
				WorldChunk chunk = client.world.getChunkManager()
						.getChunk(pos.x, pos.z, ChunkStatus.FULL, false) instanceof WorldChunk loadedChunk
								? loadedChunk
								: null;
				if (chunk == null) {
					continue;
				}
				scan = new ScanCursor(chunk, client.world, ServerLightCache.get().lightFivePositions(pos.x, pos.z),
						amethyst.value(), kelp.value(), bamboo.value(), berries.value(), vines.value(),
						dripstone.value());
				started++;
			}

			WorldChunk loadedChunk = client.world.getChunkManager().getChunk(scan.chunk.getPos().x,
					scan.chunk.getPos().z, ChunkStatus.FULL, false) instanceof WorldChunk current ? current : null;
			if (loadedChunk != scan.chunk) {
				scan = null;
				continue;
			}

			if (scan.advance(deadline) == ScanResult.IN_PROGRESS) {
				break;
			}

			long key = scan.chunk.getPos().toLong();
			BaseEvidence evidence = scan.finish();
			scan = null;
			completed++;
			BaseEvidence previous = findings.get(key);
			if (evidence.score() > 0) {
				if (!evidence.equals(previous)) {
					findings.put(key, evidence);
					findingsDirty = true;
				}
			} else {
				findingsDirty |= findings.remove(key) != null;
			}
		}

		if (findingsDirty && rebuildTick % 10 == 0) {
			rebuildEffectiveScores(now);
			findingsDirty = false;
		}

		if (scan == null && scanIndex >= pending.size()) {
			pending = List.of();
			scanIndex = 0;
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || findings.isEmpty()) {
			return;
		}
		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		VertexConsumer fills = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());
		List<Map.Entry<Long, BaseEvidence>> chunkFlags = visibleFindings(client);
		double y = renderY.value();

		for (Map.Entry<Long, BaseEvidence> flag : chunkFlags) {
			int chunkX = ChunkPos.getPackedX(flag.getKey());
			int chunkZ = ChunkPos.getPackedZ(flag.getKey());
			double minX = (chunkX << 4) - eye.x;
			double minZ = (chunkZ << 4) - eye.z;
			double maxX = minX + 16.0D;
			double maxZ = minZ + 16.0D;
			double minY = y - eye.y;
			double maxY = minY + 0.18D;
			int color = colorForScore(flag.getValue().score());
			int fill = (color & 0x00FFFFFF) | (fillOpacity.value() << 24);
			ShapeRenderer.drawBoxFill(fills, entry, minX, minY, minZ, maxX, maxY, maxZ, fill, fill);
			if (outline.value()) {
				int outlineColor = (color & 0x00FFFFFF) | (outlineOpacity.value() << 24);
				ShapeRenderer.drawBoxEdges(lines, entry, minX, minY, minZ, maxX, maxY, maxZ,
						outlineColor, 1.4F);
			}
		}

		for (DisplayZone zone : visibleZones(client)) {
			if (centroidMarker.value() && zone.members() > 1) {
				double markerY = y + 0.2D;
				int color = colorForScore(zone.score());
				ShapeRenderer.drawSegment(lines, entry, zone.centerX() - 0.5D - eye.x, markerY - eye.y,
						zone.centerZ() - eye.z, zone.centerX() + 0.5D - eye.x, markerY - eye.y,
						zone.centerZ() - eye.z, color, 2.0F);
				ShapeRenderer.drawSegment(lines, entry, zone.centerX() - eye.x, markerY - eye.y,
						zone.centerZ() - 0.5D - eye.z, zone.centerX() - eye.x, markerY - eye.y,
						zone.centerZ() + 0.5D - eye.z, color, 2.0F);
			}

			if (tracer.value()) {
				int color = colorForScore(zone.score());
				Vec3d target = new Vec3d(zone.centerX(), y, zone.centerZ());
				Vec3d start = CameraView.start(camera, target);
				if (start != null) {
					ShapeRenderer.drawSegment(lines, entry, start.x - eye.x, start.y - eye.y, start.z - eye.z,
							target.x - eye.x, target.y - eye.y, target.z - eye.z, color, 1.5F);
				}
			}
		}
	}

	@Override
	public void onHudRender(DrawContext context, RenderTickCounter tickCounter) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			return;
		}
		int width = context.getScaledWindowWidth();
		int height = context.getScaledWindowHeight();
		for (DisplayZone zone : visibleZones(client)) {
			int chunkX = (int) Math.floor(zone.centerX() / 16.0D);
			int chunkZ = (int) Math.floor(zone.centerZ() / 16.0D);
			String label = "SUS CHUNK " + chunkX + "," + chunkZ
					+ " | " + zone.members() + " signal" + (zone.members() == 1 ? "" : "s")
					+ " | score " + zone.score();
			Vec3d point = new Vec3d(zone.centerX(), renderY.value(), zone.centerZ());
			ScreenProjection.ScreenPoint projected = ViewProjection.project(client, point, width, height);
			if (projected != null) {
				context.drawText(client.textRenderer, label,
						(int) projected.x() - client.textRenderer.getWidth(label) / 2,
						(int) projected.y() - client.textRenderer.fontHeight / 2,
						colorForScore(zone.score()), true);
			}
		}

		if (toast.value() && System.currentTimeMillis() <= alertUntil) {
			Text message = Text.literal(alertText);
			int textWidth = client.textRenderer.getWidth(message);
			int x = (width - textWidth) / 2;
			context.fill(x - 8, 24, x + textWidth + 8, 44, 0xD0000000);
			context.drawText(client.textRenderer, message, x, 30, 0xFFFFFFFF, true);
		}
	}

	private List<DisplayZone> visibleZones(MinecraftClient client) {
		List<Map.Entry<Long, BaseEvidence>> candidates = visibleFindings(client);
		if (!smartMode.value()) {
			return candidates.stream()
					.map(entry -> {
						int x = ChunkPos.getPackedX(entry.getKey());
						int z = ChunkPos.getPackedZ(entry.getKey());
						return new DisplayZone((x << 4) + 8.0D, (z << 4) + 8.0D,
								entry.getValue().score(), 1);
					})
					.toList();
		}

		List<DisplayZone> zones = new ArrayList<>();
		Set<Long> visited = new HashSet<>();
		for (Map.Entry<Long, BaseEvidence> candidate : candidates) {
			long key = candidate.getKey();
			if (!visited.add(key)) {
				continue;
			}
			List<Map.Entry<Long, BaseEvidence>> members = new ArrayList<>();
			members.add(candidate);
			int seedX = ChunkPos.getPackedX(key);
			int seedZ = ChunkPos.getPackedZ(key);
			int score = candidate.getValue().score();
			double weightedX = ((seedX << 4) + 8.0D) * score;
			double weightedZ = ((seedZ << 4) + 8.0D) * score;
			int totalScore = score;
			for (int index = 0; index < members.size(); index++) {
				Map.Entry<Long, BaseEvidence> member = members.get(index);
				int memberX = ChunkPos.getPackedX(member.getKey());
				int memberZ = ChunkPos.getPackedZ(member.getKey());
				for (Map.Entry<Long, BaseEvidence> other : candidates) {
					long otherKey = other.getKey();
					if (visited.contains(otherKey)) {
						continue;
					}
					int x = ChunkPos.getPackedX(otherKey);
					int z = ChunkPos.getPackedZ(otherKey);
					if (Math.max(Math.abs(x - memberX), Math.abs(z - memberZ)) > mergeRadius.value()) {
						continue;
					}
					visited.add(otherKey);
					members.add(other);
					int otherScore = other.getValue().score();
					weightedX += ((x << 4) + 8.0D) * otherScore;
					weightedZ += ((z << 4) + 8.0D) * otherScore;
					totalScore += otherScore;
					score = Math.max(score, otherScore);
				}
			}

			double centerX = weightedX / Math.max(1, totalScore);
			double centerZ = weightedZ / Math.max(1, totalScore);
			zones.add(new DisplayZone(centerX, centerZ, score, members.size()));
		}
		zones.sort(Comparator.comparingInt(DisplayZone::score).reversed());
		return zones.size() <= MAX_VISIBLE_ZONES ? zones : zones.subList(0, MAX_VISIBLE_ZONES);
	}

	private List<Map.Entry<Long, BaseEvidence>> visibleFindings(MinecraftClient client) {
		ChunkPos centre = client.player.getChunkPos();
		List<Map.Entry<Long, BaseEvidence>> visible = new ArrayList<>();
		for (Map.Entry<Long, BaseEvidence> candidate : findings.entrySet()) {
			int x = ChunkPos.getPackedX(candidate.getKey());
			int z = ChunkPos.getPackedZ(candidate.getKey());
			int score = effectiveScores.getOrDefault(candidate.getKey(), candidate.getValue().score());
			if (!client.world.isChunkLoaded(x, z) || !withinView(client, x, z)
					|| !isCandidate(score, candidate.getValue().signalTypes(), sensitivity.value())) {
				continue;
			}
			visible.add(Map.entry(candidate.getKey(), candidate.getValue().withScore(score)));
		}
		visible.sort(Comparator.<Map.Entry<Long, BaseEvidence>>comparingInt(entry -> entry.getValue().score())
				.reversed().thenComparingLong(entry -> distanceSquared(entry.getKey(), centre)));
		return visible.size() <= MAX_VISIBLE_FINDINGS ? visible : visible.subList(0, MAX_VISIBLE_FINDINGS);
	}

	private static boolean withinView(MinecraftClient client, int chunkX, int chunkZ) {
		ChunkPos centre = client.player.getChunkPos();
		return Math.max(Math.abs(chunkX - centre.x), Math.abs(chunkZ - centre.z))
				<= Math.min(client.options.getViewDistance().getValue() + 1, 16);
	}

	private static long distanceSquared(long key, ChunkPos centre) {
		long dx = (long) ChunkPos.getPackedX(key) - centre.x;
		long dz = (long) ChunkPos.getPackedZ(key) - centre.z;
		return dx * dx + dz * dz;
	}

	static int threshold(int sensitivity) {
		return Math.max(1, Math.min(10, sensitivity)) * 5;
	}

	static boolean reachesThreshold(int score, int sensitivity) {
		return score >= threshold(sensitivity);
	}

	static boolean isCandidate(int score, int evidenceTypes, int sensitivity) {
		return evidenceTypes != 0 && reachesThreshold(score, sensitivity);
	}

	static int colorForScore(int score) {
		int band = score >= 18 ? 3 : score >= 12 ? 2 : score >= 7 ? 1 : 0;
		return SCORE_COLORS[band];
	}

	private static Set<Long> collectLoadedChunkKeys(MinecraftClient client) {
		ChunkPos centre = client.player.getChunkPos();
		int radius = Math.min(client.options.getViewDistance().getValue() + 1, 16);
		Set<Long> chunks = new HashSet<>();
		for (int x = centre.x - radius; x <= centre.x + radius; x++) {
			for (int z = centre.z - radius; z <= centre.z + radius; z++) {
				if (client.world.isChunkLoaded(x, z)) {
					chunks.add(ChunkPos.toLong(x, z));
				}
			}
		}
		return chunks;
	}

	private static List<ChunkPos> collectLoadedChunks(MinecraftClient client, Set<Long> loaded) {
		ChunkPos centre = client.player.getChunkPos();
		List<ChunkPos> chunks = loaded.stream()
				.map(key -> new ChunkPos(ChunkPos.getPackedX(key), ChunkPos.getPackedZ(key)))
				.sorted(Comparator.comparingLong(pos -> {
					long dx = (long) pos.x - centre.x;
					long dz = (long) pos.z - centre.z;
					return dx * dx + dz * dz;
				}))
				.toList();
		return chunks;
	}

	private void reset() {
		findings.clear();
		effectiveScores.clear();
		pending = List.of();
		scan = null;
		scanIndex = 0;
		rebuildTick = 0;
		findingsDirty = false;
		lastScanAt = 0L;
		alertUntil = 0L;
		alertText = "";
	}

	private void rebuildEffectiveScores(long now) {
		Map<Long, Integer> previousScores = new HashMap<>(effectiveScores);
		effectiveScores.clear();
		List<LightCell> cells = new ArrayList<>();
		for (Map.Entry<Long, BaseEvidence> entry : findings.entrySet()) {
			effectiveScores.put(entry.getKey(), entry.getValue().score());
			for (BlockPos pos : entry.getValue().amethystCells()) {
				cells.add(new LightCell(entry.getKey(), pos));
			}
		}

		int[] parents = new int[cells.size()];
		Map<CellBucket, List<Integer>> buckets = new HashMap<>();
		for (int i = 0; i < cells.size(); i++) {
			parents[i] = i;
			BlockPos pos = cells.get(i).pos();
			CellBucket bucket = CellBucket.at(pos);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						List<Integer> nearby = buckets.get(new CellBucket(bucket.x() + dx,
								bucket.y() + dy, bucket.z() + dz));
						if (nearby == null) {
							continue;
						}
						for (int otherIndex : nearby) {
							if (withinAmethystCluster(pos, cells.get(otherIndex).pos())) {
								union(parents, i, otherIndex);
							}
						}
					}
				}
			}
			buckets.computeIfAbsent(bucket, ignored -> new ArrayList<>()).add(i);
		}

		Map<Integer, GeodeAggregate> geodes = new HashMap<>();
		for (int i = 0; i < cells.size(); i++) {
			LightCell cell = cells.get(i);
			GeodeAggregate geode = geodes.computeIfAbsent(find(parents, i), ignored -> new GeodeAggregate());
			geode.count++;
			geode.chunks.add(cell.chunkKey());
		}
		for (GeodeAggregate geode : geodes.values()) {
			int score = Math.min(geode.count, 16) * 6;
			for (long key : geode.chunks) {
				effectiveScores.merge(key, score, Math::max);
			}
		}

		if (toast.value()) {
			for (Map.Entry<Long, Integer> entry : effectiveScores.entrySet()) {
				BaseEvidence evidence = findings.get(entry.getKey());
				if (evidence != null
						&& !isCandidate(previousScores.getOrDefault(entry.getKey(), 0),
								evidence.signalTypes(), sensitivity.value())
						&& isCandidate(entry.getValue(), evidence.signalTypes(), sensitivity.value())) {
					alertText = "Suspicious chunk signal: " + ChunkPos.getPackedX(entry.getKey()) + ", "
							+ ChunkPos.getPackedZ(entry.getKey()) + " (score " + entry.getValue() + ")";
					alertUntil = now + 3_000L;
					break;
				}
			}
		}
	}

	static boolean withinAmethystCluster(BlockPos first, BlockPos second) {
		return Math.max(Math.abs(first.getX() - second.getX()),
				Math.max(Math.abs(first.getY() - second.getY()), Math.abs(first.getZ() - second.getZ()))) <= 5;
	}

	private static int find(int[] parents, int index) {
		if (parents[index] != index) {
			parents[index] = find(parents, parents[index]);
		}
		return parents[index];
	}

	private static void union(int[] parents, int first, int second) {
		parents[find(parents, first)] = find(parents, second);
	}

	private record BaseEvidence(int score, int signalTypes, List<BlockPos> amethystCells) {
		private BaseEvidence withScore(int newScore) {
			return new BaseEvidence(newScore, signalTypes, amethystCells);
		}
	}

	private record DisplayZone(double centerX, double centerZ, int score, int members) {
	}

	private record LightCell(long chunkKey, BlockPos pos) {
	}

	private record CellBucket(int x, int y, int z) {
		private static CellBucket at(BlockPos pos) {
			return new CellBucket(Math.floorDiv(pos.getX(), 6), Math.floorDiv(pos.getY(), 6),
					Math.floorDiv(pos.getZ(), 6));
		}
	}

	private static final class GeodeAggregate {
		private final Set<Long> chunks = new HashSet<>();
		private int count;
	}

	private enum ScanResult {
		IN_PROGRESS,
		COMPLETE
	}

	private static final class ScanCursor {
		private final WorldChunk chunk;
		private final ClientWorld world;
		private final ChunkSection[] sections;
		private final int bottomY;
		private final List<BlockPos> lightFiveCells;
		private final boolean checkAmethyst;
		private final boolean checkKelp;
		private final boolean checkBamboo;
		private final boolean checkBerries;
		private final boolean checkVines;
		private final boolean checkDripstone;
		private final ChunkPos chunkPos;
		private int lightIndex;
		private int sectionIndex;
		private int blockIndex;
		private int amethystCount;
		private int kelpCount;
		private int bambooCount;
		private int berryCount;
		private int vineCount;
		private int dripstoneCount;
		private final List<BlockPos> amethystCells = new ArrayList<>();

		private ScanCursor(WorldChunk chunk, ClientWorld world, List<BlockPos> lightFiveCells,
				boolean checkAmethyst, boolean checkKelp, boolean checkBamboo, boolean checkBerries,
				boolean checkVines, boolean checkDripstone) {
			this.chunk = chunk;
			this.world = world;
			this.sections = chunk.getSectionArray();
			this.bottomY = chunk.getBottomY();
			this.lightFiveCells = lightFiveCells;
			this.checkAmethyst = checkAmethyst;
			this.checkKelp = checkKelp;
			this.checkBamboo = checkBamboo;
			this.checkBerries = checkBerries;
			this.checkVines = checkVines;
			this.checkDripstone = checkDripstone;
			this.chunkPos = chunk.getPos();
		}

		private ScanResult advance(long deadline) {
			while (checkAmethyst && lightIndex < lightFiveCells.size()) {
				if ((lightIndex & 31) == 0 && System.nanoTime() >= deadline) {
					return ScanResult.IN_PROGRESS;
				}
				if (isAmethystLightSignal(lightFiveCells.get(lightIndex))) {
					amethystCount++;
					amethystCells.add(lightFiveCells.get(lightIndex).toImmutable());
				}
				lightIndex++;
			}

			while (sectionIndex < sections.length) {
				ChunkSection section = sections[sectionIndex];
				if (section == null || section.isEmpty()) {
					sectionIndex++;
					blockIndex = 0;
					continue;
				}
				int baseY = bottomY + (sectionIndex << 4);
				while (blockIndex < 4096) {
					if ((blockIndex & 255) == 0 && System.nanoTime() >= deadline) {
						return ScanResult.IN_PROGRESS;
					}
					int index = blockIndex++;
					int localY = index >>> 8;
					int y = baseY + localY;
					if (y < -12 || y > 80) {
						continue;
					}
					int localX = index & 15;
					int localZ = index >>> 4 & 15;
					BlockState state = section.getBlockState(localX, localY, localZ);
					if (checkBerries && state.isOf(Blocks.SWEET_BERRY_BUSH)
							&& state.get(Properties.AGE_3) >= Properties.AGE_3_MAX) {
						berryCount++;
					}
					if ((checkKelp && isKelp(state)) || (checkBamboo && state.isOf(Blocks.BAMBOO))
							|| (checkVines && state.isOf(Blocks.VINE))
							|| (checkDripstone && state.isOf(Blocks.POINTED_DRIPSTONE))) {
						BlockPos pos = new BlockPos(chunkPos.getStartX() + localX, y,
								chunkPos.getStartZ() + localZ);
						if (checkKelp && isTallKelp(state, pos)) {
							kelpCount++;
						}
						if (checkBamboo && isTallBamboo(state, pos)) {
							bambooCount++;
						}
						if (checkVines && isLongVine(state, pos)) {
							vineCount++;
						}
						if (checkDripstone && isLongDripstone(state, pos)) {
							dripstoneCount++;
						}
					}
				}
				sectionIndex++;
				blockIndex = 0;
			}
			return ScanResult.COMPLETE;
		}

		private boolean isAmethystLightSignal(BlockPos pos) {
			BlockState state = world.getBlockState(pos);
			if (!state.isAir() && !state.isOf(Blocks.CALCITE)) {
				return false;
			}
			BlockPos.Mutable neighbor = new BlockPos.Mutable();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dy == 0 && dz == 0) {
							continue;
						}
						neighbor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
						if (!world.isChunkLoaded(neighbor.getX() >> 4, neighbor.getZ() >> 4)) {
							continue;
						}
						BlockState adjacent = world.getBlockState(neighbor);
						if (adjacent.isOf(Blocks.AMETHYST_BLOCK) || adjacent.isOf(Blocks.BUDDING_AMETHYST)) {
							return true;
						}
					}
				}
			}
			return false;
		}

		private boolean isTallKelp(BlockState state, BlockPos pos) {
			if ((!state.isOf(Blocks.KELP) && !state.isOf(Blocks.KELP_PLANT))
					|| isKelp(world.getBlockState(pos.up()))) {
				return false;
			}
			int height = verticalLength(pos, Blocks.KELP, Blocks.KELP_PLANT, Direction.DOWN, 40);
			boolean maxAge = state.isOf(Blocks.KELP) && state.contains(Properties.AGE_25)
					&& state.get(Properties.AGE_25) == Properties.AGE_25_MAX;
			return maxAge && height >= 8 || height >= 14;
		}

		private boolean isTallBamboo(BlockState state, BlockPos pos) {
			if (!state.isOf(Blocks.BAMBOO) || world.getBlockState(pos.down()).isOf(Blocks.BAMBOO)) {
				return false;
			}
			return verticalLength(pos, Blocks.BAMBOO, null, Direction.UP, 40) >= 12;
		}

		private boolean isLongVine(BlockState state, BlockPos pos) {
			if (!state.isOf(Blocks.VINE) || world.getBlockState(pos.up()).isOf(Blocks.VINE)) {
				return false;
			}
			return verticalLength(pos, Blocks.VINE, null, Direction.DOWN, 40) >= 7;
		}

		private boolean isLongDripstone(BlockState state, BlockPos pos) {
			if (!state.isOf(Blocks.POINTED_DRIPSTONE)
					|| world.getBlockState(pos.up()).isOf(Blocks.POINTED_DRIPSTONE)
					|| !world.getBlockState(pos.down()).isOf(Blocks.POINTED_DRIPSTONE)) {
				return false;
			}
			return verticalLength(pos, Blocks.POINTED_DRIPSTONE, null, Direction.DOWN, 40) >= 5;
		}

		private int verticalLength(BlockPos start, net.minecraft.block.Block first,
				net.minecraft.block.Block second, Direction direction, int limit) {
			int count = 0;
			BlockPos.Mutable cursor = start.mutableCopy();
			for (int i = 0; i < limit; i++) {
				BlockState state = world.getBlockState(cursor);
				if (!state.isOf(first) && (second == null || !state.isOf(second))) {
					break;
				}
				count++;
				cursor.move(direction);
			}
			return count;
		}

		private static boolean isKelp(BlockState state) {
			return state.isOf(Blocks.KELP) || state.isOf(Blocks.KELP_PLANT);
		}

		private BaseEvidence finish() {
			int score = scoreForSignals(amethystCount, kelpCount, bambooCount, berryCount, vineCount,
					dripstoneCount);
			int types = (amethystCount > 0 ? AMETHYST : 0)
					| (kelpCount > 0 ? KELP : 0)
					| (bambooCount > 0 ? BAMBOO : 0)
					| (berryCount > 0 ? BERRIES : 0)
					| (vineCount > 0 ? VINES : 0)
					| (dripstoneCount > 0 ? DRIPSTONE : 0);
			return new BaseEvidence(score, types, List.copyOf(amethystCells));
		}
	}

	static int scoreForSignals(int amethystCount, int kelpCount, int bambooCount,
			int berryCount, int vineCount, int dripstoneCount) {
		return Math.min(amethystCount, 16) * 6
				+ Math.min(kelpCount, 6) * 2
				+ Math.min(bambooCount, 6) * 2
				+ Math.min(berryCount, 5) * 2
				+ Math.min(vineCount, 6) * 2
				+ Math.min(dripstoneCount, 5) * 2;
	}
}

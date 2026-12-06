package com.birowo.client.features.render;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.CameraView;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;

/**
 * Marks amethyst-geode evidence in loaded chunks.
 */
public final class AmethystBypassFeature extends Feature implements WorldRenderable {
	private static final int RESCAN_TICKS = 20;
	private static final int MAX_MARKS = 4096;
	private static final long SCAN_BUDGET_NANOS = 2_000_000L;
	private static final int MARK_COLOR = 0xFFC882FF;
	private static final Direction[] DIRECTIONS = Direction.values();

	private final ConfigValue<Method> method = setting(ConfigValues.ofEnum("method", Method.BYPASS));
	private final ConfigValue<Boolean> tracer = setting(ConfigValues.ofBoolean("tracer", false));

	private ClientWorld world;
	private Scan scan;
	private List<BlockPos> marks = List.of();
	private Method scanningMethod = method.value();
	private int ticks;

	public AmethystBypassFeature() {
		super("amethyst-bypass", "AmethystBypass",
				"Marks amethyst-geode evidence in loaded chunks.", FeatureCategory.RENDER);
		method.format(value -> value.displayName);
	}

	@Override
	protected void onEnable() {
		clear();
		world = null;
		ticks = 0;
		scanningMethod = method.value();
	}

	@Override
	protected void onDisable() {
		clear();
		world = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			clear();
			world = null;
			return;
		}

		if (client.world != world) {
			clear();
			world = client.world;
		}

		if (method.value() != scanningMethod) {
			clear();
			scanningMethod = method.value();
			ticks = RESCAN_TICKS;
		}

		if (scan == null) {
			if (++ticks < RESCAN_TICKS) {
				return;
			}
			ticks = 0;
			scan = createScan(client, method.value());
		}

		if (scan.advance(client, System.nanoTime() + SCAN_BUDGET_NANOS)) {
			marks = List.copyOf(scan.found);
			scan = null;
		}
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null || marks.isEmpty()) {
			return;
		}

		Camera camera = client.gameRenderer.getCamera();
		Vec3d eye = camera.getCameraPos();
		MatrixStack.Entry entry = context.matrices().peek();
		VertexConsumer lines = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		VertexConsumer fills = context.consumers().getBuffer(WorldLayers.filledBoxNoDepth());

		for (BlockPos mark : marks) {
			if (!client.world.isChunkLoaded(mark.getX() >> 4, mark.getZ() >> 4)) {
				continue;
			}

			double x = mark.getX() - eye.x;
			double y = mark.getY() - eye.y;
			double z = mark.getZ() - eye.z;
			ShapeRenderer.drawBoxFill(fills, entry, x, y, z, x + 1.0D, y + 1.0D, z + 1.0D,
					MARK_COLOR, MARK_COLOR);
			ShapeRenderer.drawBoxEdges(lines, entry, x, y, z, x + 1.0D, y + 1.0D, z + 1.0D,
					MARK_COLOR, 1.0F);

			if (tracer.value()) {
				Vec3d target = Vec3d.ofCenter(mark);
				Vec3d start = CameraView.start(camera, target);
				if (start != null) {
					ShapeRenderer.drawSegment(lines, entry, start.x - eye.x, start.y - eye.y, start.z - eye.z,
							target.x - eye.x, target.y - eye.y, target.z - eye.z, MARK_COLOR, 1.25F);
				}
			}
		}
	}

	private static Scan createScan(MinecraftClient client, Method method) {
		ChunkPos centre = client.player.getChunkPos();
		int radius = Math.min(client.options.getViewDistance().getValue(), 32);
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = centre.x - radius; x <= centre.x + radius; x++) {
			for (int z = centre.z - radius; z <= centre.z + radius; z++) {
				if (client.world.isChunkLoaded(x, z)) {
					chunks.add(new ChunkPos(x, z));
				}
			}
		}

		chunks.sort(Comparator.comparingLong(pos -> distanceSquared(pos, centre)));
		return new Scan(method, chunks);
	}

	private static long distanceSquared(ChunkPos left, ChunkPos right) {
		long dx = (long) left.x - right.x;
		long dz = (long) left.z - right.z;
		return dx * dx + dz * dz;
	}

	private void clear() {
		scan = null;
		marks = List.of();
	}

	private enum Method {
		BYPASS("Bypass"),
		LIGHT("Light");

		private final String displayName;

		Method(String displayName) {
			this.displayName = displayName;
		}
	}

	private static final class Scan {
		private final Method method;
		private final List<ChunkPos> chunks;
		private final List<BlockPos> found = new ArrayList<>();
		private int chunkIndex;
		private ChunkScan current;

		private Scan(Method method, List<ChunkPos> chunks) {
			this.method = method;
			this.chunks = chunks;
		}

		private boolean advance(MinecraftClient client, long deadline) {
			while (System.nanoTime() < deadline) {
				if (found.size() >= MAX_MARKS) {
					return true;
				}

				if (current == null) {
					if (chunkIndex >= chunks.size()) {
						return true;
					}

					ChunkPos pos = chunks.get(chunkIndex++);
					if (!client.world.isChunkLoaded(pos.x, pos.z)) {
						continue;
					}

					WorldChunk chunk = client.world.getChunkManager().getChunk(
							pos.x, pos.z, ChunkStatus.FULL, false) instanceof WorldChunk loaded ? loaded : null;
					if (chunk == null) {
						continue;
					}
					current = new ChunkScan(chunk, method);
				}

				if (current.advance(client.world, found, deadline)) {
					current = null;
				} else {
					return false;
				}
			}

			return chunkIndex >= chunks.size() && current == null;
		}
	}

	private static final class ChunkScan {
		private final WorldChunk chunk;
		private final ChunkSection[] sections;
		private final ChunkPos chunkPos;
		private final Method method;
		private final BlockPos.Mutable position = new BlockPos.Mutable();
		private final BlockPos.Mutable neighbour = new BlockPos.Mutable();
		private int sectionIndex;
		private int blockIndex;
		private int bestHash = Integer.MAX_VALUE;
		private BlockPos bestPosition;

		private ChunkScan(WorldChunk chunk, Method method) {
			this.chunk = chunk;
			this.sections = chunk.getSectionArray();
			this.chunkPos = chunk.getPos();
			this.method = method;
		}

		private boolean advance(ClientWorld world, List<BlockPos> found, long deadline) {
			while (sectionIndex < sections.length) {
				if (System.nanoTime() >= deadline && (blockIndex & 255) == 0) {
					return false;
				}

				if (blockIndex == 4096) {
					finishSection(found);
					sectionIndex++;
					blockIndex = 0;
					continue;
				}

				ChunkSection section = sections[sectionIndex];
				if (blockIndex == 0 && (section == null || section.isEmpty()
						|| !section.hasAny(method == Method.BYPASS
								? AmethystBypassFeature::isBud : AmethystBypassFeature::isGeode))) {
					sectionIndex++;
					continue;
				}

				int index = blockIndex++;

				int localX = index & 15;
				int localZ = index >>> 4 & 15;
				int localY = index >>> 8;
				int x = chunkPos.getStartX() + localX;
				int y = chunk.getBottomY() + (sectionIndex << 4) + localY;
				int z = chunkPos.getStartZ() + localZ;
				BlockState state = section.getBlockState(localX, localY, localZ);
				position.set(x, y, z);

				if (method == Method.BYPASS) {
					scanBypass(world, state, x, y, z);
				} else {
					scanLight(world, state, x, y, z, found);
				}
			}

			finishSection(found);
			return true;
		}

		private void scanBypass(ClientWorld world, BlockState state, int x, int y, int z) {
			if (!state.isAir() || !hasGeodeNeighbour(world, true, x, y, z)) {
				return;
			}

			int hash = scatter(x, y, z);
			if (hash < bestHash) {
				bestHash = hash;
				bestPosition = position.toImmutable();
			}
		}

		private void scanLight(ClientWorld world, BlockState state, int x, int y, int z, List<BlockPos> found) {
			if (state.getLuminance() > 0) {
				return;
			}

			int light = world.getLightLevel(LightType.BLOCK, position);
			if (!isStageLight(light) || !hasGeodeNeighbour(world, false, x, y, z)
					|| !isSource(world, x, y, z, light)) {
				return;
			}

			if (found.size() < MAX_MARKS) {
				found.add(position.toImmutable());
			}
		}

		private boolean hasGeodeNeighbour(ClientWorld world, boolean sameChunkOnly, int x, int y, int z) {
			for (Direction direction : DIRECTIONS) {
				int neighbourX = x + direction.getOffsetX();
				int neighbourY = y + direction.getOffsetY();
				int neighbourZ = z + direction.getOffsetZ();
				boolean inChunk = (neighbourX >> 4) == chunkPos.x && (neighbourZ >> 4) == chunkPos.z;
				if (!inChunk && (sameChunkOnly || !world.isChunkLoaded(neighbourX >> 4, neighbourZ >> 4))) {
					continue;
				}

				neighbour.set(neighbourX, neighbourY, neighbourZ);
				BlockState state = inChunk ? chunk.getBlockState(neighbour) : world.getBlockState(neighbour);
				if (isGeode(state)) {
					return true;
				}
			}
			return false;
		}

		private boolean isSource(ClientWorld world, int x, int y, int z, int light) {
			for (Direction direction : DIRECTIONS) {
				int neighbourX = x + direction.getOffsetX();
				int neighbourY = y + direction.getOffsetY();
				int neighbourZ = z + direction.getOffsetZ();
				boolean inChunk = (neighbourX >> 4) == chunkPos.x && (neighbourZ >> 4) == chunkPos.z;
				if (!inChunk && !world.isChunkLoaded(neighbourX >> 4, neighbourZ >> 4)) {
					continue;
				}

				neighbour.set(neighbourX, neighbourY, neighbourZ);
				if (world.getLightLevel(LightType.BLOCK, neighbour) >= light) {
					return false;
				}
			}
			return true;
		}

		private void finishSection(List<BlockPos> found) {
			if (method == Method.BYPASS && bestPosition != null && found.size() < MAX_MARKS) {
				found.add(bestPosition);
			}
			bestHash = Integer.MAX_VALUE;
			bestPosition = null;
		}
	}

	private static boolean isBud(BlockState state) {
		return state.isOf(Blocks.SMALL_AMETHYST_BUD) || state.isOf(Blocks.MEDIUM_AMETHYST_BUD)
				|| state.isOf(Blocks.LARGE_AMETHYST_BUD);
	}

	private static boolean isGeode(BlockState state) {
		return state.isOf(Blocks.AMETHYST_BLOCK) || state.isOf(Blocks.BUDDING_AMETHYST);
	}

	private static boolean isStageLight(int light) {
		return light == 1 || light == 2 || light == 4 || light == 5;
	}

	private static int scatter(int x, int y, int z) {
		long hash = (long) x * -7046029254386353131L ^ (long) y * -4417276706812531889L
				^ (long) z * 1609587929392839161L;
		hash ^= hash >>> 29;
		hash *= -4658895280553007687L;
		hash ^= hash >>> 32;
		return (int) Math.floorMod(hash, 100L);
	}
}

package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.DeathLootDetector;
import com.birowo.client.platform.combat.ExplosionDamageCalculator;
import com.birowo.client.platform.render.ShapeRenderer;
import com.birowo.client.platform.render.WorldLayers;
import com.birowo.client.platform.render.WorldRenderable;
import com.birowo.client.platform.rotation.ServerRotation;

public final class AutoCrystalFeature extends Feature implements WorldRenderable {
	private enum Stage {
		NONE,
		SWITCH_OBSIDIAN,
		PLACE_OBSIDIAN,
		WAIT_OBSIDIAN,
		SWITCH_CRYSTAL,
		PLACE_CRYSTAL
	}

	private static volatile boolean active;

	private final ConfigValue<Boolean> inAir = setting(ConfigValues.ofBoolean("in_air", false));
	private final ConfigValue<Boolean> damageTick = setting(ConfigValues.ofBoolean("damage_tick", false));
	private final ConfigValue<Boolean> pauseOnKill = setting(ConfigValues.ofBoolean("pause_on_kill", false));
	private final ConfigValue<Boolean> autoSwitch = setting(ConfigValues.ofBoolean("switch", false));
	private final ConfigValue<Boolean> headBob = setting(ConfigValues.ofBoolean("head_bob", false));
	private final ConfigValue<Integer> placeDelay = setting(ConfigValues.ofInt("place_delay", 1, 0, 20));
	private final ConfigValue<Integer> breakDelay = setting(ConfigValues.ofInt("break_delay", 1, 0, 20));
	private final ConfigValue<Integer> delayMin = setting(ConfigValues.ofInt("delay_min", 0, 0, 200));
	private final ConfigValue<Integer> delayMax = setting(ConfigValues.ofInt("delay_max", 0, 0, 200));
	private final ConfigValue<Integer> failChance = setting(ConfigValues.ofInt("fail_chance", 0, 0, 100));
	private final ConfigValue<Boolean> placeObsidian = setting(ConfigValues.ofBoolean("place_obsidian", false));
	private final ConfigValue<Integer> switchDelay = setting(ConfigValues.ofInt("switch_delay", 1, 0, 10));
	private final ConfigValue<Integer> placeObsidianDelay = setting(ConfigValues.ofInt("place_obsidian_delay", 1, 0, 10));
	private final ConfigValue<Boolean> switchBack = setting(ConfigValues.ofBoolean("switch_back", true));
	private final ConfigValue<Boolean> render = setting(ConfigValues.ofBoolean("render", true));
	private final ConfigValue<Integer> color = setting(ConfigValues.ofColor("color", 0x8376FC));

	private int previousSlot = -1;
	private int placeTicks;
	private int breakTicks;
	private int stageTicks;
	private int placementWaitTicks;
	private Stage stage = Stage.NONE;
	private BlockHitResult sequenceHit;
	private BlockPos expectedPlacementPos;
	private BlockPos lastTargetPos;
	private long nextActionAt;
	private float lastCrystalDamage;
	private EndCrystalEntity pendingHeadBobAttack;

	public AutoCrystalFeature() {
		super("autocrystal", "AutoCrystal", "Places and breaks crystals at the crosshair.",
				FeatureCategory.COMBAT);
		placeDelay.format(value -> value + " ticks");
		breakDelay.format(value -> value + " ticks");
		delayMin.format(value -> value + " ms");
		delayMax.format(value -> value + " ms");
		switchDelay.format(value -> value + " ticks");
		placeObsidianDelay.format(value -> value + " ticks");
		failChance.format(value -> value + "%");
	}

	@Override
	protected void onEnable() {
		active = true;
		placeTicks = 0;
		breakTicks = 0;
		previousSlot = -1;
		lastTargetPos = null;
		lastCrystalDamage = 0.0F;
		nextActionAt = 0L;
		pendingHeadBobAttack = null;
		resetPlacementSequence();
	}

	@Override
	protected void onDisable() {
		active = false;
		ServerRotation.clear();
		pendingHeadBobAttack = null;
		resetPlacementSequence();
		if (switchBack.value()) {
			restoreSlot(MinecraftClient.getInstance());
		}
		lastTargetPos = null;
	}

	@Override
	public void onTick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (pendingHeadBobAttack != null) {
			EndCrystalEntity crystal = pendingHeadBobAttack;
			pendingHeadBobAttack = null;
			if (client.player != null && client.world != null && client.interactionManager != null
					&& client.currentScreen == null && crystal.isAlive() && !crystal.isRemoved()) {
				client.interactionManager.attackEntity(client.player, crystal);
				client.player.swingHand(Hand.MAIN_HAND);
				breakTicks = 0;
				lastTargetPos = crystal.getBlockPos().down();
				scheduleNextAction();
			}
			ServerRotation.clear();
			return;
		}
		if (client.player == null || client.world == null || client.interactionManager == null
				|| client.currentScreen != null || !client.isWindowFocused() || client.player.isUsingItem()
				|| !inAir.value() && !client.player.isOnGround()
				|| AutoHitCrystalFeature.active()) {
			return;
		}
		active = true;

		if (System.currentTimeMillis() < nextActionAt) {
			return;
		}

		placeTicks++;
		breakTicks++;
		if (stage != Stage.NONE) {
			tickPlacementSequence(client);
			return;
		}
		if (client.crosshairTarget instanceof EntityHitResult entityHit
				&& entityHit.getEntity() instanceof EndCrystalEntity crystal) {
			if (pauseOnKill.value() && DeathLootDetector.isLootNearby(crystal.getBlockPos())) {
				return;
			}
			if (breakTicks >= breakDelay.value() && !fails() && passesDamageTick(client, crystal)) {
				client.interactionManager.attackEntity(client.player, crystal);
				client.player.swingHand(Hand.MAIN_HAND);
				breakTicks = 0;
				lastTargetPos = crystal.getBlockPos().down();
				scheduleNextAction();
				if (switchBack.value()) {
					restoreSlot(client);
				}
			}
			return;
		}
		if (!(client.crosshairTarget instanceof BlockHitResult blockHit)) {
			return;
		}

		BlockPos pos = blockHit.getBlockPos();
		if (isCrystalBase(client, pos)) {
			if (hasEntityAbove(client, pos) || placeTicks < placeDelay.value()) {
				return;
			}
			if (!client.player.getMainHandStack().isOf(Items.END_CRYSTAL)) {
				if (autoSwitch.value()) {
					switchTo(client, Items.END_CRYSTAL);
				}
				return;
			}
			if (!fails()) {
				client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, blockHit);
				client.player.swingHand(Hand.MAIN_HAND);
				placeTicks = 0;
				lastTargetPos = pos;
				scheduleNextAction();
				if (switchBack.value()) {
					restoreSlot(client);
				}
			}
			return;
		}
		if (headBob.value() && client.crosshairTarget instanceof BlockHitResult hit
				&& attackCrystalAboveBlock(client, hit.getBlockPos())) {
			return;
		}

		if (placeObsidian.value() && canBeginPlacement(client, blockHit)) {
			beginPlacementSequence(blockHit);
			tickPlacementSequence(client);
		}
	}

	private void tickPlacementSequence(MinecraftClient client) {
		if (stageTicks > 0) {
			stageTicks--;
			return;
		}

		switch (stage) {
			case SWITCH_OBSIDIAN -> {
				if (!switchTo(client, Items.OBSIDIAN) && !switchTo(client, Items.BEDROCK)) {
					resetPlacementSequence();
					return;
				}
				stage = Stage.PLACE_OBSIDIAN;
				stageTicks = placeObsidianDelay.value();
			}
			case PLACE_OBSIDIAN -> {
				if (sequenceHit == null) {
					resetPlacementSequence();
					return;
				}
				BlockPos hitPos = sequenceHit.getBlockPos();
				BlockPos expected = client.world.getBlockState(hitPos).isReplaceable()
						? hitPos : hitPos.offset(sequenceHit.getSide());
				if (isCrystalBase(client, expected)) {
					expectedPlacementPos = expected;
					stage = Stage.SWITCH_CRYSTAL;
					stageTicks = switchDelay.value();
					return;
				}
				if (!client.world.getBlockState(expected).isAir()
						&& !client.world.getBlockState(expected).isReplaceable()) {
					resetPlacementSequence();
					return;
				}
				if (!hasEntityAbove(client, expected) && !fails()) {
					client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, sequenceHit);
					expectedPlacementPos = expected;
					stage = Stage.WAIT_OBSIDIAN;
					placementWaitTicks = 0;
				}
			}
			case WAIT_OBSIDIAN -> {
				if (expectedPlacementPos != null && isCrystalBase(client, expectedPlacementPos)) {
					stage = Stage.SWITCH_CRYSTAL;
					stageTicks = switchDelay.value();
				} else if (++placementWaitTicks >= 5) {
					stage = Stage.PLACE_OBSIDIAN;
					stageTicks = placeObsidianDelay.value();
				}
			}
			case SWITCH_CRYSTAL -> {
				if (!switchTo(client, Items.END_CRYSTAL)) {
					resetPlacementSequence();
					return;
				}
				stage = Stage.PLACE_CRYSTAL;
				stageTicks = placeDelay.value();
			}
			case PLACE_CRYSTAL -> {
				if (expectedPlacementPos == null || !isCrystalBase(client, expectedPlacementPos)) {
					resetPlacementSequence();
					return;
				}
				if (!hasEntityAbove(client, expectedPlacementPos) && !fails()) {
					BlockPos base = expectedPlacementPos;
					BlockHitResult crystalHit = new BlockHitResult(Vec3d.ofCenter(base), Direction.UP, base, false);
					client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, crystalHit);
					client.player.swingHand(Hand.MAIN_HAND);
					placeTicks = 0;
					lastTargetPos = base;
					scheduleNextAction();
					resetPlacementSequence();
					if (switchBack.value()) {
						restoreSlot(client);
					}
				}
			}
			case NONE -> {
			}
		}
	}

	private boolean canBeginPlacement(MinecraftClient client, BlockHitResult hit) {
		if (!hasHotbarItem(client, Items.END_CRYSTAL)
				|| !hasHotbarItem(client, Items.OBSIDIAN) && !hasHotbarItem(client, Items.BEDROCK)) {
			return false;
		}
		BlockPos hitPos = hit.getBlockPos();
		if (client.world.getBlockState(hitPos).isAir()) {
			return false;
		}
		BlockPos expected = client.world.getBlockState(hitPos).isReplaceable()
				? hitPos : hitPos.offset(hit.getSide());
		return client.world.getBlockState(expected).isAir()
				|| client.world.getBlockState(expected).isReplaceable()
				|| isCrystalBase(client, expected);
	}

	private void beginPlacementSequence(BlockHitResult hit) {
		sequenceHit = hit;
		BlockPos hitPos = hit.getBlockPos();
		boolean alreadyCrystalBase = isCrystalBase(MinecraftClient.getInstance(), hitPos);
		expectedPlacementPos = alreadyCrystalBase ? hitPos : null;
		stage = alreadyCrystalBase ? Stage.SWITCH_CRYSTAL : Stage.SWITCH_OBSIDIAN;
		stageTicks = switchDelay.value();
		placementWaitTicks = 0;
	}

	private boolean switchTo(MinecraftClient client, Item item) {
		int slot = findHotbarItem(client, item);
		if (slot < 0) {
			return false;
		}
		if (previousSlot < 0) {
			previousSlot = client.player.getInventory().getSelectedSlot();
		}
		client.player.getInventory().setSelectedSlot(slot);
		return client.player.getInventory().getSelectedSlot() == slot;
	}

	private void restoreSlot(MinecraftClient client) {
		if (previousSlot >= 0 && client.player != null) {
			client.player.getInventory().setSelectedSlot(previousSlot);
		}
		previousSlot = -1;
	}

	private void resetPlacementSequence() {
		stage = Stage.NONE;
		stageTicks = 0;
		placementWaitTicks = 0;
		sequenceHit = null;
		expectedPlacementPos = null;
	}

	private static boolean isCrystalBase(MinecraftClient client, BlockPos pos) {
		return client.world.getBlockState(pos).isOf(Blocks.OBSIDIAN)
				|| client.world.getBlockState(pos).isOf(Blocks.BEDROCK);
	}

	private static boolean hasEntityAbove(MinecraftClient client, BlockPos pos) {
		return client.world.getOtherEntities(null, new Box(pos.up())).stream().anyMatch(Entity::isAlive);
	}

	private static boolean hasHotbarItem(MinecraftClient client, Item item) {
		return findHotbarItem(client, item) >= 0;
	}

	private static int findHotbarItem(MinecraftClient client, Item item) {
		for (int slot = 0; slot < 9; slot++) {
			if (client.player.getInventory().getStack(slot).isOf(item)) {
				return slot;
			}
		}
		return -1;
	}

	private boolean fails() {
		return failChance.value() > 0 && ThreadLocalRandom.current().nextInt(100) < failChance.value();
	}

	private boolean passesDamageTick(MinecraftClient client, EndCrystalEntity crystal) {
		if (!damageTick.value()) {
			return true;
		}
		PlayerEntity target = client.world.getPlayers().stream()
				.filter(player -> player != client.player && player.isAlive())
				.min((first, second) -> Double.compare(client.player.squaredDistanceTo(first),
						client.player.squaredDistanceTo(second)))
				.orElse(null);
		if (target == null) {
			return true;
		}
		if (target.hurtTime == 0) {
			lastCrystalDamage = 0.0F;
		}
		float damage = (float) ExplosionDamageCalculator.crystalDamage(target,
				new Vec3d(crystal.getX(), crystal.getY(), crystal.getZ()), crystal.getBlockPos().down());
		if (damage < lastCrystalDamage) {
			return false;
		}
		lastCrystalDamage = damage;
		return true;
	}

	private boolean attackCrystalAboveBlock(MinecraftClient client, BlockPos basePos) {
		if (!isCrystalBase(client, basePos) || breakTicks < breakDelay.value() || fails()) {
			return false;
		}
		for (EndCrystalEntity crystal : client.world.getEntitiesByClass(EndCrystalEntity.class,
				new Box(basePos.up()).expand(1.0D), Entity::isAlive)) {
			if (pauseOnKill.value() && DeathLootDetector.isLootNearby(crystal.getBlockPos())
					|| !passesDamageTick(client, crystal)) {
				continue;
			}
			Box box = crystal.getBoundingBox();
			Vec3d eye = client.player.getEyePos();
			Vec3d nearest = new Vec3d(MathHelper.clamp(eye.x, box.minX, box.maxX),
					MathHelper.clamp(eye.y, box.minY, box.maxY), MathHelper.clamp(eye.z, box.minZ, box.maxZ));
			if (nearest.equals(eye)) {
				nearest = box.getCenter();
			}
			double distanceX = nearest.x - eye.x;
			double distanceY = nearest.y - eye.y;
			double distanceZ = nearest.z - eye.z;
			if (Math.sqrt(distanceX * distanceX + distanceY * distanceY + distanceZ * distanceZ) > 2.7D) {
				continue;
			}
			float yaw = client.player.getYaw();
			float pitch = (float) -Math.toDegrees(Math.atan2(distanceY,
					Math.sqrt(distanceX * distanceX + distanceZ * distanceZ)));
			Vec3d end = eye.add(Vec3d.fromPolar(MathHelper.clamp(pitch, -89.9F, 89.9F), yaw).multiply(3.0D));
			if (box.expand(0.1D).raycast(eye, end).isEmpty()) {
				continue;
			}
			ServerRotation.set(yaw, MathHelper.clamp(pitch, -89.9F, 89.9F));
			pendingHeadBobAttack = crystal;
			return true;
		}
		return false;
	}

	private void scheduleNextAction() {
		int minimum = Math.min(delayMin.value(), delayMax.value());
		int maximum = Math.max(delayMin.value(), delayMax.value());
		nextActionAt = System.currentTimeMillis()
				+ ThreadLocalRandom.current().nextLong(minimum, maximum + 1L);
	}

	@Override
	public void onWorldRender(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (!render.value() || lastTargetPos == null || client.world == null) {
			return;
		}
		Camera camera = client.gameRenderer.getCamera();
		Vec3d cameraPos = camera.getCameraPos();
		Box box = new Box(lastTargetPos).expand(0.01D).offset(-cameraPos.x, -cameraPos.y, -cameraPos.z);
		VertexConsumer consumer = context.consumers().getBuffer(WorldLayers.linesNoDepth());
		ShapeRenderer.drawBoxEdges(consumer, context.matrices().peek(), box.minX, box.minY, box.minZ,
				box.maxX, box.maxY, box.maxZ, color.value() | 0xFF000000, 1.5F);
	}

	public static boolean active() {
		return active;
	}
}

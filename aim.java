package com.birowo.client.features.combat;

import java.util.concurrent.ThreadLocalRandom;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Items;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.WindMouse;
import com.birowo.client.platform.rotation.ServerRotation;

/**
 * Guides the view toward a valid player or crystal target.
 */
public final class AimAssistFeature extends Feature {
	private static AimAssistFeature instance;
	private static volatile boolean visualHeadRotationActive;
	private static volatile float visualHeadYaw;
	private static volatile float visualHeadPitch;

	private enum Mode {
		PLAYERS,
		CRYSTALS
	}

	private enum Priority {
		CLOSEST,
		CROSSHAIR,
		FOV,
		HURT_TICK,
		LOWEST_HP,
		LOWEST_ARMOR
	}

	private enum AimMath {
		REGULAR,
		BLATANT,
		WIND_MOUSE
	}

	private enum AimVector {
		STRAIGHT,
		CLOSEST
	}

	private enum FovMode {
		SINGLE,
		SPLIT
	}

	private final ConfigValue<Mode> mode = setting(ConfigValues.ofEnum("mode", Mode.PLAYERS));
	private final ConfigValue<Priority> priority = setting(ConfigValues.ofEnum("target", Priority.CLOSEST));
	private final ConfigValue<AimMath> aimMath = setting(ConfigValues.ofEnum("aim_math", AimMath.REGULAR));
	private final ConfigValue<AimVector> aimVector = setting(ConfigValues.ofEnum("aim_vector", AimVector.STRAIGHT));
	private final ConfigValue<FovMode> fovMode = setting(ConfigValues.ofEnum("fov_mode", FovMode.SINGLE));
	private final ConfigValue<Double> fov = setting(ConfigValues.ofDouble("fov", 90.0D, 0.1D, 360.0D, 0.1D));
	private final ConfigValue<Double> yawFov = setting(ConfigValues.ofDouble("yaw_fov", 90.0D, 0.0D, 360.0D, 1.0D));
	private final ConfigValue<Double> pitchFov = setting(ConfigValues.ofDouble("pitch_fov", 90.0D, 0.0D, 180.0D, 1.0D));
	private final ConfigValue<Double> range = setting(ConfigValues.ofDouble("range", 6.0D, 0.0D, 50.0D, 0.1D));
	private final ConfigValue<Boolean> stickyTargeting = setting(ConfigValues.ofBoolean("sticky_targeting", false));
	private final ConfigValue<Boolean> throughWalls = setting(ConfigValues.ofBoolean("through_walls", false));
	private final ConfigValue<Boolean> silent = setting(ConfigValues.ofBoolean("silent_rotations", false));
	private final ConfigValue<Boolean> stopOnBlockBreak = setting(ConfigValues.ofBoolean("stop_on_block_break", true));
	private final ConfigValue<Boolean> weaponOnly = setting(ConfigValues.ofBoolean("weapon_only", false));
	private final ConfigValue<Boolean> crystalOnly = setting(ConfigValues.ofBoolean("crystal_only", false));
	private final ConfigValue<Boolean> requireLeftClick = setting(ConfigValues.ofBoolean("require_left_click", false));
	private final ConfigValue<Boolean> requireRightClick = setting(ConfigValues.ofBoolean("require_right_click", false));
	private final ConfigValue<Integer> reactionDelay = setting(ConfigValues.ofInt("reaction_delay", 0, 0, 500));
	private final ConfigValue<Double> speed = setting(ConfigValues.ofDouble("speed", 50.0D, 0.1D, 300.0D, 0.1D));
	private final ConfigValue<Double> verticalSpeed = setting(
			ConfigValues.ofDouble("vertical_speed", 50.0D, 0.1D, 300.0D, 0.1D));
	private final ConfigValue<Double> randomness = setting(ConfigValues.ofDouble("randomness", 0.0D, 0.0D, 100.0D, 0.1D));
	private final ConfigValue<Boolean> smoothen = setting(ConfigValues.ofBoolean("smoothen", false));
	private final ConfigValue<Double> smoothness = setting(ConfigValues.ofDouble("smoothness", 75.0D, 0.0D, 100.0D, 0.1D));
	private final ConfigValue<Boolean> predictMovement = setting(ConfigValues.ofBoolean("predict_movement", false));
	private final ConfigValue<Double> predictMultiply = setting(ConfigValues.ofDouble("predict_multiply", 1.0D, 1.0D, 4.0D, 0.1D));
	private final ConfigValue<Double> multipoint = setting(ConfigValues.ofDouble("multipoint", 50.0D, 0.0D, 100.0D, 1.0D));
	private final ConfigValue<Boolean> verticalOnly = setting(ConfigValues.ofBoolean("vertical_only", false));
	private final ConfigValue<Boolean> stopOnHitbox = setting(ConfigValues.ofBoolean("stop_on_hitbox", false));

	private Entity currentTarget;
	private long reactionStartedAt;
	private long reactionDelayForTarget;
	private long previousUpdateNanos;
	private float updateDeltaSeconds = 1.0F / 60.0F;
	private float lastYaw;
	private float lastPitch;
	private float lastSentYaw;
	private float lastSentPitch;
	private float yawGcdRemainder;
	private float pitchGcdRemainder;
	private boolean rotationTracking;
	private final WindMouse windMouse = new WindMouse();

	public AimAssistFeature() {
		super("aimassist", "AimAssist", "Assists aim against players or end crystals.", FeatureCategory.COMBAT);
		instance = this;
		aimMath.format(value -> title(value.name()));
		aimVector.format(value -> title(value.name()));
		fovMode.format(value -> title(value.name()));
		yawFov.format(value -> String.format("%.0f°", value));
		pitchFov.format(value -> String.format("%.0f°", value));
		mode.format(value -> title(value.name()));
		priority.format(value -> switch (value) {
			case LOWEST_HP -> "Lowest HP";
			case LOWEST_ARMOR -> "Lowest Armor";
			default -> title(value.name());
		});
		fov.format(value -> String.format("%.1f°", value));
		range.format(value -> String.format("%.1f", value));
		speed.format(value -> String.format("%.1f", value));
		verticalSpeed.format(value -> String.format("%.1f", value));
		randomness.format(value -> String.format("%.1f", value));
		smoothness.format(value -> String.format("%.1f", value));
		predictMultiply.format(value -> String.format("%.1f", value));
		reactionDelay.format(value -> value + " ms");
	}

	@Override
	protected void onEnable() {
		resetTarget();
		previousUpdateNanos = 0L;
		rotationTracking = false;
	}

	@Override
	protected void onDisable() {
		resetTarget();
		ServerRotation.clear();
		previousUpdateNanos = 0L;
		rotationTracking = false;
	}

	public static void onMouseUpdate() {
		AimAssistFeature feature = instance;
		if (feature != null && feature.enabled()) {
			feature.updateAim();
		}
	}

	private void updateAim() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || client.world == null) {
			resetTarget();
			rotationTracking = false;
			ServerRotation.clear();
			return;
		}

		long now = System.nanoTime();
		updateDeltaSeconds = previousUpdateNanos == 0L
				? 1.0F / 60.0F
				: Math.max(0.0F, Math.min(0.1F, (now - previousUpdateNanos) / 1_000_000_000.0F));
		previousUpdateNanos = now;

		if (client.currentScreen != null || !client.isWindowFocused()) {
			currentTarget = null;
			stopAiming(client, true);
			return;
		}

		if (stopOnBlockBreak.value() && client.crosshairTarget != null
				&& client.crosshairTarget.getType() == HitResult.Type.BLOCK
				&& client.options.attackKey.isPressed()) {
			currentTarget = null;
			stopAiming(client, false);
			return;
		}

		if (mode.value() == Mode.PLAYERS) {
			if (weaponOnly.value()
					&& !(client.player.getMainHandStack().isIn(net.minecraft.registry.tag.ItemTags.SWORDS))
					&& !(client.player.getMainHandStack().getItem() instanceof AxeItem)) {
				currentTarget = null;
				stopAiming(client, false);
				return;
			}
			if (requireLeftClick.value() && !client.options.attackKey.isPressed()) {
				currentTarget = null;
				stopAiming(client, false);
				return;
			}
		} else {
			if (crystalOnly.value() && client.player.getMainHandStack().getItem() != Items.END_CRYSTAL) {
				currentTarget = null;
				stopAiming(client, false);
				return;
			}
			if (requireRightClick.value() && !client.options.useKey.isPressed()) {
				currentTarget = null;
				stopAiming(client, false);
				return;
			}
		}

		Entity previousTarget = currentTarget;
		if (!isValidTarget(client, currentTarget)) {
			currentTarget = null;
		}
		if (!stickyTargeting.value() || currentTarget == null) {
			currentTarget = findTarget(client);
		}

		if (currentTarget != previousTarget) {
			reactionStartedAt = System.nanoTime();
			reactionDelayForTarget = ThreadLocalRandom.current().nextLong(
					Math.max(1L, (long) (reactionDelay.value() * 0.75D)),
					Math.max(2L, (long) (reactionDelay.value() * 1.25D) + 1L));
			windMouse.reset();
		}

		if (currentTarget == null
				|| System.nanoTime() - reactionStartedAt < reactionDelayForTarget * 1_000_000L) {
			stopAiming(client, false);
			return;
		}

		if (stopOnHitbox.value() && client.crosshairTarget instanceof EntityHitResult hit
				&& hit.getEntity() == currentTarget) {
			stopAiming(client, false);
			return;
		}

		aim(client, currentTarget);
	}

	private boolean isValidTarget(MinecraftClient client, Entity entity) {
		if (entity == null || !entity.isAlive() || entity == client.player) {
			return false;
		}
		if (mode.value() == Mode.PLAYERS && !(entity instanceof PlayerEntity)
				|| mode.value() == Mode.CRYSTALS && !(entity instanceof EndCrystalEntity)) {
			return false;
		}
		if (entity instanceof PlayerEntity player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		Vec3d eyePos = entity.getEyePos();
		if (client.player.squaredDistanceTo(entity) > range.value() * range.value()) {
			return false;
		}
		Rotation rotation = rotationTo(client.player.getEyePos(), eyePos);
		if (fovMode.value() == FovMode.SPLIT) {
			if (Math.abs(MathHelper.wrapDegrees(rotation.yaw - client.player.getYaw())) > yawFov.value() * 0.5D
					|| Math.abs(rotation.pitch - client.player.getPitch()) > pitchFov.value() * 0.5D) {
				return false;
			}
		} else if (fov.value() < 360.0D
				&& angularDistance(client.player.getYaw(), client.player.getPitch(), rotation.yaw,
						rotation.pitch) > fov.value() * 0.5D) {
			return false;
		}
		return throughWalls.value() || aimPosition(client, entity) != null;
	}

	private Entity findTarget(MinecraftClient client) {
		Entity best = null;
		double bestScore = Double.MAX_VALUE;
		double targetRange = range.value();
		Box searchBox = client.player.getBoundingBox().expand(targetRange);
		for (Entity entity : client.world.getOtherEntities(client.player, searchBox)) {
			if (!isValidTarget(client, entity)) {
				continue;
			}

			Vec3d eye = entity.getEyePos();
			double distanceSq = client.player.squaredDistanceTo(entity);
			Rotation rotation = rotationTo(client.player.getEyePos(), eye);
			double score = switch (priority.value()) {
				case CROSSHAIR, FOV -> angularDistance(client.player.getYaw(), client.player.getPitch(),
						rotation.yaw, rotation.pitch);
				case LOWEST_HP -> entity instanceof PlayerEntity player
						? (player.getHealth() + player.getAbsorptionAmount()) * 1000.0D + distanceSq
						: distanceSq;
				case LOWEST_ARMOR -> entity instanceof PlayerEntity player
						? player.getArmor() * 1000.0D + distanceSq
						: distanceSq;
				case HURT_TICK -> entity instanceof LivingEntity living && living.hurtTime > 0
						? -living.hurtTime * 1000.0D + distanceSq
						: distanceSq + 100_000.0D;
				case CLOSEST -> distanceSq;
			};
			if (score < bestScore) {
				best = entity;
				bestScore = score;
			}
		}
		return best;
	}

	private void aim(MinecraftClient client, Entity target) {
		Vec3d aimPos = aimPosition(client, target);
		if (aimPos == null) {
			stopAiming(client, false);
			return;
		}
		if (predictMovement.value() && mode.value() == Mode.PLAYERS) {
			aimPos = aimPos.add(target.getVelocity().multiply(predictMultiply.value()));
		}

		Rotation targetRotation = rotationTo(client.player.getEyePos(), aimPos);
		boolean thirdPerson = client.options.getPerspective() != Perspective.FIRST_PERSON;
		boolean silentRotation = silent.value() || thirdPerson;
		if (!rotationTracking) {
			lastYaw = client.player.getYaw();
			lastPitch = client.player.getPitch();
			lastSentYaw = lastYaw;
			lastSentPitch = lastPitch;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
		}
		rotationTracking = true;
		float baseYaw = silentRotation ? lastYaw : client.player.getYaw();
		float basePitch = silentRotation ? lastPitch : client.player.getPitch();
		float continuousTargetYaw = baseYaw + MathHelper.wrapDegrees(targetRotation.yaw - baseYaw);
		float pitchDelta = targetRotation.pitch - basePitch;

		float speedMultiplier = silentRotation ? 2.5F : 0.5F;
		float yawSpeed = speed.value().floatValue();
		float pitchSpeed = verticalSpeed.value().floatValue();
		float speedVariation = 1.0F - (float) ThreadLocalRandom.current().nextDouble()
				* (float) (randomness.value() / 100.0D) * 0.3F;
		yawSpeed *= speedVariation;
		pitchSpeed *= speedVariation;
		if (smoothen.value()) {
			float glideFactor = Math.max(0.02F, 1.0F - (float) (smoothness.value() / 100.0D));
			yawSpeed *= glideFactor;
			pitchSpeed *= glideFactor;
		}

		float nextYaw;
		float nextPitch;
		if (aimMath.value() == AimMath.WIND_MOUSE) {
			windMouse.move(baseYaw, basePitch, continuousTargetYaw,
					targetRotation.pitch, yawSpeed, pitchSpeed, updateDeltaSeconds, silentRotation);
			nextYaw = windMouse.yaw();
			nextPitch = windMouse.pitch();
		} else if (aimMath.value() == AimMath.BLATANT) {
			nextYaw = continuousTargetYaw;
			nextPitch = basePitch + pitchDelta;
		} else {
			nextYaw = lerpAngle(baseYaw, continuousTargetYaw, updateDeltaSeconds, yawSpeed * speedMultiplier);
			nextPitch = lerpAngle(basePitch, targetRotation.pitch, updateDeltaSeconds, pitchSpeed * speedMultiplier);
		}

		if (mode.value() == Mode.CRYSTALS && verticalOnly.value()) {
			nextYaw = baseYaw;
		}

		float fixedYaw = lastYaw + MathHelper.wrapDegrees(nextYaw - lastYaw);
		float fixedPitch = lastPitch + MathHelper.wrapDegrees(nextPitch - lastPitch);
		float sensitivityStep = mouseRotationStep(client);
		float accumulatedYaw = yawGcdRemainder + MathHelper.wrapDegrees(fixedYaw - lastYaw);
		float accumulatedPitch = pitchGcdRemainder + MathHelper.wrapDegrees(fixedPitch - lastPitch);
		float snappedYaw = (int) (accumulatedYaw / sensitivityStep) * sensitivityStep;
		float snappedPitch = (int) (accumulatedPitch / sensitivityStep) * sensitivityStep;
		yawGcdRemainder = MathHelper.wrapDegrees(accumulatedYaw - snappedYaw);
		pitchGcdRemainder = accumulatedPitch - snappedPitch;
		lastYaw += snappedYaw;
		lastPitch += snappedPitch;
		lastPitch = MathHelper.clamp(lastPitch, -90.0F, 90.0F);

		if (silentRotation) {
			applySilentRotations(lastYaw, lastPitch);
		} else {
			ServerRotation.clear();
			client.player.setYaw(lastYaw);
			client.player.setPitch(lastPitch);
			lastSentYaw = lastYaw;
			lastSentPitch = lastPitch;
		}
		if (thirdPerson) {
			visualHeadYaw = lastYaw;
			visualHeadPitch = lastPitch;
			visualHeadRotationActive = true;
		} else {
			clearVisualHeadRotation();
		}
	}

	private Vec3d aimPosition(MinecraftClient client, Entity target) {
		Box box = target.getBoundingBox();
		Vec3d eye = client.player.getEyePos();
		Vec3d center = box.getCenter();
		Vec3d preferred;
		if (aimVector.value() == AimVector.CLOSEST) {
			preferred = new Vec3d(
					MathHelper.clamp(eye.x, box.minX, box.maxX),
					MathHelper.clamp(eye.y, box.minY, box.maxY),
					MathHelper.clamp(eye.z, box.minZ, box.maxZ));
		} else {
			preferred = target instanceof EndCrystalEntity
					? center
					: new Vec3d(center.x, box.maxY - 0.1D, center.z);
		}

		Vec3d candidate = center.lerp(preferred, multipoint.value() / 100.0D);
		if (throughWalls.value() || isVisiblePoint(client, eye, candidate)) {
			return candidate;
		}

		Vec3d visible = closestVisiblePoint(client, eye, box, candidate);
		return visible;
	}

	private static Vec3d closestVisiblePoint(MinecraftClient client, Vec3d eye, Box box, Vec3d preferred) {
		Vec3d best = null;
		double bestDistance = Double.MAX_VALUE;
		for (int xStep = 0; xStep < 3; xStep++) {
			double x = box.minX + (box.maxX - box.minX) * xStep / 2.0D;
			for (int yStep = 0; yStep < 5; yStep++) {
				double y = box.minY + (box.maxY - box.minY) * yStep / 4.0D;
				for (int zStep = 0; zStep < 3; zStep++) {
					double z = box.minZ + (box.maxZ - box.minZ) * zStep / 2.0D;
					Vec3d point = new Vec3d(x, y, z);
					if (!isVisiblePoint(client, eye, point)) {
						continue;
					}

					double distance = point.squaredDistanceTo(preferred);
					if (distance < bestDistance) {
						best = point;
						bestDistance = distance;
					}
				}
			}
		}
		return best;
	}

	private static boolean isVisiblePoint(MinecraftClient client, Vec3d eye, Vec3d point) {
		var hit = client.world.raycast(new RaycastContext(eye, point,
				RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player));
		return hit.getType() == HitResult.Type.MISS || hit.getPos().squaredDistanceTo(point) < 1.0E-6D;
	}

	private static float lerpAngle(float current, float target, float deltaSeconds, float speed) {
		float delta = MathHelper.wrapDegrees(target - current);
		float step = speed * deltaSeconds;
		if (Math.abs(delta) <= step) {
			return current + delta;
		}
		return current + Math.signum(delta) * step;
	}

	private static float mouseRotationStep(MinecraftClient client) {
		float sensitivity = (float) (client.options.getMouseSensitivity().getValue() * 0.6D + 0.2D);
		return sensitivity * sensitivity * sensitivity * 1.2F;
	}

	private static Rotation rotationTo(Vec3d from, Vec3d to) {
		Vec3d delta = to.subtract(from);
		double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
		float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
		float pitch = (float) -Math.toDegrees(Math.atan2(delta.y, horizontal));
		return new Rotation(yaw, pitch);
	}

	private static double angularDistance(float yaw, float pitch, float targetYaw, float targetPitch) {
		double yawDelta = Math.toRadians(MathHelper.wrapDegrees(targetYaw - yaw));
		double pitchDelta = Math.toRadians(targetPitch - pitch);
		return Math.toDegrees(Math.acos(MathHelper.clamp(
				Math.cos(pitchDelta) * Math.cos(yawDelta), -1.0D, 1.0D)));
	}

	private void resetTarget() {
		currentTarget = null;
		clearVisualHeadRotation();
		windMouse.reset();
	}

	private void stopAiming(MinecraftClient client, boolean forceSilent) {
		clearVisualHeadRotation();
		windMouse.reset();
		if (client.player == null || (!silent.value() && !forceSilent)) {
			ServerRotation.clear();
			if (client.player != null) {
				lastYaw = lastSentYaw = client.player.getYaw();
				lastPitch = lastSentPitch = client.player.getPitch();
			}
			rotationTracking = false;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
			return;
		}

		if (!rotationTracking) {
			ServerRotation.clear();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			return;
		}

		if (aimMath.value() == AimMath.BLATANT) {
			ServerRotation.clear();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			rotationTracking = false;
			return;
		}

		lastYaw = lerpAngle(lastYaw, client.player.getYaw(), updateDeltaSeconds, speed.value().floatValue());
		lastPitch = lerpAngle(lastPitch, client.player.getPitch(), updateDeltaSeconds,
				verticalSpeed.value().floatValue());
		lastPitch = MathHelper.clamp(lastPitch, -90.0F, 90.0F);
		float yawDifference = Math.abs(MathHelper.wrapDegrees(lastYaw - client.player.getYaw()));
		float pitchDifference = Math.abs(lastPitch - client.player.getPitch());
		if (yawDifference < 1.0F && pitchDifference < 1.0F) {
			ServerRotation.clear();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			rotationTracking = false;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
			return;
		}

		applySilentRotations(lastYaw, lastPitch);
	}

	private void applySilentRotations(float yaw, float pitch) {
		float yawDifference = Math.abs(MathHelper.wrapDegrees(yaw - lastSentYaw));
		float pitchDifference = Math.abs(pitch - lastSentPitch);
		if (yawDifference <= 0.01F && pitchDifference <= 0.01F) {
			return;
		}

		float normalizedYaw = lastSentYaw + MathHelper.wrapDegrees(yaw - lastSentYaw);
		float normalizedPitch = MathHelper.clamp(pitch, -90.0F, 90.0F);
		ServerRotation.set(normalizedYaw, normalizedPitch);
		lastSentYaw = normalizedYaw;
		lastSentPitch = normalizedPitch;
	}

	public static boolean visualHeadRotationActive() {
		return visualHeadRotationActive;
	}

	public static float visualHeadYaw() {
		return visualHeadYaw;
	}

	public static float visualHeadPitch() {
		return visualHeadPitch;
	}

	private static void clearVisualHeadRotation() {
		visualHeadRotationActive = false;
	}

	private static String title(String value) {
		String[] words = value.toLowerCase(java.util.Locale.ROOT).split("_");
		StringBuilder result = new StringBuilder();
		for (String word : words) {
			if (!result.isEmpty()) {
				result.append(' ');
			}
			result.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return result.toString();
	}

	private record Rotation(float yaw, float pitch) {
	}
}
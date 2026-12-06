package com.birowo.client.features.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.UUID;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.Perspective;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.config.ItemListValue;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.core.util.WindMouse;
import com.birowo.client.platform.rotation.AimAssistRotationController;

/**
 * Guides the view toward a valid target.
 */
public final class AimAssistFeature extends Feature {
	private static AimAssistFeature instance;
	private static volatile boolean visualHeadRotationActive;
	private static volatile float visualHeadYaw;
	private static volatile float visualHeadPitch;
	private static final Map<UUID, Long> attackedEntityTicks = new HashMap<>();
	private static World trackedWorld;

	private enum Priority {
		CLOSEST,
		FOV,
		HURT_TICK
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

	private final ConfigValue<Priority> priority = setting(ConfigValues.ofEnum("target_priority", Priority.CLOSEST));
	private final ConfigValue<AimMath> aimMath = setting(ConfigValues.ofEnum("aim_math", AimMath.REGULAR));
	private final ConfigValue<AimVector> aimVector = setting(ConfigValues.ofEnum("aim_vector", AimVector.STRAIGHT));
	private final ConfigValue<FovMode> fovMode = setting(ConfigValues.ofEnum("fov_mode", FovMode.SINGLE));
	private final ConfigValue<Double> fov = setting(ConfigValues.ofDouble("fov", 90.0D, 0.0D, 360.0D, 1.0D));
	private final ConfigValue<Double> yawFov = setting(ConfigValues.ofDouble("yaw_fov", 90.0D, 0.0D, 360.0D, 1.0D));
	private final ConfigValue<Double> pitchFov = setting(ConfigValues.ofDouble("pitch_fov", 90.0D, 0.0D, 180.0D, 1.0D));
	private final ConfigValue<Double> range = setting(ConfigValues.ofDouble("range", 6.0D, 1.0D, 50.0D, 0.1D));
	private final ConfigValue<Boolean> throughWalls = setting(ConfigValues.ofBoolean("through_walls", false));
	private final ConfigValue<Boolean> silent = setting(ConfigValues.ofBoolean("silent_rotations", false));
	private final ConfigValue<Boolean> onClick = setting(ConfigValues.ofBoolean("on_click", false));
	private final ConfigValue<Double> horizontalMin = setting(ConfigValues.ofDouble("horizontal_min", 30.0D, 0.0D, 600.0D, 1.0D));
	private final ConfigValue<Double> horizontalMax = setting(ConfigValues.ofDouble("horizontal_max", 50.0D, 0.0D, 600.0D, 1.0D));
	private final ConfigValue<Double> verticalMin = setting(ConfigValues.ofDouble("vertical_min", 30.0D, 0.0D, 600.0D, 1.0D));
	private final ConfigValue<Double> verticalMax = setting(ConfigValues.ofDouble("vertical_max", 50.0D, 0.0D, 600.0D, 1.0D));
	private final ConfigValue<Boolean> random = setting(ConfigValues.ofBoolean("random", false));
	private final ConfigValue<Double> multipoint = setting(ConfigValues.ofDouble("multipoint", 50.0D, 0.0D, 100.0D, 1.0D));
	private final ItemListValue itemWhitelist = setting(ConfigValues.ofItemList("item_whitelist", java.util.List.of()));

	private LivingEntity currentTarget;
	private LivingEntity lastAimedTarget;
	private long previousUpdateNanos;
	private float updateDeltaSeconds = 1.0F / 60.0F;
	private float lastYaw;
	private float lastPitch;
	private float lastSentYaw;
	private float lastSentPitch;
	private float yawGcdRemainder;
	private float pitchGcdRemainder;
	private boolean rotationTracking;
	private boolean trackingSilentRotation;
	private final WindMouse windMouse = new WindMouse();
	private LivingEntity stickyAltTarget;
	private Vec3d stickyAltOffset;

	public AimAssistFeature() {
		super("aimassist", "AimAssist", "Assists aim against valid targets.", FeatureCategory.COMBAT);
		instance = this;
		aimMath.format(value -> value == AimMath.WIND_MOUSE ? "WindMouse" : title(value.name()));
		aimVector.format(value -> title(value.name()));
		fovMode.format(value -> title(value.name()));
		yawFov.format(value -> String.format("%.0f°", value));
		pitchFov.format(value -> String.format("%.0f°", value));
		priority.format(value -> value == Priority.CLOSEST ? "Nearest" : title(value.name()));
		fov.format(value -> String.format("%.1f°", value));
		range.format(value -> String.format("%.1f", value));
		horizontalMin.format(value -> String.format("%.0f", value));
		horizontalMax.format(value -> String.format("%.0f", value));
		verticalMin.format(value -> String.format("%.0f", value));
		verticalMax.format(value -> String.format("%.0f", value));
	}

	@Override
	protected void onEnable() {
		resetTarget();
		AimAssistRotationController.clear();
		previousUpdateNanos = 0L;
		rotationTracking = false;
		trackingSilentRotation = false;
	}

	@Override
	protected void onDisable() {
		resetTarget();
		AimAssistRotationController.clear();
		previousUpdateNanos = 0L;
		rotationTracking = false;
		trackingSilentRotation = false;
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
			attackedEntityTicks.clear();
			trackedWorld = null;
			rotationTracking = false;
			AimAssistRotationController.clear();
			return;
		}
		resetAttackedEntityTicks(client.world);
		updateSpeedBounds();
		long now = System.nanoTime();
		updateDeltaSeconds = previousUpdateNanos == 0L
				? 1.0F / 60.0F
				: Math.max(0.0F, Math.min(0.1F, (now - previousUpdateNanos) / 1_000_000_000.0F));
		previousUpdateNanos = now;

		if (client.currentScreen != null || !client.isWindowFocused()) {
			currentTarget = null;
			lastAimedTarget = null;
			stopAiming(client);
			return;
		}

		if (!isHoldingAllowed(client.player.getMainHandStack())
				|| onClick.value() && !client.options.attackKey.isPressed()) {
			currentTarget = null;
			stopAiming(client);
			return;
		}

		LivingEntity previousTarget = currentTarget;
		if (!isValidTarget(client, currentTarget)) {
			currentTarget = null;
		}
		LivingEntity candidate = findTarget(client);
		currentTarget = candidate;
		if (!isValidTarget(client, currentTarget)) {
			currentTarget = null;
		}

		if (currentTarget != previousTarget) {
			stickyAltTarget = null;
			stickyAltOffset = null;
			if (currentTarget == null) {
				lastAimedTarget = null;
			}
			windMouse.reset();
		}

		if (currentTarget == null) {
			stopAiming(client);
			return;
		}

		if (lastAimedTarget != currentTarget) {
			lastAimedTarget = currentTarget;
		}
		aim(client, currentTarget);
	}

	private boolean isValidTarget(MinecraftClient client, LivingEntity entity) {
		if (entity == null || entity.getEntityWorld() != client.world
				|| !entity.isAlive() || entity == client.player) {
			return false;
		}
		if (client.player.squaredDistanceTo(entity) > range.value() * range.value()) {
			return false;
		}
		Rotation rotation = rotationTo(client.player.getEyePos(), entity.getEyePos());
		if (!isInFov(client, rotation)) {
			return false;
		}
		return true;
	}

	private boolean isInFov(MinecraftClient client, Rotation rotation) {
		float yawDifference = Math.abs(MathHelper.wrapDegrees(rotation.yaw - client.player.getYaw()));
		if (fovMode.value() == FovMode.SPLIT) {
			return yawDifference <= yawFov.value() * 0.5D
					&& Math.abs(rotation.pitch - client.player.getPitch()) <= pitchFov.value() * 0.5D;
		}
		return fov.value() >= 360.0D || yawDifference <= fov.value() * 0.5D;
	}

	private LivingEntity findTarget(MinecraftClient client) {
		LivingEntity best = null;
		double bestScore = Double.MAX_VALUE;
		double targetRange = range.value();
		Box searchBox = client.player.getBoundingBox().expand(targetRange);
		for (Entity entity : client.world.getOtherEntities(client.player, searchBox)) {
			if (!(entity instanceof LivingEntity living) || !isValidTarget(client, living)) {
				continue;
			}

			double score = switch (priority.value()) {
				case FOV -> getFovDelta(client, living);
				case HURT_TICK -> attackedEntityTicks.getOrDefault(living.getUuid(), 0L);
				case CLOSEST -> client.player.distanceTo(living);
			};
			if (score < bestScore) {
				best = living;
				bestScore = score;
			} else if (score == bestScore && best != null) {
				double distance = client.player.squaredDistanceTo(living);
				double bestDistance = client.player.squaredDistanceTo(best);
				if (distance < bestDistance || distance == bestDistance
						&& getFovDelta(client, living) < getFovDelta(client, best)) {
					best = living;
				}
			}
		}
		return best;
	}

	private double getFovDelta(MinecraftClient client, LivingEntity entity) {
		Vec3d difference = entity.getEyePos().subtract(client.player.getEyePos());
		double horizontalDistance = Math.sqrt(difference.x * difference.x + difference.z * difference.z);
		float targetYaw = (float) (Math.toDegrees(Math.atan2(difference.z, difference.x)) - 90.0D);
		float targetPitch = (float) -Math.toDegrees(Math.atan2(difference.y, horizontalDistance));
		float yawDifference = Math.abs(MathHelper.wrapDegrees(targetYaw - client.player.getYaw()));
		float pitchDifference = Math.abs(targetPitch - client.player.getPitch());
		return Math.sqrt(yawDifference * yawDifference + pitchDifference * pitchDifference);
	}

	private boolean isHoldingAllowed(ItemStack stack) {
		if (itemWhitelist.items().isEmpty()) {
			return true;
		}
		String itemId = Registries.ITEM.getId(stack.getItem()).toString();
		return itemWhitelist.items().contains(itemId);
	}

	public static void onEntityAttacked(Entity target) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (target instanceof LivingEntity living && client.player != null && client.world != null) {
			resetAttackedEntityTicks(client.world);
			attackedEntityTicks.put(living.getUuid(), (long) client.player.age);
		}
	}

	private static void resetAttackedEntityTicks(World world) {
		if (trackedWorld != world) {
			attackedEntityTicks.clear();
			trackedWorld = world;
		}
	}

	private void aim(MinecraftClient client, LivingEntity target) {
		Vec3d aimPos = aimPosition(client, target);
		if (aimPos == null) {
			stopAiming(client);
			return;
		}

		Rotation targetRotation = rotationTo(client.player.getEyePos(), aimPos);
		boolean thirdPerson = client.options.getPerspective() != Perspective.FIRST_PERSON;
		boolean silentRotation = silent.value();
		if (!rotationTracking || trackingSilentRotation != silentRotation) {
			if (rotationTracking && trackingSilentRotation && !silentRotation) {
				AimAssistRotationController.clear();
			}
			lastYaw = client.player.getYaw();
			lastPitch = client.player.getPitch();
			lastSentYaw = lastYaw;
			lastSentPitch = lastPitch;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
			windMouse.reset();
		}
		rotationTracking = true;
		trackingSilentRotation = silentRotation;
		float baseYaw = silentRotation ? lastYaw : client.player.getYaw();
		float basePitch = silentRotation ? lastPitch : client.player.getPitch();
		float continuousTargetYaw = baseYaw + MathHelper.wrapDegrees(targetRotation.yaw - baseYaw);
		float pitchDelta = targetRotation.pitch - basePitch;

		float speedMultiplier = silentRotation ? 2.5F : 0.5F;
		float maximumSpeed = silentRotation ? 600.0F : 300.0F;
		float yawSpeed = randomSpeed(horizontalMin.value(), horizontalMax.value(), maximumSpeed);
		float pitchSpeed = randomSpeed(verticalMin.value(), verticalMax.value(), maximumSpeed);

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
			AimAssistRotationController.clear();
			client.player.setYaw(lastYaw);
			client.player.setPitch(lastPitch);
			lastSentYaw = lastYaw;
			lastSentPitch = lastPitch;
		}
		updateVisualHeadRotation(client, thirdPerson, silentRotation);
	}

	private Vec3d aimPosition(MinecraftClient client, LivingEntity target) {
		float tickDelta = client.getRenderTickCounter().getTickProgress(false);
		Vec3d currentPosition = new Vec3d(target.getX(), target.getY(), target.getZ());
		Box box = target.getBoundingBox().offset(target.getLerpedPos(tickDelta).subtract(currentPosition));
		Vec3d eye = client.player.getEyePos();
		Vec3d center = box.getCenter();
		Vec3d preferred = aimVector.value() == AimVector.CLOSEST
				? new Vec3d(
						MathHelper.clamp(eye.x, box.minX, box.maxX),
						MathHelper.clamp(eye.y, box.minY, box.maxY),
						MathHelper.clamp(eye.z, box.minZ, box.maxZ))
				: new Vec3d(center.x, box.maxY - 0.1D, center.z);

		Vec3d candidate = center.lerp(preferred, multipoint.value() / 100.0D);
		if (random.value()) {
			Vec3d randomPoint;
			if (aimVector.value() == AimVector.CLOSEST) {
				double width = (box.maxX - box.minX) * 0.9D;
				double height = (box.maxY - box.minY) * 0.9D;
				double depth = (box.maxZ - box.minZ) * 0.9D;
				randomPoint = new Vec3d(
						MathHelper.clamp(candidate.x + (ThreadLocalRandom.current().nextDouble() - 0.5D) * width,
								box.minX, box.maxX),
						MathHelper.clamp(candidate.y + (ThreadLocalRandom.current().nextDouble() - 0.5D) * height,
								box.minY, box.maxY),
						MathHelper.clamp(candidate.z + (ThreadLocalRandom.current().nextDouble() - 0.5D) * depth,
								box.minZ, box.maxZ));
			} else {
				randomPoint = new Vec3d(
						ThreadLocalRandom.current().nextDouble(box.minX, box.maxX),
						ThreadLocalRandom.current().nextDouble(box.minY, box.maxY),
						ThreadLocalRandom.current().nextDouble(box.minZ, box.maxZ));
			}
			candidate = candidate.lerp(randomPoint, 0.5D);
		}
		if (throughWalls.value() || isVisiblePoint(client, eye, candidate)) {
			stickyAltTarget = null;
			stickyAltOffset = null;
			return candidate;
		}

		if (stickyAltTarget == target && stickyAltOffset != null) {
			Vec3d stickyPoint = new Vec3d(box.minX + stickyAltOffset.x,
					box.minY + stickyAltOffset.y, box.minZ + stickyAltOffset.z);
			if (isInsideBox(stickyPoint, box) && isVisiblePoint(client, eye, stickyPoint)) {
				return stickyPoint;
			}
		}

		Vec3d visible = closestVisiblePoint(client, eye, box, candidate);
		if (visible != null) {
			stickyAltTarget = target;
			stickyAltOffset = new Vec3d(visible.x - box.minX, visible.y - box.minY, visible.z - box.minZ);
		} else {
			stickyAltTarget = null;
			stickyAltOffset = null;
		}
		return visible;
	}

	private static boolean isInsideBox(Vec3d point, Box box) {
		return point.x >= box.minX && point.x <= box.maxX
				&& point.y >= box.minY && point.y <= box.maxY
				&& point.z >= box.minZ && point.z <= box.maxZ;
	}

	private static float randomSpeed(double minimum, double maximum, float cap) {
		double lower = Math.max(0.0D, Math.min(minimum, cap));
		double upper = Math.max(lower, Math.min(maximum, cap));
		return (float) (upper <= lower ? lower : ThreadLocalRandom.current().nextDouble(lower, upper));
	}

	private void updateSpeedBounds() {
		double maximum = silent.value() ? 600.0D : 300.0D;
		horizontalMin.range(0.0D, maximum, 1.0D);
		horizontalMax.range(0.0D, maximum, 1.0D);
		verticalMin.range(0.0D, maximum, 1.0D);
		verticalMax.range(0.0D, maximum, 1.0D);
		horizontalMax.set(Math.min(horizontalMax.value(), maximum));
		horizontalMin.set(Math.min(horizontalMin.value(), horizontalMax.value()));
		verticalMax.set(Math.min(verticalMax.value(), maximum));
		verticalMin.set(Math.min(verticalMin.value(), verticalMax.value()));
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

	private void resetTarget() {
		currentTarget = null;
		lastAimedTarget = null;
		stickyAltTarget = null;
		stickyAltOffset = null;
		clearVisualHeadRotation();
		windMouse.reset();
	}

	private void stopAiming(MinecraftClient client) {
		windMouse.reset();
		if (currentTarget == null) {
			lastAimedTarget = null;
		}
		if (client.player == null || !silent.value()) {
			AimAssistRotationController.clear();
			clearVisualHeadRotation();
			if (client.player != null) {
				lastYaw = lastSentYaw = client.player.getYaw();
				lastPitch = lastSentPitch = client.player.getPitch();
			}
			rotationTracking = false;
			trackingSilentRotation = false;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
			return;
		}

		if (!rotationTracking) {
			AimAssistRotationController.clear();
			clearVisualHeadRotation();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			return;
		}

		if (aimMath.value() == AimMath.BLATANT) {
			AimAssistRotationController.clear();
			clearVisualHeadRotation();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			rotationTracking = false;
			trackingSilentRotation = false;
			return;
		}

		lastYaw = lerpAngle(lastYaw, client.player.getYaw(), updateDeltaSeconds,
				randomSpeed(horizontalMin.value(), horizontalMax.value(), silent.value() ? 600.0F : 300.0F));
		lastPitch = lerpAngle(lastPitch, client.player.getPitch(), updateDeltaSeconds,
				randomSpeed(verticalMin.value(), verticalMax.value(), silent.value() ? 600.0F : 300.0F));
		lastPitch = MathHelper.clamp(lastPitch, -90.0F, 90.0F);
		float yawDifference = Math.abs(MathHelper.wrapDegrees(lastYaw - client.player.getYaw()));
		float pitchDifference = Math.abs(lastPitch - client.player.getPitch());
		if (yawDifference < 1.0F && pitchDifference < 1.0F) {
			AimAssistRotationController.clear();
			clearVisualHeadRotation();
			lastYaw = lastSentYaw = client.player.getYaw();
			lastPitch = lastSentPitch = client.player.getPitch();
			rotationTracking = false;
			trackingSilentRotation = false;
			yawGcdRemainder = 0.0F;
			pitchGcdRemainder = 0.0F;
			return;
		}

		applySilentRotations(lastYaw, lastPitch);
		updateVisualHeadRotation(client,
				client.options.getPerspective() != Perspective.FIRST_PERSON, true);
	}

	private void updateVisualHeadRotation(MinecraftClient client, boolean thirdPerson, boolean silentRotation) {
		if (!thirdPerson) {
			clearVisualHeadRotation();
			return;
		}

		visualHeadYaw = silentRotation && AimAssistRotationController.active()
				? AimAssistRotationController.yaw() : lastYaw;
		visualHeadPitch = silentRotation && AimAssistRotationController.active()
				? AimAssistRotationController.pitch() : lastPitch;
		visualHeadRotationActive = true;
	}

	private void applySilentRotations(float yaw, float pitch) {
		float yawDifference = Math.abs(MathHelper.wrapDegrees(yaw - lastSentYaw));
		float pitchDifference = Math.abs(pitch - lastSentPitch);
		if (yawDifference <= 0.01F && pitchDifference <= 0.01F) {
			return;
		}

		float normalizedYaw = lastSentYaw + MathHelper.wrapDegrees(yaw - lastSentYaw);
		float normalizedPitch = MathHelper.clamp(pitch, -90.0F, 90.0F);
		AimAssistRotationController.set(normalizedYaw, normalizedPitch);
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
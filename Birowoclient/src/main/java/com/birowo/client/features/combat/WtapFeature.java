package com.birowo.client.features.combat;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.WtapController;

/**
 * Briefly releases forward movement after attacking an entity.
 *
 * <p>This changes only local movement input; it does not alter attack packets or entity
 * knockback. The server remains authoritative over combat results.
 */
public final class WtapFeature extends Feature {
	private final ConfigValue<Double> chance = setting(ConfigValues.ofDouble("chance", 100.0D, 0.0D, 100.0D, 1.0D));
	private final ConfigValue<Double> minimumHold = setting(ConfigValues.ofDouble("hold_min", 100.0D, 0.0D, 400.0D, 1.0D));
	private final ConfigValue<Double> maximumHold = setting(ConfigValues.ofDouble("hold_max", 200.0D, 0.0D, 400.0D, 1.0D));
	private final ConfigValue<Double> minimumReaction = setting(
			ConfigValues.ofDouble("reaction_min", 10.0D, 0.0D, 50.0D, 1.0D));
	private final ConfigValue<Double> maximumReaction = setting(
			ConfigValues.ofDouble("reaction_max", 30.0D, 0.0D, 50.0D, 1.0D));

	public WtapFeature() {
		super("wtap", "W Tap", "Releases forward movement for a randomized interval after a player attack.",
				FeatureCategory.COMBAT);
		chance.format(value -> String.format("%.0f%%", value));
		minimumHold.format(value -> String.format("%.0f ms", value));
		maximumHold.format(value -> String.format("%.0f ms", value));
		minimumReaction.format(value -> String.format("%.0f ms", value));
		maximumReaction.format(value -> String.format("%.0f ms", value));
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		WtapController.configure(false, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
	}

	@Override
	public void onTick() {
		updateController();
		WtapController.tick();
	}

	@Override
	public void onRender() {
		updateController();
		WtapController.tick();
	}

	private void updateController() {
		WtapController.configure(true, chance.value(), minimumHold.value(), maximumHold.value(),
				minimumReaction.value(), maximumReaction.value());
	}
}

package com.birowo.client.features.misc;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.CriticalsController;

/**
 * Adds the selected critical-hit timing to local player attacks.
 */
public final class CriticalsFeature extends Feature {
	private final ConfigValue<CriticalsController.Mode> mode = setting(
			ConfigValues.ofEnum("mode", CriticalsController.Mode.LEGIT));

	public CriticalsFeature() {
		super("criticals", "Criticals", "Times attacks to produce critical hits.",
				FeatureCategory.COMBAT);
		mode.format(value -> switch (value) {
			case LEGIT -> "Legit";
			case MINIMAL -> "Minimal";
			case SILENT -> "Silent";
		});
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		CriticalsController.configure(false, mode.value());
		CriticalsController.reset();
	}

	@Override
	public void onTick() {
		updateController();
		CriticalsController.tick();
	}

	private void updateController() {
		CriticalsController.configure(true, mode.value());
	}
}

package com.birowo.client.features.render;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.render.TotemAnimationController;

/**
 * Changes the speed at which the floating totem pop-up animates.
 */
public final class TotemAnimationFeature extends Feature {
	private final ConfigValue<Integer> speed = setting(ConfigValues.ofInt("speed", 1, 0, 20));

	public TotemAnimationFeature() {
		super("totemanimation", "Totem Animation", "Adjusts the speed of the floating totem animation.",
				FeatureCategory.RENDER);
		speed.format(value -> value + " extra ticks");
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		TotemAnimationController.configure(0);
	}

	@Override
	public void onTick() {
		updateController();
	}

	private void updateController() {
		TotemAnimationController.configure(speed.value());
	}
}

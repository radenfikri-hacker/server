package com.birowo.client.features.misc;

import net.minecraft.client.MinecraftClient;

import com.birowo.client.core.config.ConfigValue;
import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;
import com.birowo.client.platform.combat.NameHiderController;

/**
 * Replaces the local player's name and, optionally, every rendered occurrence of it.
 */
public final class NameHiderFeature extends Feature {
	private final ConfigValue<String> customName = setting(ConfigValues.ofString("custom_name", "Birowo"));
	private final ConfigValue<Boolean> replaceAll = setting(ConfigValues.ofBoolean("replace_all", true));

	public NameHiderFeature() {
		super("namehider", "NameHider",
				"Replaces your name with custom text and can replace every rendered occurrence.",
				FeatureCategory.MISC);
	}

	@Override
	protected void onEnable() {
		updateController();
	}

	@Override
	protected void onDisable() {
		NameHiderController.configure(false, "", "");
	}

	@Override
	public void onTick() {
		updateController();
	}

	private void updateController() {
		MinecraftClient client = MinecraftClient.getInstance();
		NameHiderController.configure(client.player != null, client.getSession().getUsername(),
				customName.value(), replaceAll.value());
	}
}

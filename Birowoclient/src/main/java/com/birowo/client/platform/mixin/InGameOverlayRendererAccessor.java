package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.gui.hud.InGameOverlayRenderer;

@Mixin(InGameOverlayRenderer.class)
public interface InGameOverlayRendererAccessor {
	@Invoker("tickFloatingItemTimer")
	void birowo$tickFloatingItemTimer();
}

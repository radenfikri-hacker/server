package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.item.ItemDisplayContext;

@Mixin(ItemRenderState.class)
public interface ItemRenderStateAccessor {
	@Accessor("displayContext")
	ItemDisplayContext birowo$getDisplayContext();
}

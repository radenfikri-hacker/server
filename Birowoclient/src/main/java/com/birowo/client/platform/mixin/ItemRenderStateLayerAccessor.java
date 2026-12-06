package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.render.item.ItemRenderState;

@Mixin(ItemRenderState.LayerRenderState.class)
public interface ItemRenderStateLayerAccessor {
	@Accessor("field_55345")
	ItemRenderState birowo$getItemRenderState();
}

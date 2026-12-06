package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.item.ItemDisplayContext;

import com.birowo.client.features.render.ItemModelFeature;

@Mixin(ItemRenderState.LayerRenderState.class)
public abstract class ItemRenderStateMixin implements ItemRenderStateLayerAccessor {
	private boolean birowo$shouldGlow() {
		ItemRenderState state = birowo$getItemRenderState();
		ItemDisplayContext displayContext = ((ItemRenderStateAccessor) state).birowo$getDisplayContext();
		return displayContext != null && displayContext.isFirstPerson() && ItemModelFeature.glowEnabled();
	}

	@ModifyArg(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitItem(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/item/ItemDisplayContext;III[ILjava/util/List;Lnet/minecraft/client/render/RenderLayer;Lnet/minecraft/client/render/item/ItemRenderState$Glint;)V"),
			index = 4, require = 1)
	private int birowo$colourHeldItemGlow(int outlineColour) {
		return birowo$shouldGlow() ? ItemModelFeature.glowColour(outlineColour) : outlineColour;
	}

	@ModifyArg(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitItem(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/item/ItemDisplayContext;III[ILjava/util/List;Lnet/minecraft/client/render/RenderLayer;Lnet/minecraft/client/render/item/ItemRenderState$Glint;)V"),
			index = 8, require = 1)
	private ItemRenderState.Glint birowo$enableHeldItemGlow(ItemRenderState.Glint glint) {
		return birowo$shouldGlow() ? ItemModelFeature.glint(glint) : glint;
	}
}

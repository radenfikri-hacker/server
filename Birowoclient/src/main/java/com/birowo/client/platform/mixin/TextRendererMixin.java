package com.birowo.client.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;

import com.birowo.client.platform.combat.NameHiderController;

@Mixin(TextRenderer.class)
public abstract class TextRendererMixin {
	@ModifyVariable(method = "draw(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/font/TextRenderer$TextLayerType;II)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private String birowo$replaceDrawString(String text) {
		return NameHiderController.replaceString(text);
	}

	@ModifyVariable(method = "draw(Lnet/minecraft/text/Text;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/font/TextRenderer$TextLayerType;II)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private Text birowo$replaceDrawText(Text text) {
		return NameHiderController.replaceText(text);
	}

	@ModifyVariable(method = "draw(Lnet/minecraft/text/OrderedText;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/render/VertexConsumerProvider;Lnet/minecraft/client/font/TextRenderer$TextLayerType;II)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 1)
	private OrderedText birowo$replaceDrawOrderedText(OrderedText text) {
		return NameHiderController.replaceOrderedText(text);
	}

	@ModifyVariable(method = "getWidth(Ljava/lang/String;)I", at = @At("HEAD"), argsOnly = true,
			ordinal = 0, require = 1)
	private String birowo$replaceStringWidth(String text) {
		return NameHiderController.replaceString(text);
	}

	@ModifyVariable(method = "getWidth(Lnet/minecraft/text/StringVisitable;)I", at = @At("HEAD"),
			argsOnly = true, ordinal = 0, require = 1)
	private StringVisitable birowo$replaceVisitableWidth(StringVisitable text) {
		return NameHiderController.replaceVisitable(text);
	}

	@ModifyVariable(method = "getWidth(Lnet/minecraft/text/OrderedText;)I", at = @At("HEAD"),
			argsOnly = true, ordinal = 0, require = 1)
	private OrderedText birowo$replaceOrderedWidth(OrderedText text) {
		return NameHiderController.replaceOrderedText(text);
	}
}

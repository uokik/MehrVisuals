package com.mehrvisuals.mixin;

import com.mehrvisuals.visual.DynamicIslandRenderer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Screenshot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Consumer;

@Mixin(Screenshot.class)
public class ScreenshotMixin {
	@ModifyVariable(
		method = "takeScreenshot(Lcom/mojang/blaze3d/pipeline/RenderTarget;ILjava/util/function/Consumer;)V",
		at = @At("HEAD"),
		argsOnly = true
	)
	private static Consumer<NativeImage> mehrvisuals$wrapScreenshotConsumer(
		Consumer<NativeImage> original, RenderTarget renderTarget, int downscaleFactor
	) {
		return image -> {
			DynamicIslandRenderer.onScreenshot(image);
			if (original != null) {
				original.accept(image);
			}
		};
	}
}

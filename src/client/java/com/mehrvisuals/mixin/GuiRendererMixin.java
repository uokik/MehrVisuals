package com.mehrvisuals.mixin;

import com.mehrvisuals.gui.render.LiquidGlassRenderer;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public class GuiRendererMixin {
	@Inject(method = "render", at = @At("HEAD"))
	private void mehrvisuals$captureSceneBeforeGui(CallbackInfo ci) {
		LiquidGlassRenderer.captureSceneSnapshot();
	}
}

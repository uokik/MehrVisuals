package com.mehrvisuals.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
	@Invoker("innerBlit")
	void invokeInnerBlit(RenderPipeline pipeline, GpuTextureView texture, GpuSampler sampler,
		int x0, int y0, int x1, int y1, float u0, float u1, float v0, float v1, int color);

	@Accessor("guiRenderState")
	GuiRenderState getGuiRenderState();

	@Accessor("scissorStack")
	GuiGraphicsExtractor.ScissorStack getScissorStack();
}

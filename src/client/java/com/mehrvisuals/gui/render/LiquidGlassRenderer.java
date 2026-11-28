package com.mehrvisuals.gui.render;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

import java.util.Arrays;
import java.util.List;

public final class LiquidGlassRenderer {
	public record ClusterBox(float x, float y, float w, float h, float cornerRadius) {}

	public static final int MAX_CLUSTERS = 8;
	public static final int MAX_BOXES_PER_CLUSTER = 8;
	private static final int DATA_W = MAX_BOXES_PER_CLUSTER;
	private static final int DATA_H = MAX_CLUSTERS * 3;

	public static final RenderPipeline LIQUID_GLASS_PIPELINE = RenderPipeline.builder()
		.withLocation(Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "pipeline/liquid_glass"))
		.withBindGroupLayout(BindGroupLayouts.GLOBALS)
		.withBindGroupLayout(BindGroupLayouts.PROJECTION)
		.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
		.withVertexShader(Identifier.withDefaultNamespace("core/position_tex_color"))
		.withFragmentShader(Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "core/liquid_glass"))
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.build();

	public static final RenderPipeline LIQUID_GLASS_MERGE_PIPELINE = RenderPipeline.builder()
		.withLocation(Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "pipeline/liquid_glass_merge"))
		.withBindGroupLayout(BindGroupLayouts.GLOBALS)
		.withBindGroupLayout(BindGroupLayouts.PROJECTION)
		.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1)
		.withVertexShader(Identifier.withDefaultNamespace("core/position_tex_color"))
		.withFragmentShader(Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "core/liquid_glass_merge"))
		.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
		.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
		.withPrimitiveTopology(PrimitiveTopology.QUADS)
		.build();

	private static GpuTexture snapshotTexture;
	private static GpuTextureView snapshotView;
	private static int cachedW = -1;
	private static int cachedH = -1;
	private static GpuFormat cachedFormat;
	private static boolean dirtyFrame = false;

	private static DynamicTexture mergeDataTex;
	private static final int[] mergeDataAbgr = new int[DATA_W * DATA_H];

	private LiquidGlassRenderer() {
	}

	public static void requestSnapshot() {
		dirtyFrame = true;
	}

	private static void ensureMergeDataTex() {
		if (mergeDataTex == null) {
			mergeDataTex = new DynamicTexture(() -> "mehrvisuals_glass_merge_data", DATA_W, DATA_H, false);
		}
	}

	public static void beginMergeFrame() {
		Arrays.fill(mergeDataAbgr, 0);
	}

	public static void uploadMergeFrame() {
		if (mergeDataTex == null) {
			return;
		}
		NativeImage ni = mergeDataTex.getPixels();
		if (ni != null) {
			var buf = ni.getPixelBytes();
			buf.rewind();
			buf.asIntBuffer().put(mergeDataAbgr, 0, mergeDataAbgr.length);
			mergeDataTex.upload();
		}
	}

	public static void captureSceneSnapshot() {
		if (!dirtyFrame) {
			return;
		}
		dirtyFrame = false;

		Minecraft mc = Minecraft.getInstance();
		if (mc.gameRenderer == null) {
			return;
		}
		RenderTarget main = mc.gameRenderer.mainRenderTarget();
		if (main == null) {
			return;
		}
		GpuTexture src = main.getColorTexture();
		if (src == null || src.isClosed()) {
			return;
		}

		int w = src.getWidth(0);
		int h = src.getHeight(0);
		GpuFormat fmt = src.getFormat();
		if (w <= 0 || h <= 0) {
			return;
		}

		GpuDevice device = RenderSystem.getDevice();
		if (snapshotTexture == null || snapshotTexture.isClosed() || cachedW != w || cachedH != h || cachedFormat != fmt) {
			if (snapshotView != null) {
				snapshotView.close();
				snapshotView = null;
			}
			if (snapshotTexture != null && !snapshotTexture.isClosed()) {
				snapshotTexture.close();
				snapshotTexture = null;
			}
			snapshotTexture = device.createTexture(
				"mehrvisuals_liquid_glass_bg",
				GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
				fmt, w, h, 1, 1
			);
			snapshotView = device.createTextureView(snapshotTexture);
			cachedW = w;
			cachedH = h;
			cachedFormat = fmt;
		}

		device.createCommandEncoder().copyTextureToTexture(src, snapshotTexture, 0, 0, 0, 0, 0, w, h);
	}

	public static void draw(GuiGraphicsExtractor g, int x, int y, int w, int h,
		float cornerRadius, float darkTint, float refractionStrength, float alpha) {
		requestSnapshot();
		if (snapshotView == null || snapshotTexture == null || snapshotTexture.isClosed() || alpha <= 0.02f) {
			return;
		}

		float rNorm = Math.max(0.0f, Math.min(1.0f, (cornerRadius / Math.max(1.0f, Math.min(w, h))) * 2.0f));
		int rByte = Math.max(1, Math.min(255, Math.round(rNorm * 255.0f)));
		int gByte = Math.max(0, Math.min(255, Math.round(Math.max(0.0f, Math.min(1.0f, darkTint)) * 255.0f)));
		int bByte = Math.max(0, Math.min(255, Math.round(Math.max(0.0f, Math.min(1.0f, refractionStrength / 1.5f)) * 255.0f)));
		int aByte = Math.max(1, Math.min(255, Math.round(Math.max(0.0f, Math.min(1.0f, alpha)) * 255.0f)));
		int packed = (aByte << 24) | (rByte << 16) | (gByte << 8) | bByte;

		GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		((GuiGraphicsExtractorAccessor) g).invokeInnerBlit(
			LIQUID_GLASS_PIPELINE, snapshotView, sampler,
			x, y, x + w, y + h,
			0.0f, 1.0f, 0.0f, 1.0f,
			packed
		);
	}

	/**
	 * Renders a multi-box metaball Liquid Glass droplet group (up to 8 boxes per cluster, up to 8 clusters per frame).
	 */
	public static void drawMergedCluster(
		GuiGraphicsExtractor g,
		int clusterId,
		int quadX, int quadY, int quadW, int quadH,
		List<ClusterBox> boxes,
		float smoothKPx, float darkTint, float refractionStrength, float alpha
	) {
		requestSnapshot();
		if (snapshotView == null || snapshotTexture == null || snapshotTexture.isClosed() || alpha <= 0.02f
			|| clusterId < 0 || clusterId >= MAX_CLUSTERS || boxes.isEmpty() || quadW <= 0 || quadH <= 0) {
			return;
		}

		ensureMergeDataTex();
		int baseRow = clusterId * 3;
		int count = Math.min(MAX_BOXES_PER_CLUSTER, boxes.size());
		for (int i = 0; i < count; i++) {
			ClusterBox box = boxes.get(i);
			float cxNorm = (box.x() + box.w() * 0.5f - quadX) / quadW;
			float cyNorm = (box.y() + box.h() * 0.5f - quadY) / quadH;
			float hwNorm = (box.w() * 0.5f) / quadW;
			float hhNorm = (box.h() * 0.5f) / quadH;
			float minHalf = Math.max(1.0f, Math.min(box.w(), box.h()) * 0.5f);
			float rNorm = Math.max(0.01f, Math.min(1.0f, box.cornerRadius() / minHalf));

			mergeDataAbgr[baseRow * DATA_W + i] = packPair16(cxNorm, cyNorm);
			mergeDataAbgr[(baseRow + 1) * DATA_W + i] = packPair16(hwNorm, hhNorm);
			int rB = clampByte(rNorm * 255.0f);
			int gB = 255;
			mergeDataAbgr[(baseRow + 2) * DATA_W + i] = (255 << 24) | (gB << 8) | rB;
		}

		float kNorm = Math.max(0.0f, Math.min(1.0f, smoothKPx / 36.0f));
		int rByte = clampByte(kNorm * 255.0f);
		int gByte = clampByte(Math.max(0.0f, Math.min(1.0f, darkTint)) * 255.0f);
		int bByte = clampByte(Math.max(0.0f, Math.min(1.0f, refractionStrength / 1.5f)) * 255.0f);
		int aByte = Math.max(1, clampByte(Math.max(0.0f, Math.min(1.0f, alpha)) * 255.0f));
		int packed = (aByte << 24) | (rByte << 16) | (gByte << 8) | bByte;

		GpuSampler linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		GpuSampler nearestSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		TextureSetup texSetup = TextureSetup.doubleTexture(snapshotView, linearSampler, mergeDataTex.getTextureView(), nearestSampler);

		GuiGraphicsExtractorAccessor acc = (GuiGraphicsExtractorAccessor) g;
		acc.getGuiRenderState().addGuiElement(new BlitRenderState(
			LIQUID_GLASS_MERGE_PIPELINE,
			texSetup,
			new Matrix3x2f(g.pose()),
			quadX, quadY, quadX + quadW, quadY + quadH,
			0.0f, 1.0f, clusterId + 0.1f, clusterId + 0.9f,
			packed,
			acc.getScissorStack().peek()
		));
	}

	private static int packPair16(float aNorm, float bNorm) {
		int qa = Math.max(0, Math.min(65535, Math.round(aNorm * 65535.0f)));
		int qb = Math.max(0, Math.min(65535, Math.round(bNorm * 65535.0f)));
		int r = (qa >>> 8) & 0xFF;
		int g = qa & 0xFF;
		int b = (qb >>> 8) & 0xFF;
		int a = qb & 0xFF;
		return (a << 24) | (b << 16) | (g << 8) | r;
	}

	private static int clampByte(float v) {
		return Math.max(0, Math.min(255, Math.round(v)));
	}
}

package com.mehrvisuals.gui.render;

import com.mehrvisuals.MehrVisualsClient;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.Color;

public final class UiRenderer {
	private static final int TEX_SIZE = 64;
	private static final int CORNER_UV = 24;
	private static final int SHADOW_UV = 22;

	private static final Identifier ROUNDED_TEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_rounded");
	private static final Identifier CIRCLE_TEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_circle");
	private static final Identifier SHADOW_TEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_shadow");
	private static final Identifier SB_TEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_color_sb");
	private static final Identifier HUE_TEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_color_hue");

	private static boolean initialized = false;
	private static DynamicTexture sbTexture;
	private static float cachedHue = -1.0f;

	private UiRenderer() {
	}

	private static void ensureTextures() {
		if (initialized) {
			return;
		}
		initialized = true;
		Minecraft mc = Minecraft.getInstance();

		// 1. SDF Rounded Rect (64x64, corner radius = 24px)
		NativeImage roundedImg = new NativeImage(TEX_SIZE, TEX_SIZE, false);
		float half = TEX_SIZE / 2.0f;
		float boxHalf = half - CORNER_UV;
		for (int y = 0; y < TEX_SIZE; y++) {
			for (int x = 0; x < TEX_SIZE; x++) {
				float dx = Math.max(0.0f, Math.abs(x + 0.5f - half) - boxHalf);
				float dy = Math.max(0.0f, Math.abs(y + 0.5f - half) - boxHalf);
				float dist = (float) Math.sqrt(dx * dx + dy * dy) - CORNER_UV;
				float alpha = Math.max(0.0f, Math.min(1.0f, 0.75f - dist * 0.65f));
				int a = Math.round(alpha * 255.0f);
				roundedImg.setPixel(x, y, (a << 24) | 0x00FFFFFF);
			}
		}
		DynamicTexture roundedTex = new DynamicTexture(() -> "mehrvisuals_rounded", roundedImg);
		mc.getTextureManager().register(ROUNDED_TEX, roundedTex);

		// 2. SDF Circle (64x64, radius = 28px)
		NativeImage circleImg = new NativeImage(TEX_SIZE, TEX_SIZE, false);
		float circleR = 28.0f;
		for (int y = 0; y < TEX_SIZE; y++) {
			for (int x = 0; x < TEX_SIZE; x++) {
				float dx = x + 0.5f - half;
				float dy = y + 0.5f - half;
				float dist = (float) Math.sqrt(dx * dx + dy * dy) - circleR;
				float alpha = Math.max(0.0f, Math.min(1.0f, 0.75f - dist * 0.65f));
				int a = Math.round(alpha * 255.0f);
				circleImg.setPixel(x, y, (a << 24) | 0x00FFFFFF);
			}
		}
		DynamicTexture circleTex = new DynamicTexture(() -> "mehrvisuals_circle", circleImg);
		mc.getTextureManager().register(CIRCLE_TEX, circleTex);

		// 3. Soft Drop Shadow (64x64)
		NativeImage shadowImg = new NativeImage(TEX_SIZE, TEX_SIZE, false);
		float innerHalf = half - SHADOW_UV;
		for (int y = 0; y < TEX_SIZE; y++) {
			for (int x = 0; x < TEX_SIZE; x++) {
				float dx = Math.max(0.0f, Math.abs(x + 0.5f - half) - innerHalf);
				float dy = Math.max(0.0f, Math.abs(y + 0.5f - half) - innerHalf);
				float dist = (float) Math.sqrt(dx * dx + dy * dy);
				float norm = Math.max(0.0f, Math.min(1.0f, 1.0f - dist / SHADOW_UV));
				float alpha = norm * norm * 0.65f;
				int a = Math.round(alpha * 255.0f);
				shadowImg.setPixel(x, y, (a << 24) | 0x00FFFFFF);
			}
		}
		DynamicTexture shadowTex = new DynamicTexture(() -> "mehrvisuals_shadow", shadowImg);
		mc.getTextureManager().register(SHADOW_TEX, shadowTex);

		// 4. Hue bar (4x64)
		NativeImage hueImg = new NativeImage(4, TEX_SIZE, false);
		for (int y = 0; y < TEX_SIZE; y++) {
			float h = (float) y / (TEX_SIZE - 1);
			int rgb = 0xFF000000 | (Color.HSBtoRGB(h, 1.0f, 1.0f) & 0x00FFFFFF);
			for (int x = 0; x < 4; x++) {
				hueImg.setPixel(x, y, rgb);
			}
		}
		mc.getTextureManager().register(HUE_TEX, new DynamicTexture(() -> "mehrvisuals_hue", hueImg));

		// 5. SB square (64x64)
		sbTexture = new DynamicTexture(() -> "mehrvisuals_sb", TEX_SIZE, TEX_SIZE, false);
		mc.getTextureManager().register(SB_TEX, sbTexture);
	}

	public static void drawRoundedRect(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int color) {
		int baseAlpha = (color >>> 24) & 0xFF;
		if (width <= 0 || height <= 0 || baseAlpha == 0) {
			return;
		}
		ensureTextures();
		int r = Math.min(radius, Math.min(width, height) / 2);
		if (r <= 0) {
			g.fill(x, y, x + width, y + height, color);
			return;
		}
		drawNineSlice(g, ROUNDED_TEX, x, y, width, height, r, CORNER_UV, color);
	}

	public static void drawShadow(GuiGraphicsExtractor g, int x, int y, int width, int height, int spread, int color) {
		int baseAlpha = (color >>> 24) & 0xFF;
		if (width <= 0 || height <= 0 || baseAlpha == 0) {
			return;
		}
		ensureTextures();
		drawNineSlice(g, SHADOW_TEX, x - spread, y - spread, width + spread * 2, height + spread * 2,
			Math.min(spread + 4, Math.min(width, height) / 2), SHADOW_UV, color);
	}

	private static void drawNineSlice(GuiGraphicsExtractor g, Identifier tex, int x, int y, int w, int h, int r, int uvCorner, int color) {
		int midW = Math.max(0, w - r * 2);
		int midH = Math.max(0, h - r * 2);
		int uvMid = TEX_SIZE - uvCorner * 2;
		int uvRight = TEX_SIZE - uvCorner;

		// Top-left, Top-right, Bottom-left, Bottom-right
		g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y, 0, 0, r, r, uvCorner, uvCorner, TEX_SIZE, TEX_SIZE, color);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, x + w - r, y, uvRight, 0, r, r, uvCorner, uvCorner, TEX_SIZE, TEX_SIZE, color);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y + h - r, 0, uvRight, r, r, uvCorner, uvCorner, TEX_SIZE, TEX_SIZE, color);
		g.blit(RenderPipelines.GUI_TEXTURED, tex, x + w - r, y + h - r, uvRight, uvRight, r, r, uvCorner, uvCorner, TEX_SIZE, TEX_SIZE, color);

		// Top & bottom edges
		if (midW > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x + r, y, uvCorner, 0, midW, r, uvMid, uvCorner, TEX_SIZE, TEX_SIZE, color);
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x + r, y + h - r, uvCorner, uvRight, midW, r, uvMid, uvCorner, TEX_SIZE, TEX_SIZE, color);
		}
		// Left & right edges
		if (midH > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x, y + r, 0, uvCorner, r, midH, uvCorner, uvMid, TEX_SIZE, TEX_SIZE, color);
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x + w - r, y + r, uvRight, uvCorner, r, midH, uvCorner, uvMid, TEX_SIZE, TEX_SIZE, color);
		}
		// Center
		if (midW > 0 && midH > 0) {
			g.blit(RenderPipelines.GUI_TEXTURED, tex, x + r, y + r, uvCorner, uvCorner, midW, midH, uvMid, uvMid, TEX_SIZE, TEX_SIZE, color);
		}
	}

	public static void drawCircle(GuiGraphicsExtractor g, float cx, float cy, float radius, int color) {
		int baseAlpha = (color >>> 24) & 0xFF;
		if (radius <= 0.1f || baseAlpha == 0) {
			return;
		}
		ensureTextures();
		int size = Math.max(2, Math.round(radius * 2.0f * (TEX_SIZE / 56.0f)));
		int x = Math.round(cx - size / 2.0f);
		int y = Math.round(cy - size / 2.0f);
		g.blit(RenderPipelines.GUI_TEXTURED, CIRCLE_TEX, x, y, 0, 0, size, size, TEX_SIZE, TEX_SIZE, color);
	}

	public static void drawColorSbSquare(GuiGraphicsExtractor g, int x, int y, int w, int h, float hue, float alpha) {
		ensureTextures();
		if (Math.abs(hue - cachedHue) > 0.002f && sbTexture.getPixels() != null) {
			cachedHue = hue;
			NativeImage img = sbTexture.getPixels();
			for (int py = 0; py < TEX_SIZE; py++) {
				float bri = 1.0f - (float) py / (TEX_SIZE - 1);
				for (int px = 0; px < TEX_SIZE; px++) {
					float sat = (float) px / (TEX_SIZE - 1);
					int rgb = 0xFF000000 | (Color.HSBtoRGB(hue, sat, bri) & 0x00FFFFFF);
					img.setPixel(px, py, rgb);
				}
			}
			sbTexture.upload();
		}
		int tint = ColorUtil.withAlpha(0xFFFFFFFF, alpha);
		g.blit(RenderPipelines.GUI_TEXTURED, SB_TEX, x, y, 0, 0, w, h, TEX_SIZE, TEX_SIZE, tint);
	}

	public static void drawHueBar(GuiGraphicsExtractor g, int x, int y, int w, int h, float alpha) {
		ensureTextures();
		int tint = ColorUtil.withAlpha(0xFFFFFFFF, alpha);
		g.blit(RenderPipelines.GUI_TEXTURED, HUE_TEX, x, y, 0, 0, w, h, 4, TEX_SIZE, 4, TEX_SIZE, tint);
	}

	public static void drawHorizontalGradient(GuiGraphicsExtractor g, int x, int y, int width, int height, int leftColor, int rightColor) {
		if (width <= 0 || height <= 0) {
			return;
		}
		int steps = Math.max(1, Math.min(width, 20));
		float stepW = (float) width / steps;
		for (int i = 0; i < steps; i++) {
			int x1 = x + Math.round(i * stepW);
			int x2 = x + Math.round((i + 1) * stepW);
			float t = steps == 1 ? 0.0f : (float) i / (steps - 1);
			g.fill(x1, y, x2, y + height, ColorUtil.lerpColor(leftColor, rightColor, t));
		}
	}

	public static boolean isHovered(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
	}
}

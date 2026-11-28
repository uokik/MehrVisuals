package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.CanvasRenderer;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.gui.render.Icons;
import com.mehrvisuals.gui.render.LiquidGlassRenderer;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mehrvisuals.module.impl.ClickGuiModule;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;

public final class CoordinatesHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "coords_hud_canvas");
	private static final int MAX_W = 210;
	private static final int PILL_H = 19;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static int lastX = Integer.MIN_VALUE;
	private static int lastY = Integer.MIN_VALUE;
	private static int lastZ = Integer.MIN_VALUE;
	private static boolean lastMerged = false;
	private static int cachedW = 128;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private CoordinatesHudRenderer() {
	}

	private static void ensureInit() {
		if (image != null) {
			return;
		}
		int pw = (MAX_W + PAD * 2) * SCALE;
		int ph = (PILL_H + PAD * 2) * SCALE;
		image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		abgrBuffer = new int[pw * ph];
		texture = new DynamicTexture(() -> "mehrvisuals_coordshud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = CoordinatesHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.CoordinatesModule mod = MehrVisualsClient.getModuleManager().getCoordinatesModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		boolean active = mod.isEnabled() && mc.player != null;
		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || mc.player == null) {
			return null;
		}

		ensureInit();

		int bx = mc.player.getBlockX();
		int by = mc.player.getBlockY();
		int bz = mc.player.getBlockZ();

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], cachedW * scale, PILL_H * scale, PILL_H * 0.5f * scale
		);

		return new HudGlassComposer.PreparedHud(1, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			if (bx != lastX || by != lastY || bz != lastZ || merged != lastMerged) {
				lastX = bx;
				lastY = by;
				lastZ = bz;
				lastMerged = merged;
				redrawTexture(bx, by, bz, merged);
			}
			int[] b = getScreenBounds(gfx.guiWidth(), gfx.guiHeight());
			gfx.pose().pushMatrix();
			gfx.pose().translate(b[0] + offX, b[1] + offY);
			gfx.pose().scale(scale, scale);

			int tint = ColorUtil.withAlpha(0xFFFFFFFF, hudAlpha);
			GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			((GuiGraphicsExtractorAccessor) gfx).invokeInnerBlit(
				RenderPipelines.GUI_TEXTURED, texture.getTextureView(), sampler,
				-PAD, -PAD, MAX_W + PAD, PILL_H + PAD,
				0.0f, 1.0f, 0.0f, 1.0f, tint
			);
			gfx.pose().popMatrix();
		});
	}

	private static void redrawTexture(int bx, int by, int bz, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

		Font labelFont = fontReg.deriveFont(7.2f);
		Font valFont = fontBold.deriveFont(7.4f);

		String sxVal = Integer.toString(bx);
		String syVal = Integer.toString(by);
		String szVal = Integer.toString(bz);

		float gapAxis = 3.0f;
		float gapGroup = 8.0f;

		float wX = CanvasRenderer.textWidth(g, labelFont, "x");
		float wXv = CanvasRenderer.textWidth(g, valFont, sxVal);
		float wY = CanvasRenderer.textWidth(g, labelFont, "y");
		float wYv = CanvasRenderer.textWidth(g, valFont, syVal);
		float wZ = CanvasRenderer.textWidth(g, labelFont, "z");
		float wZv = CanvasRenderer.textWidth(g, valFont, szVal);

		float textTotalW = wX + gapAxis + wXv + gapGroup + wY + gapAxis + wYv + gapGroup + wZ + gapAxis + wZv;
		int leftStart = 21;
		int w = Math.max(84, Math.min(MAX_W, Math.round(leftStart + textTotalW + 10.0f)));
		cachedW = w;

		// Soft ambient pill shadow + clear glass interior (skipped when melted into a merged cluster)
		if (!merged) {
			for (int i = 3; i >= 1; i--) {
				CanvasRenderer.fillRoundRect(g, -i * 0.8f, -i * 0.3f + 1.0f, w + i * 1.6f, PILL_H + i * 1.6f,
					(PILL_H + i * 1.6f) * 0.5f, ColorUtil.setAlpha(0x000000, (4 - i) * 4));
			}
			g.setComposite(AlphaComposite.Clear);
			g.fill(CanvasRenderer.roundClip(0, 0, w, PILL_H, PILL_H * 0.5f));
			g.setComposite(AlphaComposite.SrcOver);

			CanvasRenderer.drawLiquidGlass(g, 0, 0, w, PILL_H, PILL_H * 0.5f, false, 1.0f);
		}

		// Navigation arrow icon
		Icons.drawCompassArrow(g, 12.0f, PILL_H * 0.5f, 3.6f, 0xF0FFFFFF);

		// Draw x <val>  y <val>  z <val>
		float curX = leftStart;
		CanvasRenderer.drawTextVerticallyCentered(g, labelFont, "x", curX, 0, PILL_H, 0xB8FFFFFF);
		curX += wX + gapAxis;
		CanvasRenderer.drawTextVerticallyCentered(g, valFont, sxVal, curX, 0, PILL_H, 0xFFFFFFFF);
		curX += wXv + gapGroup;

		CanvasRenderer.drawTextVerticallyCentered(g, labelFont, "y", curX, 0, PILL_H, 0xB8FFFFFF);
		curX += wY + gapAxis;
		CanvasRenderer.drawTextVerticallyCentered(g, valFont, syVal, curX, 0, PILL_H, 0xFFFFFFFF);
		curX += wYv + gapGroup;

		CanvasRenderer.drawTextVerticallyCentered(g, labelFont, "z", curX, 0, PILL_H, 0xB8FFFFFF);
		curX += wZ + gapAxis;
		CanvasRenderer.drawTextVerticallyCentered(g, valFont, szVal, curX, 0, PILL_H, 0xFFFFFFFF);

		g.dispose();

		NativeImage ni = texture.getPixels();
		if (ni != null) {
			int len = pixels.length;
			for (int i = 0; i < len; i++) {
				int argb = pixels[i];
				abgrBuffer[i] = (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >>> 16) & 0xFF);
			}
			var buf = ni.getPixelBytes();
			buf.rewind();
			buf.asIntBuffer().put(abgrBuffer, 0, len);
			texture.upload();
		}
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.CoordinatesModule mod = MehrVisualsClient.getModuleManager().getCoordinatesModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(PILL_H * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.CoordinatesModule mod = MehrVisualsClient.getModuleManager().getCoordinatesModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.CoordinatesModule mod = MehrVisualsClient.getModuleManager().getCoordinatesModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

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
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public final class WatermarkHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "watermark_hud_canvas");
	private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
	private static final int MAX_W = 360;
	private static final int PILL_H = 20;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static String lastSignature = "";
	private static boolean lastMerged = false;
	private static int cachedW = 140;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private WatermarkHudRenderer() {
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
		texture = new DynamicTexture(() -> "mehrvisuals_watermarkhud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = WatermarkHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.WatermarkModule mod = MehrVisualsClient.getModuleManager().getWatermarkModule();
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

		boolean showFps = mod.showFps.getValue();
		boolean showServer = mod.showServer.getValue();
		boolean showTime = mod.showTime.getValue();

		String fpsText = showFps ? (mc.getFps() + " FPS") : "";
		String serverText = "";
		if (showServer) {
			ServerData server = mc.getCurrentServer();
			serverText = (server != null && server.ip != null && !server.ip.isBlank()) ? server.ip : "Singleplayer";
		}
		String timeText = showTime ? LocalTime.now().format(TIME_FMT) : "";
		String sig = fpsText + "|" + serverText + "|" + timeText;

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], cachedW * scale, PILL_H * scale, PILL_H * 0.5f * scale
		);

		final String srv = serverText;
		return new HudGlassComposer.PreparedHud(2, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			if (!sig.equals(lastSignature) || merged != lastMerged) {
				lastSignature = sig;
				lastMerged = merged;
				redrawTexture(fpsText, srv, timeText, merged);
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

	private static void redrawTexture(String fpsText, String serverText, String timeText, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

		Font brandFont = fontBold.deriveFont(7.6f);
		Font infoFont = fontReg.deriveFont(7.2f);

		String brand = "MehrVisuals";
		float brandW = CanvasRenderer.textWidth(g, brandFont, brand);
		float fpsW = fpsText.isEmpty() ? 0 : CanvasRenderer.textWidth(g, infoFont, fpsText);
		float srvW = serverText.isEmpty() ? 0 : CanvasRenderer.textWidth(g, infoFont, serverText);
		float timeW = timeText.isEmpty() ? 0 : CanvasRenderer.textWidth(g, infoFont, timeText);

		float totalW = 10.0f + 9.0f + 5.0f + brandW; // pad + logo + gap + brand
		if (!fpsText.isEmpty()) totalW += 13.0f + 10.0f + fpsW;
		if (!serverText.isEmpty()) totalW += 13.0f + 10.0f + srvW;
		if (!timeText.isEmpty()) totalW += 13.0f + 10.0f + timeW;
		totalW += 10.0f;

		int w = Math.max(82, Math.min(MAX_W, Math.round(totalW)));
		cachedW = w;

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

		// Minimalist MV geometric monogram logo + brand text
		float curX = 10.0f;
		Icons.drawBrandLogo(g, curX + 4.5f, PILL_H * 0.5f, 8.2f, 0xFFFFFFFF);
		curX += 14.0f;
		CanvasRenderer.drawTextVerticallyCentered(g, brandFont, brand, curX, 0, PILL_H, 0xFFFFFFFF);
		curX += brandW;

		if (!fpsText.isEmpty()) {
			curX = drawDivider(g, curX);
			Icons.drawMonitor(g, curX + 3.8f, PILL_H * 0.5f, 3.2f, 0xE2FFFFFF);
			curX += 10.0f;
			CanvasRenderer.drawTextVerticallyCentered(g, infoFont, fpsText, curX, 0, PILL_H, 0xFFF2F4F8);
			curX += fpsW;
		}
		if (!serverText.isEmpty()) {
			curX = drawDivider(g, curX);
			Icons.drawGlobe(g, curX + 3.6f, PILL_H * 0.5f, 3.2f, 0xE2FFFFFF);
			curX += 10.0f;
			CanvasRenderer.drawTextVerticallyCentered(g, infoFont, serverText, curX, 0, PILL_H, 0xFFF2F4F8);
			curX += srvW;
		}
		if (!timeText.isEmpty()) {
			curX = drawDivider(g, curX);
			Icons.drawClock(g, curX + 3.6f, PILL_H * 0.5f, 3.2f, 0xE2FFFFFF);
			curX += 10.0f;
			CanvasRenderer.drawTextVerticallyCentered(g, infoFont, timeText, curX, 0, PILL_H, 0xFFF2F4F8);
		}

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

	private static float drawDivider(Graphics2D g, float x) {
		g.setColor(CanvasRenderer.color(0x36FFFFFF));
		g.fill(new Rectangle2D.Float(x + 6.0f, 5.5f, 0.75f, PILL_H - 11.0f));
		return x + 13.0f;
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.WatermarkModule mod = MehrVisualsClient.getModuleManager().getWatermarkModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(PILL_H * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.WatermarkModule mod = MehrVisualsClient.getModuleManager().getWatermarkModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.WatermarkModule mod = MehrVisualsClient.getModuleManager().getWatermarkModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

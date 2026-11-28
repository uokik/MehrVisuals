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
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;

public final class CompassHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "compass_hud_canvas");
	private static final int MAX_W = 246;
	private static final int PILL_H = 20;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static float smoothYaw = 0.0f;
	private static boolean yawInit = false;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();
	private static int cachedW = 164;

	private CompassHudRenderer() {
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
		texture = new DynamicTexture(() -> "mehrvisuals_compasshud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = CompassHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.CompassModule mod = MehrVisualsClient.getModuleManager().getCompassModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		boolean active = mod.isEnabled() && mc.player != null;
		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || mc.player == null) {
			yawInit = false;
			return null;
		}

		ensureInit();

		float rawBearing = (((mc.player.getYRot() + 180.0f) % 360.0f) + 360.0f) % 360.0f;
		if (!yawInit) {
			smoothYaw = rawBearing;
			yawInit = true;
		} else {
			float delta = ((rawBearing - smoothYaw + 540.0f) % 360.0f) - 180.0f;
			smoothYaw = ((smoothYaw + delta * (1.0f - (float) Math.exp(-26.0f * dt))) % 360.0f + 360.0f) % 360.0f;
		}

		int w = Math.max(120, Math.min(MAX_W, (int) Math.round(mod.width.getValue())));
		cachedW = w;
		boolean showDeg = mod.showDegrees.getValue();
		boolean intercardinal = "Intercardinal".equals(mod.markers.getValue());

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], cachedW * scale, PILL_H * scale, PILL_H * 0.5f * scale
		);

		final float bearingSnapshot = smoothYaw;
		return new HudGlassComposer.PreparedHud(5, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			redrawTexture(w, bearingSnapshot, showDeg, intercardinal, merged);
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

	private static void redrawTexture(int w, float bearing, boolean showDeg, boolean intercardinal, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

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

		float sideW = showDeg ? 33.0f : 10.0f;
		float tapeLeft = sideW;
		float tapeRight = w - sideW;
		float tapeCx = w * 0.5f;
		float halfSpan = Math.max(20.0f, (tapeRight - tapeLeft) * 0.5f);
		float pxPerDeg = 1.05f;

		if (showDeg) {
			Icons.drawCompassArrow(g, sideW * 0.5f - 1.0f, PILL_H * 0.5f, 3.2f, 0xDCFFFFFF);
			g.setColor(CanvasRenderer.color(0x34FFFFFF));
			g.fill(new RoundRectangle2D.Float(tapeLeft - 2.5f, 5.0f, 0.75f, PILL_H - 10.0f, 0.5f, 0.5f));
		}

		Shape prevClip = g.getClip();
		g.clip(new RoundRectangle2D.Float(tapeLeft, 2.0f, tapeRight - tapeLeft, PILL_H - 4.0f, 8.0f, 8.0f));

		Font cardFont = fontBold.deriveFont(7.4f);
		Font subFont = fontReg.deriveFont(6.3f);

		// Render rolling degree ruler every 15 degrees
		int baseStep = ((int) Math.floor(bearing / 15.0f)) * 15;
		for (int d = baseStep - 120; d <= baseStep + 120; d += 15) {
			float diff = d - bearing;
			float x = tapeCx + diff * pxPerDeg;
			if (x < tapeLeft - 14.0f || x > tapeRight + 14.0f) {
				continue;
			}
			float normDist = Math.abs(x - tapeCx) / Math.max(1.0f, halfSpan);
			float edgeAlpha = Math.max(0.0f, 1.0f - (float) Math.pow(normDist, 2.0));
			if (edgeAlpha <= 0.04f) continue;

			int deg = ((d % 360) + 360) % 360;
			String label = compassLabel(deg, intercardinal);
			if (label != null) {
				boolean major = (deg % 90 == 0);
				int col;
				if (deg == 0) {
					col = ColorUtil.withAlpha(0xFFFF6961, edgeAlpha); // Crisp Apple coral for North
				} else if (major) {
					col = ColorUtil.withAlpha(0xFFFFFFFF, edgeAlpha);
				} else {
					col = ColorUtil.withAlpha(0xFFC8D2E0, edgeAlpha * 0.88f);
				}
				Font f = major ? cardFont : subFont;
				float tw = CanvasRenderer.textWidth(g, f, label);
				CanvasRenderer.drawTextVerticallyCentered(g, f, label, x - tw * 0.5f, 1.5f, PILL_H - 2.0f, col);
				g.setColor(CanvasRenderer.color(ColorUtil.withAlpha(0x66FFFFFF, edgeAlpha)));
				g.setStroke(new BasicStroke(0.7f));
				g.draw(new Line2D.Float(x, 2.5f, x, 4.4f));
			} else {
				boolean mid = (deg % 45 == 0);
				g.setColor(CanvasRenderer.color(ColorUtil.withAlpha(mid ? 0x8CFFFFFF : 0x48FFFFFF, edgeAlpha)));
				g.setStroke(new BasicStroke(0.65f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(new Line2D.Float(x, mid ? 6.0f : 8.0f, x, mid ? 13.5f : 12.0f));
			}
		}

		// Sleek center bearing pointer triangle at top of tape
		GeneralPath ptr = new GeneralPath();
		ptr.moveTo(tapeCx - 2.3f, 2.0f);
		ptr.lineTo(tapeCx + 2.3f, 2.0f);
		ptr.lineTo(tapeCx, 5.2f);
		ptr.closePath();
		g.setColor(new Color(255, 255, 255, 235));
		g.fill(ptr);

		g.setClip(prevClip);

		if (showDeg) {
			g.setColor(CanvasRenderer.color(0x34FFFFFF));
			g.fill(new RoundRectangle2D.Float(tapeRight + 1.8f, 5.0f, 0.75f, PILL_H - 10.0f, 0.5f, 0.5f));
			int degInt = Math.round(bearing) % 360;
			CanvasRenderer.drawTextCentered(g, fontBold.deriveFont(6.9f), degInt + "\u00B0",
				tapeRight + 3.0f, 0.0f, sideW - 5.0f, PILL_H, 0xFFF2F6FC);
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

	private static String compassLabel(int deg, boolean intercardinal) {
		return switch (deg) {
			case 0 -> "N";
			case 90 -> "E";
			case 180 -> "S";
			case 270 -> "W";
			case 45 -> intercardinal ? "NE" : null;
			case 135 -> intercardinal ? "SE" : null;
			case 225 -> intercardinal ? "SW" : null;
			case 315 -> intercardinal ? "NW" : null;
			default -> null;
		};
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.CompassModule mod = MehrVisualsClient.getModuleManager().getCompassModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(PILL_H * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.CompassModule mod = MehrVisualsClient.getModuleManager().getCompassModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.CompassModule mod = MehrVisualsClient.getModuleManager().getCompassModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

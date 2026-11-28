package com.mehrvisuals.gui.render;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;

public final class CanvasRenderer {
	private final Identifier canvasId;
	private final int logicalW;
	private final int logicalH;
	private final int scale;
	private final BufferedImage image;
	private final int[] pixels;
	private final int[] abgrBuffer;
	private final DynamicTexture texture;
	private boolean hasUploaded;

	private Font fontRegular;
	private Font fontBold;

	public CanvasRenderer(int logicalW, int logicalH, int scale) {
		this("clickgui_canvas", logicalW, logicalH, scale);
	}

	public CanvasRenderer(String texturePath, int logicalW, int logicalH, int scale) {
		this.canvasId = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, texturePath);
		this.logicalW = logicalW;
		this.logicalH = logicalH;
		this.scale = scale;
		int pw = logicalW * scale;
		int ph = logicalH * scale;
		this.image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		this.pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		this.abgrBuffer = new int[pw * ph];
		this.texture = new DynamicTexture(() -> "mehrvisuals_" + texturePath, pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(this.canvasId, this.texture);
		loadFonts();
	}

	private void loadFonts() {
		fontRegular = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private Font loadTtf(String resourcePath, Font fallback) {
		try (InputStream is = CanvasRenderer.class.getResourceAsStream(resourcePath)) {
			if (is != null) {
				return Font.createFont(Font.TRUETYPE_FONT, is);
			}
		} catch (Exception e) {
			MehrVisualsClient.LOGGER.warn("Failed to load font {}", resourcePath, e);
		}
		return fallback;
	}

	public Font regular(float size) {
		return fontRegular.deriveFont(size);
	}

	public Font bold(float size) {
		return fontBold.deriveFont(size);
	}

	public Graphics2D beginFrame() {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(scale, scale);

		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		return g;
	}

	public void upload(Graphics2D g) {
		g.dispose();
		NativeImage nativeImg = texture.getPixels();
		if (nativeImg != null) {
			int len = pixels.length;
			for (int i = 0; i < len; i++) {
				int argb = pixels[i];
				abgrBuffer[i] = (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >>> 16) & 0xFF);
			}
			var buf = nativeImg.getPixelBytes();
			buf.rewind();
			buf.asIntBuffer().put(abgrBuffer, 0, len);
			texture.upload();
			hasUploaded = true;
		}
	}

	public void blitCached(GuiGraphicsExtractor mcGraphics, int x, int y, float alpha) {
		if (!hasUploaded) {
			return;
		}
		int tint = ColorUtil.withAlpha(0xFFFFFFFF, alpha);
		GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		((GuiGraphicsExtractorAccessor) mcGraphics).invokeInnerBlit(
			RenderPipelines.GUI_TEXTURED, texture.getTextureView(), sampler,
			x, y, x + logicalW, y + logicalH,
			0.0f, 1.0f, 0.0f, 1.0f, tint
		);
	}

	public static Color color(int argb) {
		return new Color(argb, true);
	}

	public static void fillRoundRect(Graphics2D g, float x, float y, float w, float h, float r, int argb) {
		g.setColor(color(argb));
		g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2.0f, r * 2.0f));
	}

	public static void strokeRoundRect(Graphics2D g, float x, float y, float w, float h, float r, float stroke, int argb) {
		g.setColor(color(argb));
		g.setStroke(new BasicStroke(stroke));
		g.draw(new RoundRectangle2D.Float(x + stroke / 2.0f, y + stroke / 2.0f, w - stroke, h - stroke, r * 2.0f, r * 2.0f));
	}

	public static void fillRoundGradient(Graphics2D g, float x, float y, float w, float h, float r, int leftArgb, int rightArgb) {
		g.setPaint(new GradientPaint(x, y, color(leftArgb), x + w, y, color(rightArgb)));
		g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2.0f, r * 2.0f));
	}

	public static void fillCircle(Graphics2D g, float cx, float cy, float r, int argb) {
		g.setColor(color(argb));
		g.fill(new Ellipse2D.Float(cx - r, cy - r, r * 2.0f, r * 2.0f));
	}

	public static void drawTextVerticallyCentered(Graphics2D g, Font font, String text, float x, float boxY, float boxH, int argb) {
		g.setFont(font);
		g.setColor(color(argb));
		FontMetrics fm = g.getFontMetrics();
		float baseline = boxY + (boxH + fm.getAscent() - fm.getDescent()) / 2.0f - 0.5f;
		g.drawString(text, x, baseline);
	}

	public static void drawTextCentered(Graphics2D g, Font font, String text, float boxX, float boxY, float boxW, float boxH, int argb) {
		g.setFont(font);
		g.setColor(color(argb));
		FontMetrics fm = g.getFontMetrics();
		float tx = boxX + (boxW - fm.stringWidth(text)) / 2.0f;
		float baseline = boxY + (boxH + fm.getAscent() - fm.getDescent()) / 2.0f - 0.5f;
		g.drawString(text, tx, baseline);
	}

	public static float textWidth(Graphics2D g, Font font, String text) {
		return g.getFontMetrics(font).stringWidth(text);
	}

	public static String trimText(Graphics2D g, Font font, String text, float maxWidth) {
		FontMetrics fm = g.getFontMetrics(font);
		if (fm.stringWidth(text) <= maxWidth) {
			return text;
		}
		String ellipsis = "...";
		float target = Math.max(0.0f, maxWidth - fm.stringWidth(ellipsis));
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (fm.stringWidth(sb.toString() + c) > target) {
				break;
			}
			sb.append(c);
		}
		return sb + ellipsis;
	}

	public static Shape roundClip(float x, float y, float w, float h, float r) {
		return new RoundRectangle2D.Float(x, y, w, h, r * 2.0f, r * 2.0f);
	}

	public static void drawLiquidGlass(Graphics2D g, float x, float y, float w, float h, float r, boolean highlighted) {
		drawLiquidGlass(g, x, y, w, h, r, highlighted, 1.0f);
	}

	/**
	 * Specular glass card overlay with configurable Fresnel outline alpha (0 when fused into a merged cluster).
	 */
	public static void drawLiquidGlass(Graphics2D g, float x, float y, float w, float h, float r, boolean highlighted, float borderAlpha) {
		if (borderAlpha <= 0.02f) {
			return;
		}
		Shape prevClip = g.getClip();
		g.clip(roundClip(x, y, w, h, r));

		g.setColor(color(ColorUtil.withAlpha(highlighted ? 0x24FFFFFF : 0x16FFFFFF, borderAlpha)));
		g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2.0f, r * 2.0f));

		g.setPaint(new GradientPaint(x, y, new Color(255, 255, 255, Math.round((highlighted ? 36 : 22) * borderAlpha)),
			x, y + h * 0.40f, new Color(255, 255, 255, 0)));
		g.fill(new RoundRectangle2D.Float(x, y, w, h * 0.45f, r * 2.0f, r * 2.0f));

		g.setClip(prevClip);

		// Diagonal Fresnel rim
		g.setPaint(new GradientPaint(x, y, new Color(255, 255, 255, Math.round((highlighted ? 130 : 85) * borderAlpha)),
			x + w * 0.55f, y + h * 0.55f, new Color(255, 255, 255, Math.round(24 * borderAlpha))));
		g.setStroke(new BasicStroke(0.85f));
		g.draw(new RoundRectangle2D.Float(x + 0.4f, y + 0.4f, w - 0.8f, h - 0.8f, r * 2.0f, r * 2.0f));
	}
}

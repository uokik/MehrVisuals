package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

public final class VisualTextures {
	public static final Identifier GLOW_ORB = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_glow_orb");
	public static final Identifier RIBBON = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_ribbon");
	public static final Identifier JUMP_RIPPLE = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_jump_ripple");
	public static final Identifier JUMP_HEX = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_jump_hex");
	public static final Identifier JUMP_RUNES = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_jump_runes");
	public static final Identifier JUMP_STAR = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_jump_star");
	public static final Identifier HIT_BUBBLE = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_hit_bubble");
	public static final Identifier HIT_FLARE = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_hit_flare");
	public static final Identifier PARTICLE_STAR = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_particle_star");
	public static final Identifier PARTICLE_HEART = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_particle_heart");
	public static final Identifier PARTICLE_SNOWFLAKE = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_particle_snowflake");
	public static final Identifier PARTICLE_SPARK = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_particle_spark");
	public static final int DASH_COUNT = 10;
	public static final Identifier[] DASH_CUBICS = new Identifier[DASH_COUNT];

	static {
		for (int i = 0; i < DASH_COUNT; i++) {
			DASH_CUBICS[i] = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "vfx_dash_" + i);
		}
	}

	private static boolean initialized = false;

	private VisualTextures() {
	}

	public static void ensureLoaded() {
		if (initialized) {
			return;
		}
		initialized = true;
		register(GLOW_ORB, bakeGlowOrb(64));
		register(RIBBON, bakeRibbon(64));
		register(JUMP_RIPPLE, bakeJumpRipple(256));
		register(JUMP_HEX, bakeJumpHex(256));
		register(JUMP_RUNES, bakeJumpRunes(256));
		register(JUMP_STAR, bakeJumpStar(256));
		register(HIT_BUBBLE, bakeHitBubble(128));
		register(HIT_FLARE, bakeHitFlare(256));
		register(PARTICLE_STAR, bakeParticleStar(128));
		register(PARTICLE_HEART, bakeParticleHeart(128));
		register(PARTICLE_SNOWFLAKE, bakeParticleSnowflake(128));
		register(PARTICLE_SPARK, bakeParticleSpark(128));
		for (int i = 0; i < DASH_COUNT; i++) {
			register(DASH_CUBICS[i], bakeDashCubic(64, i));
		}
	}

	private static BufferedImage bakeDashCubic(int s, int variant) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		float pad = s * 0.18f;
		float size = s - pad * 2.0f;

		// Soft outer glow behind cube
		for (int i = 3; i >= 1; i--) {
			g.setColor(new Color(255, 255, 255, 38));
			g.setStroke(new BasicStroke(2.5f + i * 3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new java.awt.geom.RoundRectangle2D.Float(pad, pad, size, size, 6, 6));
		}

		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

		switch (variant % 5) {
			case 0 -> { // Glowing hollow cube + inner core
				g.draw(new java.awt.geom.RoundRectangle2D.Float(pad, pad, size, size, 6, 6));
				float in = size * 0.42f;
				g.fill(new java.awt.geom.RoundRectangle2D.Float(c - in / 2, c - in / 2, in, in, 3, 3));
			}
			case 1 -> { // Double nested square
				g.draw(new java.awt.geom.RoundRectangle2D.Float(pad, pad, size, size, 5, 5));
				float in = size * 0.54f;
				g.setColor(new Color(255, 255, 255, 190));
				g.draw(new java.awt.geom.RoundRectangle2D.Float(c - in / 2, c - in / 2, in, in, 3, 3));
			}
			case 2 -> { // Corner brackets
				float b = size * 0.34f;
				float x1 = pad, y1 = pad, x2 = pad + size, y2 = pad + size;
				g.draw(new Line2D.Float(x1, y1 + b, x1, y1)); g.draw(new Line2D.Float(x1, y1, x1 + b, y1));
				g.draw(new Line2D.Float(x2 - b, y1, x2, y1)); g.draw(new Line2D.Float(x2, y1, x2, y1 + b));
				g.draw(new Line2D.Float(x1, y2 - b, x1, y2)); g.draw(new Line2D.Float(x1, y2, x1 + b, y2));
				g.draw(new Line2D.Float(x2 - b, y2, x2, y2)); g.draw(new Line2D.Float(x2, y2 - b, x2, y2));
			}
			case 3 -> { // Cube + inner rotated diamond
				g.draw(new java.awt.geom.RoundRectangle2D.Float(pad, pad, size, size, 5, 5));
				g.draw(polygon(c, c, size * 0.34f, 4));
			}
			default -> { // Cube + X cross
				g.draw(new java.awt.geom.RoundRectangle2D.Float(pad, pad, size, size, 6, 6));
				float r = size * 0.28f;
				g.draw(new Line2D.Float(c - r, c - r, c + r, c + r));
				g.draw(new Line2D.Float(c + r, c - r, c - r, c + r));
			}
		}

		// Subtle rotation for odd variants
		if (variant >= 5) {
			BufferedImage rotImg = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
			Graphics2D rg = createG2(rotImg);
			rg.rotate(Math.toRadians(15.0 * (variant - 4)), c, c);
			rg.drawImage(img, 0, 0, null);
			rg.dispose();
			g.dispose();
			return rotImg;
		}
		g.dispose();
		return img;
	}

	private static void register(Identifier id, BufferedImage img) {
		int w = img.getWidth();
		int h = img.getHeight();
		int[] pixels = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
		DynamicTexture tex = new DynamicTexture(() -> id.getPath(), w, h, false);
		NativeImage ni = tex.getPixels();
		if (ni != null) {
			for (int y = 0; y < h; y++) {
				int row = y * w;
				for (int x = 0; x < w; x++) {
					ni.setPixel(x, y, pixels[row + x]);
				}
			}
			tex.upload();
		}
		Minecraft.getInstance().getTextureManager().register(id, tex);
	}

	private static Graphics2D createG2(BufferedImage img) {
		Graphics2D g = img.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, img.getWidth(), img.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		return g;
	}

	private static BufferedImage bakeGlowOrb(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		g.setPaint(new RadialGradientPaint(c, c, c,
			new float[]{0.0f, 0.25f, 0.6f, 1.0f},
			new Color[]{
				new Color(255, 255, 255, 255),
				new Color(255, 255, 255, 210),
				new Color(255, 255, 255, 70),
				new Color(255, 255, 255, 0)
			}));
		g.fillOval(0, 0, s, s);
		g.dispose();
		return img;
	}

	private static BufferedImage bakeRibbon(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		int[] px = ((DataBufferInt) img.getRaster().getDataBuffer()).getData();
		for (int y = 0; y < s; y++) {
			float v = Math.abs((y + 0.5f) / s - 0.5f) * 2.0f; // 0 at center, 1 at edges
			float alpha = (float) Math.pow(Math.max(0.0f, 1.0f - v), 1.8);
			int a = Math.round(alpha * 255.0f);
			int argb = (a << 24) | 0x00FFFFFF;
			int row = y * s;
			for (int x = 0; x < s; x++) {
				px[row + x] = argb;
			}
		}
		return img;
	}

	private static BufferedImage bakeJumpRipple(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		float rOuter = s * 0.44f;

		// Soft radial glow band
		g.setPaint(new RadialGradientPaint(c, c, s * 0.48f,
			new float[]{0.0f, 0.58f, 0.85f, 0.93f, 1.0f},
			new Color[]{
				new Color(255, 255, 255, 0),
				new Color(255, 255, 255, 18),
				new Color(255, 255, 255, 130),
				new Color(255, 255, 255, 210),
				new Color(255, 255, 255, 0)
			}));
		g.fillOval(0, 0, s, s);

		// Crisp bright outer ring + subtle inner ring
		g.setColor(new Color(255, 255, 255, 255));
		g.setStroke(new BasicStroke(4.5f));
		g.draw(new Ellipse2D.Float(c - rOuter, c - rOuter, rOuter * 2, rOuter * 2));

		float rInner = s * 0.28f;
		g.setColor(new Color(255, 255, 255, 140));
		g.setStroke(new BasicStroke(2.5f));
		g.draw(new Ellipse2D.Float(c - rInner, c - rInner, rInner * 2, rInner * 2));
		g.dispose();
		return img;
	}

	private static BufferedImage bakeJumpHex(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		GeneralPath outer = polygon(c, c, s * 0.43f, 6);
		GeneralPath inner = polygon(c, c, s * 0.30f, 6);

		for (int i = 3; i >= 1; i--) {
			g.setColor(new Color(255, 255, 255, 45));
			g.setStroke(new BasicStroke(4.0f + i * 5.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(outer);
		}
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(4.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(outer);

		g.setColor(new Color(255, 255, 255, 165));
		g.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(inner);
		g.dispose();
		return img;
	}

	private static BufferedImage bakeJumpRunes(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		float r1 = s * 0.44f;
		float r2 = s * 0.35f;

		for (int i = 3; i >= 1; i--) {
			g.setColor(new Color(255, 255, 255, 38));
			g.setStroke(new BasicStroke(3.0f + i * 4.5f));
			g.draw(new Ellipse2D.Float(c - r1, c - r1, r1 * 2, r1 * 2));
		}
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(3.5f));
		g.draw(new Ellipse2D.Float(c - r1, c - r1, r1 * 2, r1 * 2));

		g.setColor(new Color(255, 255, 255, 190));
		g.setStroke(new BasicStroke(2.4f));
		g.draw(new Ellipse2D.Float(c - r2, c - r2, r2 * 2, r2 * 2));

		// Rune ticks around circumference
		for (int i = 0; i < 12; i++) {
			double a = (Math.PI * 2.0 * i) / 12.0;
			float x1 = c + (float) Math.cos(a) * (r2 + 3);
			float y1 = c + (float) Math.sin(a) * (r2 + 3);
			float x2 = c + (float) Math.cos(a) * (r1 - 3);
			float y2 = c + (float) Math.sin(a) * (r1 - 3);
			g.draw(new Line2D.Float(x1, y1, x2, y2));
		}
		g.setStroke(new BasicStroke(2.6f));
		g.draw(polygon(c, c, r2 * 0.92f, 4));
		g.dispose();
		return img;
	}

	private static BufferedImage bakeJumpStar(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		GeneralPath star = new GeneralPath();
		for (int i = 0; i < 10; i++) {
			double a = -Math.PI / 2.0 + (Math.PI * i) / 5.0;
			float rad = (i % 2 == 0) ? s * 0.44f : s * 0.21f;
			float px = c + (float) Math.cos(a) * rad;
			float py = c + (float) Math.sin(a) * rad;
			if (i == 0) star.moveTo(px, py);
			else star.lineTo(px, py);
		}
		star.closePath();

		for (int i = 3; i >= 1; i--) {
			g.setColor(new Color(255, 255, 255, 42));
			g.setStroke(new BasicStroke(3.5f + i * 5.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(star);
		}
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(4.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(star);
		g.dispose();
		return img;
	}

	private static BufferedImage bakeHitBubble(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		g.setPaint(new RadialGradientPaint(c, c, s * 0.48f,
			new float[]{0.0f, 0.55f, 0.86f, 0.94f, 1.0f},
			new Color[]{
				new Color(255, 255, 255, 20),
				new Color(255, 255, 255, 55),
				new Color(255, 255, 255, 210),
				new Color(255, 255, 255, 255),
				new Color(255, 255, 255, 0)
			}));
		g.fillOval(0, 0, s, s);
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(3.5f));
		float r = s * 0.43f;
		g.draw(new Ellipse2D.Float(c - r, c - r, r * 2, r * 2));
		g.dispose();
		return img;
	}

	private static BufferedImage bakeHitFlare(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;

		// Soft luminous radial core glow
		g.setPaint(new RadialGradientPaint(c, c, s * 0.44f,
			new float[]{0.0f, 0.18f, 0.48f, 1.0f},
			new Color[]{
				new Color(255, 255, 255, 240),
				new Color(255, 255, 255, 135),
				new Color(255, 255, 255, 32),
				new Color(255, 255, 255, 0)
			}));
		g.fillOval(0, 0, s, s);

		// Crisp outer orbital halo ring
		float ringR = s * 0.31f;
		g.setColor(new Color(255, 255, 255, 70));
		g.setStroke(new BasicStroke(6.5f));
		g.draw(new Ellipse2D.Float(c - ringR, c - ringR, ringR * 2, ringR * 2));
		g.setColor(new Color(255, 255, 255, 210));
		g.setStroke(new BasicStroke(2.4f));
		g.draw(new Ellipse2D.Float(c - ringR, c - ringR, ringR * 2, ringR * 2));

		// Secondary diagonal 4-point sparkle
		float diagR = s * 0.21f;
		float diagIn = s * 0.036f;
		GeneralPath diag = new GeneralPath();
		diag.moveTo(c + diagR * 0.707f, c - diagR * 0.707f);
		diag.quadTo(c, c - diagIn, c - diagR * 0.707f, c - diagR * 0.707f);
		diag.quadTo(c - diagIn, c, c - diagR * 0.707f, c + diagR * 0.707f);
		diag.quadTo(c, c + diagIn, c + diagR * 0.707f, c + diagR * 0.707f);
		diag.quadTo(c + diagIn, c, c + diagR * 0.707f, c - diagR * 0.707f);
		diag.closePath();
		g.setColor(new Color(255, 255, 255, 165));
		g.fill(diag);

		// Sleek main 4-point anime starburst flare
		float arm = s * 0.45f;
		float waist = s * 0.055f;
		GeneralPath star = new GeneralPath();
		star.moveTo(c, c - arm);
		star.quadTo(c + waist * 0.35f, c - waist * 0.35f, c + arm, c);
		star.quadTo(c + waist * 0.35f, c + waist * 0.35f, c, c + arm);
		star.quadTo(c - waist * 0.35f, c + waist * 0.35f, c - arm, c);
		star.quadTo(c - waist * 0.35f, c - waist * 0.35f, c, c - arm);
		star.closePath();

		g.setColor(new Color(255, 255, 255, 95));
		g.setStroke(new BasicStroke(7.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(star);
		g.setColor(Color.WHITE);
		g.fill(star);

		g.dispose();
		return img;
	}

	private static BufferedImage bakeParticleStar(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		GeneralPath star = new GeneralPath();
		for (int i = 0; i < 10; i++) {
			double a = -Math.PI / 2.0 + (Math.PI * i) / 5.0;
			float r = (i % 2 == 0) ? s * 0.42f : s * 0.18f;
			float x = c + (float) Math.cos(a) * r;
			float y = c + (float) Math.sin(a) * r;
			if (i == 0) star.moveTo(x, y);
			else star.lineTo(x, y);
		}
		star.closePath();
		g.setColor(new Color(255, 255, 255, 55));
		g.setStroke(new BasicStroke(8.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(star);
		g.setColor(Color.WHITE);
		g.fill(star);
		g.dispose();
		return img;
	}

	private static BufferedImage bakeParticleHeart(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		float w = s * 0.38f;
		GeneralPath h = new GeneralPath();
		h.moveTo(c, c + w * 0.85f);
		h.curveTo(c - w * 1.25f, c + w * 0.1f, c - w * 0.95f, c - w * 0.95f, c, c - w * 0.35f);
		h.curveTo(c + w * 0.95f, c - w * 0.95f, c + w * 1.25f, c + w * 0.1f, c, c + w * 0.85f);
		h.closePath();
		g.setColor(new Color(255, 255, 255, 55));
		g.setStroke(new BasicStroke(7.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(h);
		g.setColor(Color.WHITE);
		g.fill(h);
		g.dispose();
		return img;
	}

	private static BufferedImage bakeParticleSnowflake(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		float r = s * 0.40f;
		g.setColor(Color.WHITE);
		g.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 6; i++) {
			double a = (Math.PI / 3.0) * i;
			float ex = c + (float) Math.cos(a) * r;
			float ey = c + (float) Math.sin(a) * r;
			g.draw(new Line2D.Float(c, c, ex, ey));
			float bx = c + (float) Math.cos(a) * r * 0.58f;
			float by = c + (float) Math.sin(a) * r * 0.58f;
			for (int side = -1; side <= 1; side += 2) {
				double ba = a + side * 0.55;
				g.draw(new Line2D.Float(bx, by, bx + (float) Math.cos(ba) * r * 0.28f, by + (float) Math.sin(ba) * r * 0.28f));
			}
		}
		g.dispose();
		return img;
	}

	private static BufferedImage bakeParticleSpark(int s) {
		BufferedImage img = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = createG2(img);
		float c = s / 2.0f;
		GeneralPath spark = new GeneralPath();
		spark.moveTo(c, c - s * 0.44f);
		spark.quadTo(c, c, c + s * 0.44f, c);
		spark.quadTo(c, c, c, c + s * 0.44f);
		spark.quadTo(c, c, c - s * 0.44f, c);
		spark.quadTo(c, c, c, c - s * 0.44f);
		spark.closePath();
		g.setColor(new Color(255, 255, 255, 65));
		g.setStroke(new BasicStroke(6.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(spark);
		g.setColor(Color.WHITE);
		g.fill(spark);
		g.dispose();
		return img;
	}

	private static GeneralPath polygon(float cx, float cy, float r, int sides) {
		GeneralPath p = new GeneralPath();
		for (int i = 0; i < sides; i++) {
			double a = -Math.PI / 2.0 + (Math.PI * 2.0 * i) / sides;
			float x = cx + (float) Math.cos(a) * r;
			float y = cy + (float) Math.sin(a) * r;
			if (i == 0) p.moveTo(x, y);
			else p.lineTo(x, y);
		}
		p.closePath();
		return p;
	}
}

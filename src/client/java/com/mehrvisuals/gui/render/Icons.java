package com.mehrvisuals.gui.render;

import java.awt.BasicStroke;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;

public final class Icons {
	private Icons() {
	}

	private static void setStroke(Graphics2D g, float width, int argb) {
		g.setColor(CanvasRenderer.color(argb));
		g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
	}

	public static void drawGrid(Graphics2D g, float cx, float cy, float size, int argb) {
		setStroke(g, 1.15f, argb);
		float s = size * 0.42f;
		float gap = size * 0.12f;
		g.draw(new RoundRectangle2D.Float(cx - s - gap, cy - s - gap, s, s, 1.2f, 1.2f));
		g.draw(new RoundRectangle2D.Float(cx + gap, cy - s - gap, s, s, 1.2f, 1.2f));
		g.draw(new RoundRectangle2D.Float(cx - s - gap, cy + gap, s, s, 1.2f, 1.2f));
		g.draw(new RoundRectangle2D.Float(cx + gap, cy + gap, s, s, 1.2f, 1.2f));
	}

	public static void drawGlobe(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
		g.draw(new Ellipse2D.Float(cx - r * 0.48f, cy - r, r * 0.96f, r * 2));
		g.draw(new Line2D.Float(cx - r, cy, cx + r, cy));
	}

	public static void drawSwords(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		// Sword 1 (bottom-left to top-right)
		g.draw(new Line2D.Float(cx - r * 0.85f, cy + r * 0.85f, cx + r * 0.85f, cy - r * 0.85f));
		g.draw(new Line2D.Float(cx - r * 0.75f, cy + r * 0.25f, cx - r * 0.25f, cy + r * 0.75f));
		// Sword 2 (top-left to bottom-right)
		g.draw(new Line2D.Float(cx - r * 0.85f, cy - r * 0.85f, cx + r * 0.85f, cy + r * 0.85f));
		g.draw(new Line2D.Float(cx + r * 0.25f, cy + r * 0.75f, cx + r * 0.75f, cy + r * 0.25f));
	}

	public static void drawUser(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		g.draw(new Ellipse2D.Float(cx - r * 0.42f, cy - r * 0.88f, r * 0.84f, r * 0.84f));
		g.draw(new Arc2D.Float(cx - r * 0.85f, cy + r * 0.08f, r * 1.7f, r * 1.3f, 15, 150, Arc2D.OPEN));
	}

	public static void drawHud(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		g.draw(new RoundRectangle2D.Float(cx - r, cy - r * 0.78f, r * 2, r * 1.56f, 2.0f, 2.0f));
		g.draw(new Line2D.Float(cx - r * 0.55f, cy - r * 0.22f, cx + r * 0.1f, cy - r * 0.22f));
		g.draw(new Line2D.Float(cx - r * 0.55f, cy + r * 0.22f, cx + r * 0.55f, cy + r * 0.22f));
	}

	public static void drawSparkle(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.1f, argb);
		GeneralPath p = new GeneralPath();
		p.moveTo(cx, cy - r);
		p.quadTo(cx, cy, cx + r, cy);
		p.quadTo(cx, cy, cx, cy + r);
		p.quadTo(cx, cy, cx - r, cy);
		p.quadTo(cx, cy, cx, cy - r);
		p.closePath();
		g.draw(p);
	}

	public static void drawStar(Graphics2D g, float cx, float cy, float r, int argb, boolean filled) {
		GeneralPath star = new GeneralPath();
		for (int i = 0; i < 10; i++) {
			double angle = Math.PI / 2.0 + i * Math.PI / 5.0;
			float rad = (i % 2 == 0) ? r : r * 0.46f;
			float px = (float) (cx + Math.cos(angle) * rad);
			float py = (float) (cy - Math.sin(angle) * rad);
			if (i == 0) {
				star.moveTo(px, py);
			} else {
				star.lineTo(px, py);
			}
		}
		star.closePath();
		g.setColor(CanvasRenderer.color(argb));
		g.setStroke(new BasicStroke(0.95f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		if (filled) {
			g.fill(star);
		}
		g.draw(star);
	}

	public static void drawSearch(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		float cr = r * 0.68f;
		g.draw(new Ellipse2D.Float(cx - r * 0.85f, cy - r * 0.85f, cr * 2, cr * 2));
		g.draw(new Line2D.Float(cx + r * 0.15f, cy + r * 0.15f, cx + r * 0.85f, cy + r * 0.85f));
	}

	public static void drawClose(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.25f, argb);
		g.draw(new Line2D.Float(cx - r, cy - r, cx + r, cy + r));
		g.draw(new Line2D.Float(cx + r, cy - r, cx - r, cy + r));
	}

	public static void drawChevronRight(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		GeneralPath p = new GeneralPath();
		p.moveTo(cx - r * 0.35f, cy - r * 0.7f);
		p.lineTo(cx + r * 0.45f, cy);
		p.lineTo(cx - r * 0.35f, cy + r * 0.7f);
		g.draw(p);
	}

	public static void drawRipple(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.1f, argb);
		g.draw(new Ellipse2D.Float(cx - r * 0.45f, cy - r * 0.45f, r * 0.9f, r * 0.9f));
		g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0f, r * 2.0f));
	}

	public static void drawTrail(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		GeneralPath p = new GeneralPath();
		p.moveTo(cx - r, cy + r * 0.4f);
		p.quadTo(cx - r * 0.2f, cy - r * 0.8f, cx + r * 0.2f, cy + r * 0.2f);
		p.quadTo(cx + r * 0.6f, cy + r * 0.9f, cx + r, cy - r * 0.5f);
		g.draw(p);
	}

	public static void drawTarget(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.1f, argb);
		g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0f, r * 2.0f));
		g.draw(new Line2D.Float(cx - r * 1.25f, cy, cx - r * 0.45f, cy));
		g.draw(new Line2D.Float(cx + r * 0.45f, cy, cx + r * 1.25f, cy));
		g.draw(new Line2D.Float(cx, cy - r * 1.25f, cx, cy - r * 0.45f));
		g.draw(new Line2D.Float(cx, cy + r * 0.45f, cx, cy + r * 1.25f));
	}

	public static void drawDots(Graphics2D g, float cx, float cy, float r, int argb) {
		g.setColor(CanvasRenderer.color(argb));
		float d = r * 0.55f;
		g.fill(new Ellipse2D.Float(cx - r * 1.4f - d * 0.5f, cy - d * 0.5f, d, d));
		g.fill(new Ellipse2D.Float(cx - d * 0.5f, cy - d * 0.5f, d, d));
		g.fill(new Ellipse2D.Float(cx + r * 1.4f - d * 0.5f, cy - d * 0.5f, d, d));
	}

	public static void drawVenturaMark(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.45f, argb);
		GeneralPath p = new GeneralPath();
		p.moveTo(cx - r * 0.72f, cy - r * 0.55f);
		p.lineTo(cx, cy + r * 0.65f);
		p.lineTo(cx + r * 0.72f, cy - r * 0.55f);
		g.draw(p);
	}

	public static void drawSixDots(Graphics2D g, float cx, float cy, int argb) {
		g.setColor(CanvasRenderer.color(argb));
		for (int row = -1; row <= 1; row++) {
			for (int col = 0; col <= 1; col++) {
				float dx = cx + (col == 0 ? -1.4f : 1.0f);
				float dy = cy + row * 2.2f;
				g.fill(new Ellipse2D.Float(dx - 0.6f, dy - 0.6f, 1.2f, 1.2f));
			}
		}
	}

	public static void drawMiniSlider(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 0.95f, argb);
		g.draw(new Line2D.Float(cx - r, cy - r * 0.48f, cx + r, cy - r * 0.48f));
		g.draw(new Line2D.Float(cx - r, cy + r * 0.48f, cx + r, cy + r * 0.48f));
		g.fill(new Ellipse2D.Float(cx - r * 0.45f - 1.0f, cy - r * 0.48f - 1.0f, 2.0f, 2.0f));
		g.fill(new Ellipse2D.Float(cx + r * 0.35f - 1.0f, cy + r * 0.48f - 1.0f, 2.0f, 2.0f));
	}

	public static void drawBrandMark(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.25f, argb);
		// Sleek geometric prism / V-diamond mark
		GeneralPath outer = new GeneralPath();
		outer.moveTo(cx, cy - r);
		outer.lineTo(cx + r * 0.9f, cy);
		outer.lineTo(cx, cy + r);
		outer.lineTo(cx - r * 0.9f, cy);
		outer.closePath();
		g.draw(outer);
		g.fill(new Ellipse2D.Float(cx - 1.3f, cy - 1.3f, 2.6f, 2.6f));
	}

	public static void drawBrandLogo(Graphics2D g, float cx, float cy, float size, int argb) {
		g.setColor(CanvasRenderer.color(argb));
		float s = size / 74.0f;
		float ox = cx - 50.0f * s;
		float oy = cy - 50.0f * s;

		GeneralPath left = new GeneralPath();
		left.moveTo(ox + 13.50f * s, oy + 78.00f * s);
		left.lineTo(ox + 13.50f * s, oy + 22.00f * s);
		left.lineTo(ox + 25.70f * s, oy + 22.00f * s);
		left.lineTo(ox + 44.36f * s, oy + 56.37f * s);
		left.lineTo(ox + 40.30f * s, oy + 63.84f * s);
		left.lineTo(ox + 24.90f * s, oy + 35.48f * s);
		left.lineTo(ox + 24.90f * s, oy + 78.00f * s);
		left.closePath();
		g.fill(left);

		GeneralPath right = new GeneralPath();
		right.moveTo(ox + 43.80f * s, oy + 78.00f * s);
		right.lineTo(ox + 56.00f * s, oy + 78.00f * s);
		right.lineTo(ox + 75.10f * s, oy + 42.84f * s);
		right.lineTo(ox + 75.10f * s, oy + 78.00f * s);
		right.lineTo(ox + 86.50f * s, oy + 78.00f * s);
		right.lineTo(ox + 86.50f * s, oy + 22.00f * s);
		right.lineTo(ox + 74.30f * s, oy + 22.00f * s);
		right.closePath();
		g.fill(right);
	}

	public static void drawMonitor(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.05f, argb);
		g.draw(new RoundRectangle2D.Float(cx - r, cy - r * 0.78f, r * 2.0f, r * 1.28f, 1.8f, 1.8f));
		g.draw(new Line2D.Float(cx - r * 0.48f, cy + r * 0.84f, cx + r * 0.48f, cy + r * 0.84f));
		g.draw(new Line2D.Float(cx, cy + r * 0.50f, cx, cy + r * 0.84f));
	}

	public static void drawClock(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.05f, argb);
		g.draw(new Ellipse2D.Float(cx - r, cy - r, r * 2.0f, r * 2.0f));
		g.draw(new Line2D.Float(cx, cy, cx, cy - r * 0.56f));
		g.draw(new Line2D.Float(cx, cy, cx + r * 0.42f, cy + r * 0.16f));
	}

	public static void drawCompassArrow(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.2f, argb);
		GeneralPath p = new GeneralPath();
		// Top-right navigation arrow silhouette (iOS location glyph)
		p.moveTo(cx + r * 0.92f, cy - r * 0.88f);
		p.lineTo(cx - r * 0.95f, cy - r * 0.08f);
		p.lineTo(cx - r * 0.08f, cy + r * 0.08f);
		p.lineTo(cx + r * 0.12f, cy + r * 0.95f);
		p.closePath();
		g.draw(p);
	}

	public static void drawLeaf(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.15f, argb);
		GeneralPath p = new GeneralPath();
		p.moveTo(cx + r * 0.82f, cy - r * 0.82f);
		p.quadTo(cx - r * 0.95f, cy - r * 0.65f, cx - r * 0.68f, cy + r * 0.68f);
		p.quadTo(cx + r * 0.65f, cy + r * 0.95f, cx + r * 0.82f, cy - r * 0.82f);
		p.closePath();
		g.draw(p);
		g.draw(new Line2D.Float(cx - r * 0.85f, cy + r * 0.85f, cx + r * 0.30f, cy - r * 0.30f));
	}

	public static void drawPotionFlask(Graphics2D g, float cx, float cy, float r, int argb) {
		setStroke(g, 1.1f, argb);
		g.draw(new Line2D.Float(cx - r * 0.32f, cy - r * 0.82f, cx + r * 0.32f, cy - r * 0.82f));
		GeneralPath body = new GeneralPath();
		body.moveTo(cx - r * 0.22f, cy - r * 0.82f);
		body.lineTo(cx - r * 0.22f, cy - r * 0.25f);
		body.lineTo(cx - r * 0.78f, cy + r * 0.62f);
		body.quadTo(cx - r * 0.82f, cy + r * 0.85f, cx - r * 0.45f, cy + r * 0.85f);
		body.lineTo(cx + r * 0.45f, cy + r * 0.85f);
		body.quadTo(cx + r * 0.82f, cy + r * 0.85f, cx + r * 0.78f, cy + r * 0.62f);
		body.lineTo(cx + r * 0.22f, cy - r * 0.25f);
		body.lineTo(cx + r * 0.22f, cy - r * 0.82f);
		g.draw(body);
	}
}

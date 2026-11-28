package com.mehrvisuals.gui.render;

public final class ColorUtil {
	private ColorUtil() {
	}

	public static int withAlpha(int argb, float alpha01) {
		int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xFF) * alpha01)));
		return (a << 24) | (argb & 0x00FFFFFF);
	}

	public static int setAlpha(int rgb, int alpha255) {
		int a = Math.max(0, Math.min(255, alpha255));
		return (a << 24) | (rgb & 0x00FFFFFF);
	}

	public static int lerpColor(int from, int to, float t) {
		float clamped = Math.max(0.0f, Math.min(1.0f, t));
		int a1 = (from >>> 24) & 0xFF;
		int r1 = (from >> 16) & 0xFF;
		int g1 = (from >> 8) & 0xFF;
		int b1 = from & 0xFF;

		int a2 = (to >>> 24) & 0xFF;
		int r2 = (to >> 16) & 0xFF;
		int g2 = (to >> 8) & 0xFF;
		int b2 = to & 0xFF;

		int a = Math.round(a1 + (a2 - a1) * clamped);
		int r = Math.round(r1 + (r2 - r1) * clamped);
		int g = Math.round(g1 + (g2 - g1) * clamped);
		int b = Math.round(b1 + (b2 - b1) * clamped);
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	public static float smoothStep(float current, float target, float speed, float dt) {
		float factor = 1.0f - (float) Math.exp(-speed * dt);
		return current + (target - current) * factor;
	}
}

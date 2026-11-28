package com.mehrvisuals.module.setting;

import java.awt.Color;

public class ColorSetting extends Setting<Integer> {
	private boolean rainbow;

	public ColorSetting(String name, String description, int defaultColor) {
		super(name, description, defaultColor);
	}

	public boolean isRainbow() {
		return rainbow;
	}

	public void setRainbow(boolean rainbow) {
		this.rainbow = rainbow;
	}

	public int getEffectiveColor() {
		if (!rainbow) {
			return getValue();
		}
		float hue = (System.currentTimeMillis() % 4000L) / 4000.0f;
		int alpha = (getValue() >>> 24) & 0xFF;
		int rgb = Color.HSBtoRGB(hue, 0.8f, 1.0f) & 0x00FFFFFF;
		return (alpha << 24) | rgb;
	}

	public float[] getHsb() {
		int argb = getValue();
		int r = (argb >> 16) & 0xFF;
		int g = (argb >> 8) & 0xFF;
		int b = argb & 0xFF;
		return Color.RGBtoHSB(r, g, b, null);
	}

	public int getAlpha() {
		return (getValue() >>> 24) & 0xFF;
	}

	public void setFromHsb(float hue, float sat, float bri, int alpha) {
		int rgb = Color.HSBtoRGB(hue, sat, bri) & 0x00FFFFFF;
		setValue(((alpha & 0xFF) << 24) | rgb);
	}
}

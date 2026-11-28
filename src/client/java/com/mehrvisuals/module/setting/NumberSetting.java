package com.mehrvisuals.module.setting;

public class NumberSetting extends Setting<Double> {
	private final double min;
	private final double max;
	private final double step;

	public NumberSetting(String name, String description, double defaultValue, double min, double max, double step) {
		super(name, description, defaultValue);
		this.min = min;
		this.max = max;
		this.step = step;
	}

	@Override
	public void setValue(Double value) {
		double clamped = Math.max(min, Math.min(max, value));
		if (step > 0) {
			clamped = Math.round(clamped / step) * step;
			clamped = Math.max(min, Math.min(max, clamped));
		}
		super.setValue(clamped);
	}

	public double getMin() {
		return min;
	}

	public double getMax() {
		return max;
	}

	public double getStep() {
		return step;
	}

	public float getFloat() {
		return getValue().floatValue();
	}

	public int getInt() {
		return (int) Math.round(getValue());
	}

	public String getFormattedValue() {
		if (step >= 1.0 && Math.abs(getValue() - Math.round(getValue())) < 1e-6) {
			return Integer.toString((int) Math.round(getValue()));
		}
		if (step >= 0.1) {
			return String.format(java.util.Locale.ROOT, "%.1f", getValue());
		}
		return String.format(java.util.Locale.ROOT, "%.2f", getValue());
	}
}

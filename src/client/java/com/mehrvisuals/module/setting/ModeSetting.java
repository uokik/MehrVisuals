package com.mehrvisuals.module.setting;

import java.util.Arrays;
import java.util.List;

public class ModeSetting extends Setting<String> {
	private final List<String> modes;

	public ModeSetting(String name, String description, String defaultMode, String... modes) {
		super(name, description, defaultMode);
		this.modes = Arrays.asList(modes);
	}

	public List<String> getModes() {
		return modes;
	}

	@Override
	public void setValue(String value) {
		if (modes.contains(value)) {
			super.setValue(value);
		}
	}

	public void cycle(int delta) {
		if (modes.isEmpty()) {
			return;
		}
		int idx = modes.indexOf(getValue());
		if (idx < 0) {
			idx = 0;
		}
		int next = Math.floorMod(idx + delta, modes.size());
		setValue(modes.get(next));
	}

	public boolean is(String mode) {
		return getValue().equalsIgnoreCase(mode);
	}
}

package com.mehrvisuals.module;

public enum Category {
	WORLD("World", "W"),
	COMBAT("Combat", "C"),
	PLAYER("Player", "P"),
	HUD("HUD", "H"),
	THEME("Theme", "T");

	private final String displayName;
	private final String badge;

	Category(String displayName, String badge) {
		this.displayName = displayName;
		this.badge = badge;
	}

	public String getDisplayName() {
		return displayName;
	}

	public String getBadge() {
		return badge;
	}
}

package com.mehrvisuals.module.impl;

import com.mehrvisuals.module.Category;
import com.mehrvisuals.module.Module;
import com.mehrvisuals.module.setting.BooleanSetting;
import com.mehrvisuals.module.setting.NumberSetting;

public class ClickGuiModule extends Module {
	public final NumberSetting glassTint = addSetting(new NumberSetting(
		"Glass Tint",
		"Darkens all Liquid Glass surfaces (ClickGUI & HUD)",
		0.12, 0.0, 1.0, 0.02
	));

	public final NumberSetting refraction = addSetting(new NumberSetting(
		"Refraction",
		"Liquid Glass edge lens bending strength",
		1.0, 0.0, 1.5, 0.05
	));

	public final NumberSetting guiScale = addSetting(new NumberSetting(
		"Panel Scale",
		"Scale of the ClickGUI window",
		1.0, 0.75, 1.35, 0.05
	));

	public final NumberSetting animationSpeed = addSetting(new NumberSetting(
		"Anim Speed",
		"Speed multiplier for UI open, hover, and toggle transitions",
		1.2, 0.5, 2.5, 0.1
	));

	public final BooleanSetting blurBackground = addSetting(new BooleanSetting(
		"Backdrop Dim",
		"Slightly dims the world behind the ClickGUI",
		false
	));

	public ClickGuiModule() {
		super("ClickGUI", "Customize Liquid Glass tint, refraction, and animations", Category.THEME, true);
	}

	public int getPrimaryAccent() {
		return 0xFF38BDF8;
	}

	public int getSecondaryAccent() {
		return 0xFF818CF8;
	}
}

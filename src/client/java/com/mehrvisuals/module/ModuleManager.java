package com.mehrvisuals.module;

import com.mehrvisuals.module.impl.ClickGuiModule;
import com.mehrvisuals.module.impl.VisualPresetModules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class ModuleManager {
	private final List<Module> modules = new ArrayList<>();
	private final ClickGuiModule clickGuiModule;
	private final VisualPresetModules.JumpCirclesModule jumpCirclesModule;
	private final VisualPresetModules.HitBubblesModule hitBubblesModule;
	private final VisualPresetModules.TrailsModule trailsModule;
	private final VisualPresetModules.AmbienceModule ambienceModule;
	private final VisualPresetModules.TargetHudModule targetHudModule;
	private final VisualPresetModules.TargetEspModule targetEspModule;
	private final VisualPresetModules.HitParticlesModule hitParticlesModule;
	private final VisualPresetModules.HatModule hatModule;
	private final VisualPresetModules.KillEffectModule killEffectModule;
	private final VisualPresetModules.CoordinatesModule coordinatesModule;
	private final VisualPresetModules.WatermarkModule watermarkModule;
	private final VisualPresetModules.DynamicIslandModule dynamicIslandModule;
	private final VisualPresetModules.PotionsModule potionsModule;
	private final VisualPresetModules.CompassModule compassModule;
	private final VisualPresetModules.BiomeModule biomeModule;
	private final VisualPresetModules.ArmorHudModule armorHudModule;

	public ModuleManager() {
		this.clickGuiModule = new ClickGuiModule();
		this.jumpCirclesModule = new VisualPresetModules.JumpCirclesModule();
		this.hitBubblesModule = new VisualPresetModules.HitBubblesModule();
		this.trailsModule = new VisualPresetModules.TrailsModule();
		this.ambienceModule = new VisualPresetModules.AmbienceModule();
		this.targetHudModule = new VisualPresetModules.TargetHudModule();
		this.targetEspModule = new VisualPresetModules.TargetEspModule();
		this.hitParticlesModule = new VisualPresetModules.HitParticlesModule();
		this.hatModule = new VisualPresetModules.HatModule();
		this.killEffectModule = new VisualPresetModules.KillEffectModule();
		this.coordinatesModule = new VisualPresetModules.CoordinatesModule();
		this.watermarkModule = new VisualPresetModules.WatermarkModule();
		this.dynamicIslandModule = new VisualPresetModules.DynamicIslandModule();
		this.potionsModule = new VisualPresetModules.PotionsModule();
		this.compassModule = new VisualPresetModules.CompassModule();
		this.biomeModule = new VisualPresetModules.BiomeModule();
		this.armorHudModule = new VisualPresetModules.ArmorHudModule();

		register(clickGuiModule);
		register(jumpCirclesModule);
		register(hitBubblesModule);
		register(trailsModule);
		register(ambienceModule);
		register(targetHudModule);
		register(coordinatesModule);
		register(watermarkModule);
		register(dynamicIslandModule);
		register(potionsModule);
		register(compassModule);
		register(biomeModule);
		register(armorHudModule);
		register(targetEspModule);
		register(hitParticlesModule);
		register(hatModule);
		register(killEffectModule);
	}

	public void register(Module module) {
		modules.add(module);
	}

	public List<Module> getModules() {
		return Collections.unmodifiableList(modules);
	}

	public List<Module> getByCategory(Category category) {
		return modules.stream()
			.filter(m -> m.getCategory() == category)
			.collect(Collectors.toList());
	}

	public ClickGuiModule getClickGuiModule() {
		return clickGuiModule;
	}

	public VisualPresetModules.JumpCirclesModule getJumpCirclesModule() {
		return jumpCirclesModule;
	}

	public VisualPresetModules.HitBubblesModule getHitBubblesModule() {
		return hitBubblesModule;
	}

	public VisualPresetModules.TrailsModule getTrailsModule() {
		return trailsModule;
	}

	public VisualPresetModules.AmbienceModule getAmbienceModule() {
		return ambienceModule;
	}

	public VisualPresetModules.TargetHudModule getTargetHudModule() {
		return targetHudModule;
	}

	public VisualPresetModules.TargetEspModule getTargetEspModule() {
		return targetEspModule;
	}

	public VisualPresetModules.HitParticlesModule getHitParticlesModule() {
		return hitParticlesModule;
	}

	public VisualPresetModules.HatModule getHatModule() {
		return hatModule;
	}

	public VisualPresetModules.KillEffectModule getKillEffectModule() {
		return killEffectModule;
	}

	public VisualPresetModules.CoordinatesModule getCoordinatesModule() {
		return coordinatesModule;
	}

	public VisualPresetModules.WatermarkModule getWatermarkModule() {
		return watermarkModule;
	}

	public VisualPresetModules.DynamicIslandModule getDynamicIslandModule() {
		return dynamicIslandModule;
	}

	public VisualPresetModules.PotionsModule getPotionsModule() {
		return potionsModule;
	}

	public VisualPresetModules.CompassModule getCompassModule() {
		return compassModule;
	}

	public VisualPresetModules.BiomeModule getBiomeModule() {
		return biomeModule;
	}

	public VisualPresetModules.ArmorHudModule getArmorHudModule() {
		return armorHudModule;
	}

	public void onKeyPress(int keyCode) {
		for (Module module : modules) {
			if (module.getKeyCode() == keyCode && keyCode > 0) {
				module.toggle();
			}
		}
	}
}

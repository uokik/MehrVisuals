package com.mehrvisuals.module.impl;

import com.mehrvisuals.module.Category;
import com.mehrvisuals.module.Module;
import com.mehrvisuals.module.setting.BooleanSetting;
import com.mehrvisuals.module.setting.ColorSetting;
import com.mehrvisuals.module.setting.ModeSetting;
import com.mehrvisuals.module.setting.NumberSetting;

public class VisualPresetModules {
	public static class JumpCirclesModule extends Module {
		public final ModeSetting style = addSetting(new ModeSetting("Style", "Visual ring geometry", "Ripple", "Ripple", "Hexagon", "Runes", "Star"));
		public final NumberSetting radius = addSetting(new NumberSetting("Radius", "Max expansion radius", 1.4, 0.5, 3.0, 0.1));
		public final NumberSetting duration = addSetting(new NumberSetting("Duration", "Fade duration in seconds", 1.1, 0.3, 2.5, 0.1));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Circle gradient tint", 0xCC8B5CF6));

		public JumpCirclesModule() {
			super("JumpCircles", "Expanding stylized rings beneath your feet on jump", Category.PLAYER, true);
		}
	}

	public static class HitBubblesModule extends Module {
		public final ModeSetting shape = addSetting(new ModeSetting("Shape", "Impact effect shape", "Bubble", "Bubble", "Flare", "Sparks"));
		public final BooleanSetting critAccent = addSetting(new BooleanSetting("Crit Accent", "Highlight critical hits with a secondary burst", true));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "Size of the impact bubble", 1.0, 0.4, 2.0, 0.1));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Hit bubble tint", 0xCCEC4899));

		public HitBubblesModule() {
			super("HitBubbles", "Clean 3D shockwave bubbles at attack impact points", Category.COMBAT, true);
		}
	}

	public static class TrailsModule extends Module {
		public final ModeSetting trailMode = addSetting(new ModeSetting("Style", "Trail visual style", "DashCubes", "DashCubes", "Ribbon"));
		public final ModeSetting rotateMode = addSetting(new ModeSetting("Rotate", "Dash cube orientation", "Motion", "Motion", "Camera"));
		public final NumberSetting dashLength = addSetting(new NumberSetting("Length", "Trail length and lifetime", 0.85, 0.4, 1.8, 0.05));
		public final NumberSetting ribbonWidth = addSetting(new NumberSetting("Width", "Ribbon thickness", 0.65, 0.2, 1.5, 0.05));
		public final BooleanSetting lighting = addSetting(new BooleanSetting("Bloom", "Extra soft radial bloom glow", true));
		public final BooleanSetting motionSmooth = addSetting(new BooleanSetting("Smooth", "Smooth particle motion", false));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Dash trail color", 0xFF5E7CFF));

		{
			rotateMode.visibleWhen(() -> trailMode.is("DashCubes"));
			motionSmooth.visibleWhen(() -> trailMode.is("DashCubes"));
			ribbonWidth.visibleWhen(() -> trailMode.is("Ribbon"));
		}

		public TrailsModule() {
			super("Trails", "Glowing DashCubes and smooth ribbon behind movement", Category.WORLD, false);
		}
	}

	public static class AmbienceModule extends Module {
		public final BooleanSetting customTime = addSetting(new BooleanSetting("Custom Time", "Override client world time", false));
		public final NumberSetting timeOfDay = addSetting(new NumberSetting("Time", "Client world time", 18000, 0, 24000, 500));

		{
			timeOfDay.visibleWhen(customTime::getValue);
		}
		public final ModeSetting weather = addSetting(new ModeSetting("Particles", "Atmospheric client particles", "Sakura", "Off", "Sakura", "Snow", "Neon Rain"));
		public final ColorSetting fogColor = addSetting(new ColorSetting("Fog Tint", "Atmospheric fog tint", 0xFF6D28D9));

		public AmbienceModule() {
			super("Ambience", "Client-side sky, fog, time, and atmospheric particles", Category.WORLD, false);
		}
	}

	public static class TargetHudModule extends Module {
		public final ModeSetting layout = addSetting(new ModeSetting("Layout", "HUD card layout", "Glass Card", "Glass Card", "Compact", "Minimal"));
		public final BooleanSetting showArmor = addSetting(new BooleanSetting("Show Armor", "Display target armor pieces", true));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD element scale", 1.0, 0.6, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.68, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.54, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public TargetHudModule() {
			super("TargetHUD", "Displays animated target health, absorption, and gear", Category.HUD, true);
		}
	}

	public static class TargetEspModule extends Module {
		public final ModeSetting style = addSetting(new ModeSetting("Style", "Target ESP visual style", "Souls", "Souls", "Ring"));
		public final NumberSetting size = addSetting(new NumberSetting("Size", "Effect scale around target", 1.0, 0.5, 1.8, 0.05));
		public final NumberSetting speed = addSetting(new NumberSetting("Speed", "Orbit and sweep speed", 1.0, 0.4, 2.0, 0.1));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Target ESP accent color", 0xFF8A5CFF));

		public TargetEspModule() {
			super("TargetESP", "Glowing 3D souls or donut ring around combat target", Category.COMBAT, true);
		}
	}

	public static class HitParticlesModule extends Module {
		public final ModeSetting shape = addSetting(new ModeSetting("Shape", "Custom 3D particle shape", "Mixed", "Mixed", "Stars", "Hearts", "Snow", "Orbs"));
		public final NumberSetting count = addSetting(new NumberSetting("Count", "Particles spawned per hit", 18, 6, 40, 2));
		public final NumberSetting size = addSetting(new NumberSetting("Size", "Custom particle scale", 1.0, 0.4, 2.0, 0.1));
		public final BooleanSetting bloom = addSetting(new BooleanSetting("Bloom", "Soft radial glow around particles", true));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Hit particle tint", 0xFFEC4899));

		public HitParticlesModule() {
			super("HitParticles", "Custom glowing 3D particles with bounce physics on hit", Category.COMBAT, true);
		}
	}

	public static class HatModule extends Module {
		public final ModeSetting style = addSetting(new ModeSetting("Style", "Headwear 3D style", "ChinaHat", "ChinaHat", "Crown"));
		public final NumberSetting size = addSetting(new NumberSetting("Size", "Hat scale", 1.0, 0.6, 1.6, 0.05));
		public final NumberSetting heightOffset = addSetting(new NumberSetting("Height", "Vertical offset on head", -0.02, -0.2, 0.4, 0.02));
		public final BooleanSetting firstPerson = addSetting(new BooleanSetting("First Person", "Render hat in first person view", false));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Hat glow color", 0xFF8A5CFF));

		public HatModule() {
			super("Hat", "Glowing 3D ChinaHat or Crown on your head", Category.PLAYER, false);
		}
	}

	public static class KillEffectModule extends Module {
		public final ModeSetting style = addSetting(new ModeSetting("Style", "Kill effect animation style", "Lightning", "Lightning", "Nova", "SoulAscend"));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "Effect size multiplier", 1.0, 0.6, 1.8, 0.05));
		public final BooleanSetting sound = addSetting(new BooleanSetting("Sound", "Play crisp kill sound effect", true));
		public final ColorSetting color = addSetting(new ColorSetting("Color", "Kill effect glow color", 0xFF38BDF8));

		public KillEffectModule() {
			super("KillEffect", "3D lightning, nova beam or ascending souls on kill", Category.COMBAT, true);
		}
	}

	public static class CoordinatesModule extends Module {
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD pill scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.50, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.082, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public CoordinatesModule() {
			super("Coordinates", "Liquid Glass coordinates pill at the top of HUD", Category.HUD, true);
		}
	}

	public static class WatermarkModule extends Module {
		public final BooleanSetting showFps = addSetting(new BooleanSetting("FPS", "Show current frames per second", true));
		public final BooleanSetting showServer = addSetting(new BooleanSetting("Server", "Show connected server or Singleplayer", true));
		public final BooleanSetting showTime = addSetting(new BooleanSetting("Time", "Show current local clock time", true));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD pill scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.50, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.145, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public WatermarkModule() {
			super("Watermark", "Liquid Glass brand & system stats pill", Category.HUD, true);
		}
	}

	public static class DynamicIslandModule extends Module {
		public final ModeSetting style = addSetting(new ModeSetting("Style", "MacBook notch or floating pill island", "Notch", "Notch", "Island"));
		public final ModeSetting idleMode = addSetting(new ModeSetting("Idle", "Appearance when no alert is active", "Compact", "Compact", "Hidden"));
		public final BooleanSetting screenshotAlert = addSetting(new BooleanSetting("Screenshots", "Expand with live preview when taking a screenshot", true));
		public final BooleanSetting durabilityAlert = addSetting(new BooleanSetting("Durability", "Alert when armor or tools drop below threshold", true));
		public final BooleanSetting mediaPlayer = addSetting(new BooleanSetting("Spotify / Media", "Show live Now Playing music in Dynamic Island (Win/Mac/Linux)", true));
		public final ModeSetting mediaSource = addSetting(new ModeSetting("Media Source", "Prefer Spotify or show any active system media player", "Spotify+", "Spotify+", "Spotify Only"));
		public final ModeSetting mediaLayout = addSetting(new ModeSetting("Media View", "How Now Playing expands in Dynamic Island", "On Change", "On Change", "Always", "Compact"));
		public final NumberSetting threshold = addSetting(new NumberSetting("Warn %", "Durability percentage threshold", 15.0, 5.0, 40.0, 1.0));
		public final NumberSetting duration = addSetting(new NumberSetting("Duration", "Alert display time in seconds", 4.0, 2.0, 8.0, 0.5));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "Dynamic Island scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.50, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.025, 0.0, 1.0, 0.0));

		{
			mediaSource.visibleWhen(mediaPlayer::getValue);
			mediaLayout.visibleWhen(mediaPlayer::getValue);
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public DynamicIslandModule() {
			super("DynamicIsland", "1:1 Apple Dynamic Island & MacBook Notch for media, screenshots & durability", Category.HUD, true);
		}
	}

	public static class PotionsModule extends Module {
		public final ModeSetting layout = addSetting(new ModeSetting("Layout", "Liquid Glass card or individual pills", "Card", "Card", "Pills"));
		public final BooleanSetting showTimer = addSetting(new BooleanSetting("Timer", "Display remaining duration", true));
		public final BooleanSetting hideAmbient = addSetting(new BooleanSetting("Hide Ambient", "Hide beacon & ambient effects", false));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD element scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.025, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.42, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public PotionsModule() {
			super("PotionEffects", "Active potion effects in real Liquid Glass", Category.HUD, true);
		}
	}

	public static class CompassModule extends Module {
		public final BooleanSetting showDegrees = addSetting(new BooleanSetting("Degrees", "Show numeric heading & cardinal badge", true));
		public final ModeSetting markers = addSetting(new ModeSetting("Markers", "Compass direction labels", "Intercardinal", "Intercardinal", "Cardinal"));
		public final NumberSetting width = addSetting(new NumberSetting("Width", "Compass pill width", 164.0, 120.0, 230.0, 4.0));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD element scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.50, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.215, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public CompassModule() {
			super("Compass", "Smooth Liquid Glass bearing compass", Category.HUD, true);
		}
	}

	public static class BiomeModule extends Module {
		public final BooleanSetting showDimension = addSetting(new BooleanSetting("Dimension", "Display current dimension label", true));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD element scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.025, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.035, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public BiomeModule() {
			super("Biome", "Current biome and climate pill in Liquid Glass", Category.HUD, true);
		}
	}

	public static class ArmorHudModule extends Module {
		public final ModeSetting layout = addSetting(new ModeSetting("Layout", "Horizontal pill or vertical stack", "Horizontal", "Horizontal", "Vertical"));
		public final ModeSetting durability = addSetting(new ModeSetting("Durability", "Percent, bar, or clean icons", "Percent", "Percent", "Bar", "None"));
		public final BooleanSetting hideEmpty = addSetting(new BooleanSetting("Hide Empty", "Hide empty armor slots", true));
		public final NumberSetting scale = addSetting(new NumberSetting("Scale", "HUD element scale", 1.0, 0.7, 1.6, 0.05));
		public final NumberSetting posX = addSetting(new NumberSetting("Pos X", "Horizontal HUD position", 0.975, 0.0, 1.0, 0.0));
		public final NumberSetting posY = addSetting(new NumberSetting("Pos Y", "Vertical HUD position", 0.42, 0.0, 1.0, 0.0));

		{
			posX.visibleWhen(() -> false);
			posY.visibleWhen(() -> false);
		}

		public ArmorHudModule() {
			super("ArmorHUD", "Equipped armor & durability in real Liquid Glass", Category.HUD, true);
		}
	}
}

package com.mehrvisuals.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.module.Module;
import com.mehrvisuals.module.ModuleManager;
import com.mehrvisuals.module.setting.BooleanSetting;
import com.mehrvisuals.module.setting.ColorSetting;
import com.mehrvisuals.module.setting.ModeSetting;
import com.mehrvisuals.module.setting.NumberSetting;
import com.mehrvisuals.module.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public class ConfigManager {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private final Path configPath;
	private final ModuleManager moduleManager;

	public ConfigManager(ModuleManager moduleManager) {
		this.moduleManager = moduleManager;
		this.configPath = FabricLoader.getInstance().getConfigDir().resolve("mehrvisuals.json");
	}

	public void save() {
		JsonObject root = new JsonObject();
		JsonObject modulesJson = new JsonObject();

		for (Module module : moduleManager.getModules()) {
			JsonObject modObj = new JsonObject();
			modObj.addProperty("enabled", module.isEnabled());
			modObj.addProperty("favourite", module.isFavourite());
			modObj.addProperty("key", module.getKeyCode());

			JsonObject settingsObj = new JsonObject();
			for (Setting<?> setting : module.getSettings()) {
				switch (setting) {
					case BooleanSetting b -> settingsObj.addProperty(b.getName(), b.getValue());
					case NumberSetting n -> settingsObj.addProperty(n.getName(), n.getValue());
					case ModeSetting m -> settingsObj.addProperty(m.getName(), m.getValue());
					case ColorSetting c -> {
						JsonObject colorObj = new JsonObject();
						colorObj.addProperty("argb", c.getValue());
						colorObj.addProperty("rainbow", c.isRainbow());
						settingsObj.add(c.getName(), colorObj);
					}
					default -> {
					}
				}
			}
			modObj.add("settings", settingsObj);
			modulesJson.add(module.getName(), modObj);
		}

		root.add("modules", modulesJson);

		try {
			Files.createDirectories(configPath.getParent());
			Files.writeString(configPath, GSON.toJson(root));
		} catch (IOException e) {
			MehrVisualsClient.LOGGER.error("Failed to save MehrVisuals config", e);
		}
	}

	public void load() {
		if (!Files.exists(configPath)) {
			return;
		}
		try {
			String raw = Files.readString(configPath);
			JsonObject root = JsonParser.parseString(raw).getAsJsonObject();
			if (!root.has("modules") || !root.get("modules").isJsonObject()) {
				return;
			}
			JsonObject modulesJson = root.getAsJsonObject("modules");

			for (Module module : moduleManager.getModules()) {
				if (!modulesJson.has(module.getName())) {
					continue;
				}
				JsonObject modObj = modulesJson.getAsJsonObject(module.getName());
				if (modObj.has("enabled")) {
					module.setEnabled(modObj.get("enabled").getAsBoolean());
				}
				if (modObj.has("favourite")) {
					module.setFavourite(modObj.get("favourite").getAsBoolean());
				}
				if (modObj.has("key")) {
					module.setKeyCode(modObj.get("key").getAsInt());
				}
				if (!modObj.has("settings") || !modObj.get("settings").isJsonObject()) {
					continue;
				}
				JsonObject settingsObj = modObj.getAsJsonObject("settings");
				for (Setting<?> setting : module.getSettings()) {
					if (!settingsObj.has(setting.getName())) {
						continue;
					}
					JsonElement el = settingsObj.get(setting.getName());
					switch (setting) {
						case BooleanSetting b -> b.setValue(el.getAsBoolean());
						case NumberSetting n -> n.setValue(el.getAsDouble());
						case ModeSetting m -> m.setValue(el.getAsString());
						case ColorSetting c -> {
							if (el.isJsonObject()) {
								JsonObject colorObj = el.getAsJsonObject();
								if (colorObj.has("argb")) {
									c.setValue(colorObj.get("argb").getAsInt());
								}
								if (colorObj.has("rainbow")) {
									c.setRainbow(colorObj.get("rainbow").getAsBoolean());
								}
							}
						}
						default -> {
						}
					}
				}
			}
		} catch (Exception e) {
			MehrVisualsClient.LOGGER.error("Failed to load MehrVisuals config", e);
		}
	}
}

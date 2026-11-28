package com.mehrvisuals;

import com.mehrvisuals.config.ConfigManager;
import com.mehrvisuals.gui.ClickGuiScreen;
import com.mehrvisuals.module.ModuleManager;
import com.mehrvisuals.visual.AmbienceHandler;
import com.mehrvisuals.visual.DynamicIslandRenderer;
import com.mehrvisuals.visual.HatRenderer;
import com.mehrvisuals.visual.HitBubblesRenderer;
import com.mehrvisuals.visual.HitParticlesRenderer;
import com.mehrvisuals.visual.HudGlassComposer;
import com.mehrvisuals.visual.IslandCursorScreen;
import com.mehrvisuals.visual.JumpCirclesRenderer;
import com.mehrvisuals.visual.KillEffectRenderer;
import com.mehrvisuals.visual.TargetEspRenderer;
import com.mehrvisuals.visual.TargetHudRenderer;
import com.mehrvisuals.visual.TrailsRenderer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MehrVisualsClient implements ClientModInitializer {
	public static final String MOD_ID = "mehrvisuals";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ModuleManager moduleManager;
	private static ConfigManager configManager;
	private static KeyMapping openGuiKey;
	private static KeyMapping islandCursorKey;

	@Override
	public void onInitializeClient() {
		moduleManager = new ModuleManager();
		configManager = new ConfigManager(moduleManager);
		configManager.load();

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mehrvisuals.clickgui",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_RSHIFT,
			category
		));
		islandCursorKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.mehrvisuals.island_cursor",
			InputConstants.Type.KEYBOARD,
			InputConstants.KEY_N,
			category
		));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (openGuiKey.consumeClick()) {
				if (client.gui.screen() == null) {
					client.gui.setScreen(new ClickGuiScreen());
				}
			}
			while (islandCursorKey.consumeClick()) {
				if (client.gui.screen() == null && moduleManager.getDynamicIslandModule().isEnabled()) {
					client.gui.setScreen(new IslandCursorScreen());
				}
			}
			JumpCirclesRenderer.tick(client);
			HitBubblesRenderer.tick();
			TrailsRenderer.tick(client);
			AmbienceHandler.tick(client);
			TargetEspRenderer.tick(client);
			HitParticlesRenderer.tick(client);
			KillEffectRenderer.tick(client);
			DynamicIslandRenderer.tick(client);
		});

		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (world.isClientSide() && entity != null) {
				boolean isCrit = player.fallDistance > 0.0f && !player.onGround() && !player.onClimbable() && !player.isInWater();
				HitBubblesRenderer.onAttack(entity, isCrit);
				HitParticlesRenderer.onAttack(entity, isCrit);
				if (entity instanceof LivingEntity living) {
					TargetHudRenderer.setTarget(living);
					TargetEspRenderer.onAttack(living);
					KillEffectRenderer.onAttack(living);
				}
			}
			return InteractionResult.PASS;
		});

		LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
			JumpCirclesRenderer.render(context);
			HitBubblesRenderer.render(context);
			TrailsRenderer.render(context);
			TargetEspRenderer.render(context);
			HitParticlesRenderer.render(context);
			HatRenderer.render(context);
			KillEffectRenderer.render(context);
		});

		HudElementRegistry.addLast(
			Identifier.fromNamespaceAndPath(MOD_ID, "liquid_glass_huds"),
			HudGlassComposer::renderAll
		);
		HudElementRegistry.addLast(
			Identifier.fromNamespaceAndPath(MOD_ID, "dynamic_island_hud"),
			DynamicIslandRenderer::renderHud
		);

		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			ScreenEvents.afterExtract(screen).register((scr, graphics, mouseX, mouseY, delta) ->
				DynamicIslandRenderer.renderScreenOverlay(scr, graphics, mouseX, mouseY)
			);
			ScreenMouseEvents.allowMouseClick(screen).register((scr, event) ->
				DynamicIslandRenderer.handleMouseClick(scr, event)
			);
			ScreenMouseEvents.allowMouseRelease(screen).register((scr, event) ->
				DynamicIslandRenderer.handleMouseRelease(scr, event)
			);
			ScreenMouseEvents.allowMouseDrag(screen).register((scr, event, dx, dy) ->
				DynamicIslandRenderer.handleMouseDrag(scr, event)
			);
			ScreenMouseEvents.allowMouseScroll(screen).register((scr, mx, my, hScroll, vScroll) ->
				DynamicIslandRenderer.handleMouseScroll(scr, mx, my, vScroll)
			);
		});

		LOGGER.info("MehrVisuals initialized with {} modules.", moduleManager.getModules().size());
	}

	public static ModuleManager getModuleManager() {
		return moduleManager;
	}

	public static ConfigManager getConfigManager() {
		return configManager;
	}

	public static KeyMapping getOpenGuiKey() {
		return openGuiKey;
	}

	public static KeyMapping getIslandCursorKey() {
		return islandCursorKey;
	}
}

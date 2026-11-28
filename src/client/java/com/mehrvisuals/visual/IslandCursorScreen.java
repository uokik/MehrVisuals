package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Transparent zero-dim overlay screen opened via the Notch Cursor keybind
 * so players can hover, click, and scrub Dynamic Island media controls mid-game.
 */
public class IslandCursorScreen extends Screen {
	private final long openedAtMs;
	private boolean releasedOnce = false;

	public IslandCursorScreen() {
		super(Component.literal("Dynamic Island"));
		this.openedAtMs = System.currentTimeMillis();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// Transparent overlay — no dim or blur
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (!DynamicIslandRenderer.isEnabledAndHovered(event.x(), event.y(), this.width, this.height)) {
			onClose();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE
			|| (releasedOnce && MehrVisualsClient.getIslandCursorKey().matches(event))) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (MehrVisualsClient.getIslandCursorKey().matches(event)) {
			if (System.currentTimeMillis() - openedAtMs >= 220L) {
				onClose();
			} else {
				releasedOnce = true;
			}
			return true;
		}
		return super.keyReleased(event);
	}
}

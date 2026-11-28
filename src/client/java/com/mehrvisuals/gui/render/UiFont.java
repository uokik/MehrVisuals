package com.mehrvisuals.gui.render;

import com.mehrvisuals.MehrVisualsClient;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

public final class UiFont {
	private static final FontDescription UI_FONT = new FontDescription.Resource(
		Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui")
	);
	private static final FontDescription UI_BOLD_FONT = new FontDescription.Resource(
		Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "ui_bold")
	);

	private UiFont() {
	}

	public static Component text(String str) {
		return Component.literal(str).withStyle(Style.EMPTY.withFont(UI_FONT));
	}

	public static Component bold(String str) {
		return Component.literal(str).withStyle(Style.EMPTY.withFont(UI_BOLD_FONT));
	}

	public static void draw(GuiGraphicsExtractor g, Font font, String str, int x, int y, int color) {
		g.text(font, text(str), x, y, color, false);
	}

	public static void drawBold(GuiGraphicsExtractor g, Font font, String str, int x, int y, int color) {
		g.text(font, bold(str), x, y, color, false);
	}

	public static void drawCentered(GuiGraphicsExtractor g, Font font, String str, int centerX, int y, int color) {
		Component comp = text(str);
		int w = font.width(comp);
		g.text(font, comp, centerX - w / 2, y, color, false);
	}

	public static void drawCenteredBold(GuiGraphicsExtractor g, Font font, String str, int centerX, int y, int color) {
		Component comp = bold(str);
		int w = font.width(comp);
		g.text(font, comp, centerX - w / 2, y, color, false);
	}

	public static int width(Font font, String str) {
		return font.width(text(str));
	}

	public static int boldWidth(Font font, String str) {
		return font.width(bold(str));
	}

	public static String trimToWidth(Font font, String str, int maxWidth) {
		if (width(font, str) <= maxWidth) {
			return str;
		}
		String ellipsis = "...";
		int ellipsisW = width(font, ellipsis);
		int target = Math.max(0, maxWidth - ellipsisW);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < str.length(); i++) {
			char ch = str.charAt(i);
			if (width(font, sb.toString() + ch) > target) {
				break;
			}
			sb.append(ch);
		}
		return sb + ellipsis;
	}
}

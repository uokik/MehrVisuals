package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.ClickGuiScreen;
import com.mehrvisuals.gui.render.CanvasRenderer;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.gui.render.LiquidGlassRenderer;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class ArmorHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "armor_hud_canvas");
	private static final int MAX_W = 220;
	private static final int MAX_H = 110;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private record ArmorEntry(ItemStack stack, float pct, boolean isPreview) {
	}

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static final List<ArmorEntry> ACTIVE_ENTRIES = new ArrayList<>(4);
	private static String lastSignature = "";
	private static boolean lastMerged = false;
	private static int cachedW = 112;
	private static int cachedH = 21;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private ArmorHudRenderer() {
	}

	private static void ensureInit() {
		if (image != null) {
			return;
		}
		int pw = (MAX_W + PAD * 2) * SCALE;
		int ph = (MAX_H + PAD * 2) * SCALE;
		image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		abgrBuffer = new int[pw * ph];
		texture = new DynamicTexture(() -> "mehrvisuals_armorhud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = ArmorHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.ArmorHudModule mod = MehrVisualsClient.getModuleManager().getArmorHudModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		boolean inClickGui = mc.gui.screen() instanceof ClickGuiScreen;
		List<ArmorEntry> entries = collectEntries(mc, mod, inClickGui);
		boolean active = mod.isEnabled() && mc.player != null && !entries.isEmpty();

		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || mc.player == null) {
			return null;
		}

		ensureInit();

		boolean vertical = "Vertical".equals(mod.layout.getValue());
		String durMode = mod.durability.getValue();

		StringBuilder sigBuilder = new StringBuilder();
		sigBuilder.append(vertical).append('|').append(durMode).append('|').append(entries.size());
		for (ArmorEntry e : entries) {
			sigBuilder.append('|').append(e.stack().getItem()).append(':').append(Math.round(e.pct()));
		}
		String sig = sigBuilder.toString();

		if (!sig.equals(lastSignature)) {
			lastSignature = sig;
			ACTIVE_ENTRIES.clear();
			ACTIVE_ENTRIES.addAll(entries);
			redrawTexture(ACTIVE_ENTRIES, vertical, durMode, lastMerged);
		}

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		float cornerR = vertical ? (ACTIVE_ENTRIES.size() <= 1 ? cachedH * 0.5f : 10.5f) : cachedH * 0.5f;
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], cachedW * scale, cachedH * scale, cornerR * scale
		);

		return new HudGlassComposer.PreparedHud(7, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			if (merged != lastMerged) {
				lastMerged = merged;
				redrawTexture(ACTIVE_ENTRIES, vertical, durMode, merged);
			}
			int[] b = getScreenBounds(gfx.guiWidth(), gfx.guiHeight());
			gfx.pose().pushMatrix();
			gfx.pose().translate(b[0] + offX, b[1] + offY);
			gfx.pose().scale(scale, scale);

			int tint = ColorUtil.withAlpha(0xFFFFFFFF, hudAlpha);
			GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			((GuiGraphicsExtractorAccessor) gfx).invokeInnerBlit(
				RenderPipelines.GUI_TEXTURED, texture.getTextureView(), sampler,
				-PAD, -PAD, MAX_W + PAD, MAX_H + PAD,
				0.0f, 1.0f, 0.0f, 1.0f, tint
			);

			if (hudAlpha > 0.35f) {
				drawItemIcons(gfx, ACTIVE_ENTRIES, vertical, durMode);
			}
			gfx.pose().popMatrix();
		});
	}

	private static List<ArmorEntry> collectEntries(Minecraft mc, VisualPresetModules.ArmorHudModule mod, boolean inClickGui) {
		List<ArmorEntry> out = new ArrayList<>(4);
		if (mc.player == null) return out;

		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		boolean hideEmpty = mod.hideEmpty.getValue();
		boolean anyEquipped = false;
		for (EquipmentSlot slot : slots) {
			ItemStack stack = mc.player.getItemBySlot(slot);
			if (!stack.isEmpty()) {
				anyEquipped = true;
				float pct = computePct(stack);
				out.add(new ArmorEntry(stack, pct, false));
			} else if (!hideEmpty) {
				out.add(new ArmorEntry(ItemStack.EMPTY, 0.0f, false));
			}
		}

		if (!anyEquipped && inClickGui && mod.isEnabled()) {
			out.clear();
			out.add(new ArmorEntry(new ItemStack(Items.NETHERITE_HELMET), 92.0f, true));
			out.add(new ArmorEntry(new ItemStack(Items.NETHERITE_CHESTPLATE), 84.0f, true));
			out.add(new ArmorEntry(new ItemStack(Items.NETHERITE_LEGGINGS), 68.0f, true));
			out.add(new ArmorEntry(new ItemStack(Items.NETHERITE_BOOTS), 14.0f, true));
		}
		return out;
	}

	private static float computePct(ItemStack stack) {
		if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
			return 100.0f;
		}
		int left = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
		return (left * 100.0f) / stack.getMaxDamage();
	}

	private static void drawItemIcons(GuiGraphicsExtractor gfx, List<ArmorEntry> entries, boolean vertical, String durMode) {
		float itemScale = 0.72f;
		int count = entries.size();
		if (vertical) {
			int rowH = 19;
			int startY = count <= 1 ? 1 : 3;
			for (int i = 0; i < count; i++) {
				ArmorEntry e = entries.get(i);
				if (e.stack().isEmpty()) continue;
				int ry = startY + i * rowH;
				gfx.pose().pushMatrix();
				gfx.pose().translate(7.5f, ry + (rowH - 16 * itemScale) * 0.5f);
				gfx.pose().scale(itemScale, itemScale);
				gfx.item(e.stack(), 0, 0);
				gfx.pose().popMatrix();
			}
		} else {
			boolean showPct = "Percent".equals(durMode);
			boolean showBar = "Bar".equals(durMode);
			float slotW = showPct ? 33.0f : 18.0f;
			float startX = 7.0f;
			int pillH = showBar ? 23 : 20;
			float itemY = showBar ? 3.2f : (pillH - 16 * itemScale) * 0.5f;
			for (int i = 0; i < count; i++) {
				ArmorEntry e = entries.get(i);
				if (e.stack().isEmpty()) continue;
				float sx = startX + i * slotW;
				gfx.pose().pushMatrix();
				gfx.pose().translate(sx, itemY);
				gfx.pose().scale(itemScale, itemScale);
				gfx.item(e.stack(), 0, 0);
				gfx.pose().popMatrix();
			}
		}
	}

	private static void redrawTexture(List<ArmorEntry> entries, boolean vertical, String durMode, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

		boolean showPct = "Percent".equals(durMode);
		boolean showBar = "Bar".equals(durMode);
		int count = Math.max(1, entries.size());

		int w;
		int h;
		if (vertical) {
			int rowH = 19;
			int padY = count <= 1 ? 0 : 3;
			w = showPct ? 50 : (showBar ? 42 : 27);
			h = count * rowH + padY * 2;
		} else {
			float slotW = showPct ? 33.0f : 18.0f;
			w = Math.round(14.0f + count * slotW - (showPct ? 2.0f : 4.0f));
			h = showBar ? 23 : 20;
		}
		w = Math.max(26, Math.min(MAX_W, w));
		h = Math.max(19, Math.min(MAX_H, h));
		cachedW = w;
		cachedH = h;

		float cornerR = vertical ? (count <= 1 ? h * 0.5f : 10.5f) : h * 0.5f;

		if (!merged) {
			for (int i = 3; i >= 1; i--) {
				CanvasRenderer.fillRoundRect(g, -i * 0.8f, -i * 0.3f + 1.0f, w + i * 1.6f, h + i * 1.6f,
					cornerR + i * 0.4f, ColorUtil.setAlpha(0x000000, (4 - i) * 4));
			}
			g.setComposite(AlphaComposite.Clear);
			g.fill(CanvasRenderer.roundClip(0, 0, w, h, cornerR));
			g.setComposite(AlphaComposite.SrcOver);
			CanvasRenderer.drawLiquidGlass(g, 0, 0, w, h, cornerR, false, 1.0f);
		}

		Font pctFont = fontBold.deriveFont(6.6f);
		if (vertical) {
			int rowH = 19;
			int padY = count <= 1 ? 0 : 3;
			for (int i = 0; i < entries.size(); i++) {
				ArmorEntry e = entries.get(i);
				int ry = padY + i * rowH;
				if (e.stack().isEmpty()) {
					CanvasRenderer.fillRoundRect(g, 9.0f, ry + 5.5f, 8.0f, 8.0f, 2.5f, 0x20FFFFFF);
					continue;
				}
				int col = durabilityColor(e.pct());
				if (showPct) {
					String txt = Math.round(e.pct()) + "%";
					CanvasRenderer.drawTextVerticallyCentered(g, pctFont, txt, 22.0f, ry, rowH, col);
				} else if (showBar) {
					float barX = 21.0f;
					float barW = 14.0f;
					float barY = ry + rowH * 0.5f - 1.1f;
					CanvasRenderer.fillRoundRect(g, barX, barY, barW, 2.2f, 1.1f, 0x2CFFFFFF);
					CanvasRenderer.fillRoundRect(g, barX, barY, Math.max(2.2f, barW * (e.pct() / 100.0f)), 2.2f, 1.1f, col);
				}
			}
		} else {
			float slotW = showPct ? 33.0f : 18.0f;
			float startX = 7.0f;
			for (int i = 0; i < entries.size(); i++) {
				ArmorEntry e = entries.get(i);
				float sx = startX + i * slotW;
				if (e.stack().isEmpty()) {
					CanvasRenderer.fillRoundRect(g, sx + 2.0f, 6.0f, 8.0f, 8.0f, 2.5f, 0x20FFFFFF);
					continue;
				}
				int col = durabilityColor(e.pct());
				if (showPct) {
					String txt = Math.round(e.pct()) + "%";
					CanvasRenderer.drawTextVerticallyCentered(g, pctFont, txt, sx + 13.0f, 0, h, col);
				} else if (showBar) {
					float barX = sx + 0.5f;
					float barW = 11.0f;
					float barY = h - 4.4f;
					CanvasRenderer.fillRoundRect(g, barX, barY, barW, 2.0f, 1.0f, 0x2CFFFFFF);
					CanvasRenderer.fillRoundRect(g, barX, barY, Math.max(2.0f, barW * (e.pct() / 100.0f)), 2.0f, 1.0f, col);
				}
			}
		}

		g.dispose();

		NativeImage ni = texture.getPixels();
		if (ni != null) {
			int len = pixels.length;
			for (int i = 0; i < len; i++) {
				int argb = pixels[i];
				abgrBuffer[i] = (argb & 0xFF00FF00) | ((argb & 0xFF) << 16) | ((argb >>> 16) & 0xFF);
			}
			var buf = ni.getPixelBytes();
			buf.rewind();
			buf.asIntBuffer().put(abgrBuffer, 0, len);
			texture.upload();
		}
	}

	private static int durabilityColor(float pct) {
		if (pct <= 12.0f) return 0xFFFF5E54;
		if (pct <= 30.0f) return 0xFFFFAE34;
		return 0xFFFFFFFF;
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.ArmorHudModule mod = MehrVisualsClient.getModuleManager().getArmorHudModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(cachedH * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.ArmorHudModule mod = MehrVisualsClient.getModuleManager().getArmorHudModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.ArmorHudModule mod = MehrVisualsClient.getModuleManager().getArmorHudModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

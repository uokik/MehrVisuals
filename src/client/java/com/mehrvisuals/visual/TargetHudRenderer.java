package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.ClickGuiScreen;
import com.mehrvisuals.gui.render.CanvasRenderer;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.gui.render.Icons;
import com.mehrvisuals.gui.render.LiquidGlassRenderer;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mehrvisuals.module.impl.ClickGuiModule;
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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.util.Locale;

public final class TargetHudRenderer {
	private static final Identifier HUD_TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "target_hud_canvas");
	private static final int MAX_W = 196;
	private static final int MAX_H = 66;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private static LivingEntity lastTarget;
	private static long lastTargetMs;
	private static float animatedHp = -1.0f;
	private static float ghostHp = -1.0f;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private TargetHudRenderer() {
	}

	public static void setTarget(LivingEntity entity) {
		if (entity != null && entity.isAlive()) {
			if (lastTarget != entity) {
				animatedHp = entity.getHealth();
				ghostHp = entity.getHealth();
			}
			lastTarget = entity;
			lastTargetMs = System.currentTimeMillis();
		}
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
		texture = new DynamicTexture(() -> "mehrvisuals_targethud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(HUD_TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = TargetHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.TargetHudModule mod = MehrVisualsClient.getModuleManager().getTargetHudModule();
		Minecraft mc = Minecraft.getInstance();
		if (!mod.isEnabled() || mc.player == null) {
			hudAlpha = 0.0f;
			return null;
		}

		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		if (mc.crosshairPickEntity instanceof LivingEntity living && living.isAlive()) {
			setTarget(living);
		}

		boolean preview = mc.gui.screen() instanceof ClickGuiScreen;
		LivingEntity target = preview ? mc.player : lastTarget;
		boolean active = preview || (target != null && target.isAlive() && System.currentTimeMillis() - lastTargetMs < 4000L);

		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || target == null) {
			return null;
		}

		ensureInit();

		float maxHp = Math.max(1.0f, target.getMaxHealth());
		float hp = Math.max(0.0f, Math.min(maxHp, target.getHealth()));
		if (animatedHp < 0.0f) {
			animatedHp = hp;
			ghostHp = hp;
		} else {
			animatedHp = ColorUtil.smoothStep(animatedHp, hp, 16.0f, dt);
			ghostHp = ColorUtil.smoothStep(ghostHp, hp, 4.5f, dt);
		}

		String layout = mod.layout.getValue();
		float scale = mod.scale.getFloat();
		int w = getLogicalWidth(layout);
		int h = getLogicalHeight(layout);
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], w * scale, h * scale, 10.0f * scale
		);

		return new HudGlassComposer.PreparedHud(0, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			redrawTargetTexture(mc, target, mod, preview, hp, maxHp, w, h, merged);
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

			if (mod.showArmor.getValue() && "Glass Card".equals(layout) && hudAlpha > 0.6f) {
				int ax = 9;
				int ay = 34;
				EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
				for (EquipmentSlot slot : slots) {
					ItemStack stack = target.getItemBySlot(slot);
					if (!stack.isEmpty()) {
						gfx.item(stack, ax, ay);
						ax += 16;
					}
				}
			}

			gfx.pose().popMatrix();
		});
	}

	private static void redrawTargetTexture(
		Minecraft mc, LivingEntity target, VisualPresetModules.TargetHudModule mod,
		boolean preview, float hp, float maxHp, int w, int h, boolean merged
	) {
		String layout = mod.layout.getValue();
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

		if (!merged) {
			for (int i = 3; i >= 1; i--) {
				CanvasRenderer.fillRoundRect(g, -i * 0.8f, -i * 0.3f + 1.2f, w + i * 1.6f, h + i * 1.6f, 10 + i * 0.4f,
					ColorUtil.setAlpha(0x000000, (4 - i) * 4));
			}
			g.setComposite(AlphaComposite.Clear);
			g.fill(CanvasRenderer.roundClip(0, 0, w, h, 10));
			g.setComposite(AlphaComposite.SrcOver);

			CanvasRenderer.drawLiquidGlass(g, 0, 0, w, h, 10, preview, 1.0f);
		}

		// Header row: clean frosted glass avatar + crisp white Name | dist + glass [HP]
		int textStartX = 10;
		if (!"Minimal".equals(layout)) {
			CanvasRenderer.fillRoundRect(g, 9, 5, 13, 13, 4.0f, 0x26FFFFFF);
			CanvasRenderer.strokeRoundRect(g, 9, 5, 13, 13, 4.0f, 0.65f, 0x40FFFFFF);
			Icons.drawUser(g, 15.5f, 11.5f, 3.4f, 0xFFFFFFFF);
			textStartX = 27;
		}

		String hpStr = String.format(Locale.ROOT, "%.1f HP", hp);
		float hpW = CanvasRenderer.textWidth(g, fontBold.deriveFont(6.8f), hpStr) + 8;

		double dist = mc.player.distanceTo(target);
		String distStr = String.format(Locale.ROOT, "|  %.1fm", dist);
		float distW = "Minimal".equals(layout) ? 0.0f : CanvasRenderer.textWidth(g, fontReg.deriveFont(6.8f), distStr) + 5;

		String name = CanvasRenderer.trimText(g, fontBold.deriveFont(8.0f), target.getName().getString(), w - textStartX - hpW - distW - 14);
		CanvasRenderer.drawTextVerticallyCentered(g, fontBold.deriveFont(8.0f), name, textStartX, 4, 15, 0xFFFFFFFF);
		if (!"Minimal".equals(layout)) {
			float nameW = CanvasRenderer.textWidth(g, fontBold.deriveFont(8.0f), name);
			CanvasRenderer.drawTextVerticallyCentered(g, fontReg.deriveFont(6.8f), distStr, textStartX + nameW + 5, 4.5f, 15, 0xD4FFFFFF);
		}

		CanvasRenderer.fillRoundRect(g, w - hpW - 8, 6, hpW, 11, 4.0f, 0x28FFFFFF);
		CanvasRenderer.strokeRoundRect(g, w - hpW - 8, 6, hpW, 11, 4.0f, 0.65f, 0x42FFFFFF);
		CanvasRenderer.drawTextCentered(g, fontBold.deriveFont(6.8f), hpStr, w - hpW - 8, 6, hpW, 11, 0xFFFFFFFF);

		g.setColor(CanvasRenderer.color(0x28FFFFFF));
		g.fill(new java.awt.geom.Rectangle2D.Float(0, 22, w, 1));

		int barY = "Minimal".equals(layout) ? 26 : 28;
		int barX = 9;
		int barW = w - 18;
		float hpRatio = Math.max(0.0f, Math.min(1.0f, animatedHp / maxHp));
		float ghostRatio = Math.max(hpRatio, Math.min(1.0f, ghostHp / maxHp));

		CanvasRenderer.fillRoundRect(g, barX, barY, barW, 3.0f, 1.5f, 0x2CFFFFFF);
		if (ghostRatio > hpRatio + 0.005f) {
			CanvasRenderer.fillRoundRect(g, barX, barY, Math.max(3.0f, barW * ghostRatio), 3.0f, 1.5f, 0x60FFFFFF);
		}
		CanvasRenderer.fillRoundRect(g, barX, barY, Math.max(3.0f, barW * hpRatio), 3.0f, 1.5f, 0xFFFFFFFF);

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

	private static int getLogicalWidth(String layout) {
		return "Minimal".equals(layout) ? 136 : ("Compact".equals(layout) ? 156 : 174);
	}

	private static int getLogicalHeight(String layout) {
		return "Minimal".equals(layout) ? 33 : ("Compact".equals(layout) ? 37 : 52);
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.TargetHudModule mod = MehrVisualsClient.getModuleManager().getTargetHudModule();
		String layout = mod.layout.getValue();
		float scale = mod.scale.getFloat();
		int sw = Math.round(getLogicalWidth(layout) * scale);
		int sh = Math.round(getLogicalHeight(layout) * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.TargetHudModule mod = MehrVisualsClient.getModuleManager().getTargetHudModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.TargetHudModule mod = MehrVisualsClient.getModuleManager().getTargetHudModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

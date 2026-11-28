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
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PotionEffectsHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "potions_hud_canvas");
	private static final int MAX_W = 190;
	private static final int MAX_H = 220;
	private static final int PAD = 6;
	private static final int SCALE = 4;
	private static final int ROW_H = 20;
	private static final int PILL_GAP = 4;

	private record PotionRow(
		Identifier effectId,
		String label,
		String timer,
		float progressFrac,
		int colorRgb,
		boolean expiringSoon
	) {}

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static final Map<Identifier, BufferedImage> SPRITE_CACHE = new HashMap<>();
	private static final Map<String, Integer> MAX_SEEN_TICKS = new HashMap<>();
	private static final List<PotionRow> CURRENT_ROWS = new ArrayList<>();

	private static String lastSignature = "";
	private static boolean lastMerged = false;
	private static int cachedW = 128;
	private static int cachedH = 44;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private PotionEffectsHudRenderer() {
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
		texture = new DynamicTexture(() -> "mehrvisuals_potionshud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = PotionEffectsHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.PotionsModule mod = MehrVisualsClient.getModuleManager().getPotionsModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		if (mc.level == null) {
			MAX_SEEN_TICKS.clear();
		}

		boolean inClickGui = mc.gui.screen() instanceof ClickGuiScreen;
		List<PotionRow> rows = collectRows(mc, mod, inClickGui);
		boolean active = mod.isEnabled() && mc.player != null && !rows.isEmpty();

		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || mc.player == null) {
			return null;
		}

		ensureInit();

		boolean pillsMode = "Pills".equals(mod.layout.getValue());
		boolean showTimer = mod.showTimer.getValue();

		StringBuilder sigBuilder = new StringBuilder();
		sigBuilder.append(pillsMode).append('|').append(showTimer);
		for (PotionRow r : rows) {
			sigBuilder.append('|').append(r.effectId()).append(':').append(r.label())
				.append(':').append(r.timer()).append(':').append(Math.round(r.progressFrac() * 20));
		}
		String sig = sigBuilder.toString();

		if (!sig.equals(lastSignature)) {
			lastSignature = sig;
			CURRENT_ROWS.clear();
			CURRENT_ROWS.addAll(rows);
			redrawTexture(CURRENT_ROWS, pillsMode, showTimer, lastMerged);
		}

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		List<LiquidGlassRenderer.ClusterBox> boxes = new ArrayList<>();
		if (pillsMode) {
			for (int i = 0; i < CURRENT_ROWS.size(); i++) {
				int ry = i * (ROW_H + PILL_GAP);
				if (ry + ROW_H > MAX_H) break;
				boxes.add(new LiquidGlassRenderer.ClusterBox(
					bounds[0], bounds[1] + ry * scale, cachedW * scale, ROW_H * scale, ROW_H * 0.5f * scale
				));
			}
		} else {
			float cornerR = CURRENT_ROWS.size() <= 1 ? ROW_H * 0.5f : 10.5f;
			boxes.add(new LiquidGlassRenderer.ClusterBox(
				bounds[0], bounds[1], cachedW * scale, cachedH * scale, cornerR * scale
			));
		}

		return new HudGlassComposer.PreparedHud(4, boxes, hudAlpha, (gfx, merged, offX, offY) -> {
			if (merged != lastMerged) {
				lastMerged = merged;
				redrawTexture(CURRENT_ROWS, pillsMode, showTimer, merged);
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
			gfx.pose().popMatrix();
		});
	}

	private static List<PotionRow> collectRows(Minecraft mc, VisualPresetModules.PotionsModule mod, boolean inClickGui) {
		List<PotionRow> rows = new ArrayList<>();
		if (mc.player == null) return rows;

		boolean hideAmbient = mod.hideAmbient.getValue();
		List<MobEffectInstance> sorted = new ArrayList<>(mc.player.getActiveEffects());
		sorted.sort(Comparator.comparingInt(MobEffectInstance::getDuration).reversed());

		for (MobEffectInstance inst : sorted) {
			if (hideAmbient && inst.isAmbient()) {
				continue;
			}
			var holder = inst.getEffect();
			MobEffect effect = holder.value();
			Identifier id = holder.unwrapKey().map(ResourceKey::identifier)
				.orElse(Identifier.withDefaultNamespace("speed"));
			String name = effect.getDisplayName().getString();
			String ampStr = inst.getAmplifier() > 0 ? (" " + toRoman(inst.getAmplifier() + 1)) : "";
			String label = name + ampStr;

			String timer;
			float frac;
			if (inst.isInfiniteDuration()) {
				timer = "\u221E";
				frac = 1.0f;
			} else {
				int dur = Math.max(0, inst.getDuration());
				String mapKey = id.toString() + ":" + inst.getAmplifier();
				int maxDur = MAX_SEEN_TICKS.merge(mapKey, dur, Math::max);
				frac = maxDur > 0 ? Math.max(0.0f, Math.min(1.0f, dur / (float) maxDur)) : 1.0f;
				int totalSec = (dur + 19) / 20;
				int mins = totalSec / 60;
				int secs = totalSec % 60;
				timer = mins + ":" + (secs < 10 ? "0" : "") + secs;
			}
			boolean expiringSoon = !inst.isInfiniteDuration() && inst.getDuration() <= 200;
			rows.add(new PotionRow(id, label, timer, frac, effect.getColor() & 0x00FFFFFF, expiringSoon));
			if (rows.size() >= 8) break;
		}

		if (rows.isEmpty() && inClickGui && mod.isEnabled()) {
			rows.add(new PotionRow(Identifier.withDefaultNamespace("speed"), "Speed II", "2:45", 0.72f, 0x33EBFF, false));
			rows.add(new PotionRow(Identifier.withDefaultNamespace("regeneration"), "Regeneration I", "0:38", 0.42f, 0xCD5CAB, false));
		}
		return rows;
	}

	private static void redrawTexture(List<PotionRow> rows, boolean pillsMode, boolean showTimer, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.translate(PAD, PAD);

		Font nameFont = fontBold.deriveFont(7.1f);
		Font timerFont = fontReg.deriveFont(6.6f);

		float maxRowTextW = 0.0f;
		float maxTimerW = 0.0f;
		for (PotionRow r : rows) {
			maxRowTextW = Math.max(maxRowTextW, CanvasRenderer.textWidth(g, nameFont, CanvasRenderer.trimText(g, nameFont, r.label(), 108.0f)));
			if (showTimer) {
				maxTimerW = Math.max(maxTimerW, CanvasRenderer.textWidth(g, timerFont, r.timer()));
			}
		}

		int contentPadY = pillsMode ? 0 : (rows.size() <= 1 ? 0 : 3);
		int totalW = Math.max(92, Math.min(MAX_W, Math.round(24.0f + maxRowTextW + (showTimer ? 16.0f + maxTimerW : 8.0f))));
		int totalH = pillsMode
			? Math.min(MAX_H, rows.size() * ROW_H + Math.max(0, rows.size() - 1) * PILL_GAP)
			: Math.min(MAX_H, rows.size() * ROW_H + contentPadY * 2);

		cachedW = totalW;
		cachedH = totalH;

		if (!pillsMode && !merged) {
			float cornerR = rows.size() <= 1 ? ROW_H * 0.5f : 10.5f;
			for (int i = 3; i >= 1; i--) {
				CanvasRenderer.fillRoundRect(g, -i * 0.8f, -i * 0.3f + 1.0f, totalW + i * 1.6f, totalH + i * 1.6f,
					cornerR + i * 0.5f, ColorUtil.setAlpha(0x000000, (4 - i) * 4));
			}
			g.setComposite(AlphaComposite.Clear);
			g.fill(CanvasRenderer.roundClip(0, 0, totalW, totalH, cornerR));
			g.setComposite(AlphaComposite.SrcOver);

			CanvasRenderer.drawLiquidGlass(g, 0, 0, totalW, totalH, cornerR, false, 1.0f);
		}

		for (int idx = 0; idx < rows.size(); idx++) {
			PotionRow row = rows.get(idx);
			int ry = pillsMode ? idx * (ROW_H + PILL_GAP) : (contentPadY + idx * ROW_H);
			if (ry + ROW_H > totalH) break;

			if (pillsMode && !merged) {
				for (int i = 3; i >= 1; i--) {
					CanvasRenderer.fillRoundRect(g, -i * 0.8f, ry - i * 0.3f + 1.0f, totalW + i * 1.6f, ROW_H + i * 1.6f,
						(ROW_H + i * 1.6f) * 0.5f, ColorUtil.setAlpha(0x000000, (4 - i) * 4));
				}
				g.setComposite(AlphaComposite.Clear);
				g.fill(CanvasRenderer.roundClip(0, ry, totalW, ROW_H, ROW_H * 0.5f));
				g.setComposite(AlphaComposite.SrcOver);
				CanvasRenderer.drawLiquidGlass(g, 0, ry, totalW, ROW_H, ROW_H * 0.5f, false, 1.0f);
			}

			// Circular progress ring + sprite icon
			float iconCx = 12.0f;
			float iconCy = ry + ROW_H * 0.5f;
			float ringR = 6.8f;

			g.setColor(CanvasRenderer.color(ColorUtil.setAlpha(row.colorRgb(), 64)));
			g.setStroke(new BasicStroke(1.25f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.draw(new Ellipse2D.Float(iconCx - ringR, iconCy - ringR, ringR * 2.0f, ringR * 2.0f));

			g.setColor(CanvasRenderer.color(ColorUtil.setAlpha(row.colorRgb(), 235)));
			g.draw(new Arc2D.Float(iconCx - ringR, iconCy - ringR, ringR * 2.0f, ringR * 2.0f, 90, -360.0f * row.progressFrac(), Arc2D.OPEN));

			BufferedImage sprite = loadEffectSprite(row.effectId());
			if (sprite != null) {
				g.drawImage(sprite, Math.round(iconCx - 4.5f), Math.round(iconCy - 4.5f), 9, 9, null);
			} else {
				Icons.drawPotionFlask(g, iconCx, iconCy, 3.6f, 0xFF000000 | row.colorRgb());
			}

			float textX = 23.0f;
			String clippedLabel = CanvasRenderer.trimText(g, nameFont, row.label(), totalW - textX - (showTimer ? maxTimerW + 12.0f : 8.0f));
			CanvasRenderer.drawTextVerticallyCentered(g, nameFont, clippedLabel, textX, ry, ROW_H, 0xFFFFFFFF);

			if (showTimer) {
				int tCol = row.expiringSoon() ? 0xFFFF6961 : 0xD2E2EAF4;
				float tw = CanvasRenderer.textWidth(g, timerFont, row.timer());
				CanvasRenderer.drawTextVerticallyCentered(g, timerFont, row.timer(), totalW - 8.5f - tw, ry, ROW_H, tCol);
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

	private static BufferedImage loadEffectSprite(Identifier effectId) {
		return SPRITE_CACHE.computeIfAbsent(effectId, id -> {
			Identifier tex = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/mob_effect/" + id.getPath() + ".png");
			try {
				var opt = Minecraft.getInstance().getResourceManager().getResource(tex);
				if (opt.isPresent()) {
					try (InputStream is = opt.get().open()) {
						return ImageIO.read(is);
					}
				}
			} catch (Exception ignored) {
			}
			return null;
		});
	}

	private static String toRoman(int n) {
		return switch (n) {
			case 1 -> "I";
			case 2 -> "II";
			case 3 -> "III";
			case 4 -> "IV";
			case 5 -> "V";
			default -> Integer.toString(n);
		};
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.PotionsModule mod = MehrVisualsClient.getModuleManager().getPotionsModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(cachedH * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.PotionsModule mod = MehrVisualsClient.getModuleManager().getPotionsModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.PotionsModule mod = MehrVisualsClient.getModuleManager().getPotionsModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

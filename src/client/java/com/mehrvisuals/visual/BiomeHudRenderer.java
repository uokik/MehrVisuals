package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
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
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import java.awt.AlphaComposite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.util.Locale;

public final class BiomeHudRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "biome_hud_canvas");
	private static final int MAX_W = 280;
	private static final int PILL_H = 19;
	private static final int PAD = 6;
	private static final int SCALE = 4;

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static String lastSignature = "";
	private static boolean lastMerged = false;
	private static int cachedW = 112;
	private static float hudAlpha = 0.0f;
	private static long lastNanos = System.nanoTime();

	private BiomeHudRenderer() {
	}

	private static void ensureInit() {
		if (image != null) {
			return;
		}
		int pw = (MAX_W + PAD * 2) * SCALE;
		int ph = (PILL_H + PAD * 2) * SCALE;
		image = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
		abgrBuffer = new int[pw * ph];
		texture = new DynamicTexture(() -> "mehrvisuals_biomehud", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = BiomeHudRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static HudGlassComposer.PreparedHud prepareHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		VisualPresetModules.BiomeModule mod = MehrVisualsClient.getModuleManager().getBiomeModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		boolean active = mod.isEnabled() && mc.player != null && mc.level != null;
		hudAlpha = ColorUtil.smoothStep(hudAlpha, active ? 1.0f : 0.0f, 12.0f, dt);
		if (hudAlpha <= 0.02f || mc.player == null || mc.level == null) {
			return null;
		}

		ensureInit();

		Holder<Biome> biomeHolder = mc.level.getBiome(mc.player.blockPosition());
		Identifier biomeId = biomeHolder.unwrapKey().map(ResourceKey::identifier).orElse(Identifier.withDefaultNamespace("plains"));
		String dimPath = mc.level.dimension().identifier().getPath();
		boolean showDim = mod.showDimension.getValue();
		String sig = biomeId + "|" + dimPath + "|" + showDim;

		float scale = mod.scale.getFloat();
		int[] bounds = getScreenBounds(mcGraphics.guiWidth(), mcGraphics.guiHeight());
		LiquidGlassRenderer.ClusterBox box = new LiquidGlassRenderer.ClusterBox(
			bounds[0], bounds[1], cachedW * scale, PILL_H * scale, PILL_H * 0.5f * scale
		);

		return new HudGlassComposer.PreparedHud(6, java.util.List.of(box), hudAlpha, (gfx, merged, offX, offY) -> {
			if (!sig.equals(lastSignature) || merged != lastMerged) {
				lastSignature = sig;
				lastMerged = merged;
				String biomeName = resolveBiomeName(biomeId);
				String dimName = showDim ? resolveDimensionName(dimPath) : "";
				int accent = pickBiomeAccent(biomeId.getPath(), dimPath);
				redrawTexture(biomeName, dimName, accent, merged);
			}
			int[] b = getScreenBounds(gfx.guiWidth(), gfx.guiHeight());
			gfx.pose().pushMatrix();
			gfx.pose().translate(b[0] + offX, b[1] + offY);
			gfx.pose().scale(scale, scale);

			int tint = ColorUtil.withAlpha(0xFFFFFFFF, hudAlpha);
			GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			((GuiGraphicsExtractorAccessor) gfx).invokeInnerBlit(
				RenderPipelines.GUI_TEXTURED, texture.getTextureView(), sampler,
				-PAD, -PAD, MAX_W + PAD, PILL_H + PAD,
				0.0f, 1.0f, 0.0f, 1.0f, tint
			);
			gfx.pose().popMatrix();
		});
	}

	private static void redrawTexture(String biomeName, String dimName, int accentRgb, boolean merged) {
		Graphics2D g = image.createGraphics();
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setComposite(AlphaComposite.SrcOver);
		g.scale(SCALE, SCALE);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.translate(PAD, PAD);

		Font nameFont = fontBold.deriveFont(7.3f);
		Font dimFont = fontReg.deriveFont(6.8f);

		String clippedBiome = CanvasRenderer.trimText(g, nameFont, biomeName, 148.0f);
		float biomeW = CanvasRenderer.textWidth(g, nameFont, clippedBiome);
		float dimW = dimName.isEmpty() ? 0.0f : CanvasRenderer.textWidth(g, dimFont, dimName);

		float totalW = 10.0f + 12.0f + biomeW; // left pad + leaf icon + biome
		if (!dimName.isEmpty()) {
			totalW += 13.0f + dimW;
		}
		totalW += 10.0f;

		int w = Math.max(76, Math.min(MAX_W, Math.round(totalW)));
		cachedW = w;

		if (!merged) {
			for (int i = 3; i >= 1; i--) {
				CanvasRenderer.fillRoundRect(g, -i * 0.8f, -i * 0.3f + 1.0f, w + i * 1.6f, PILL_H + i * 1.6f,
					(PILL_H + i * 1.6f) * 0.5f, ColorUtil.setAlpha(0x000000, (4 - i) * 4));
			}
			g.setComposite(AlphaComposite.Clear);
			g.fill(CanvasRenderer.roundClip(0, 0, w, PILL_H, PILL_H * 0.5f));
			g.setComposite(AlphaComposite.SrcOver);

			CanvasRenderer.drawLiquidGlass(g, 0, 0, w, PILL_H, PILL_H * 0.5f, false, 1.0f);
		}

		// Subtle colored climate glow behind leaf icon
		CanvasRenderer.fillCircle(g, 12.2f, PILL_H * 0.5f, 5.2f, ColorUtil.setAlpha(accentRgb, 52));
		Icons.drawLeaf(g, 12.2f, PILL_H * 0.5f, 3.6f, 0xFF000000 | accentRgb);

		float curX = 22.0f;
		CanvasRenderer.drawTextVerticallyCentered(g, nameFont, clippedBiome, curX, 0, PILL_H, 0xFFFFFFFF);
		curX += biomeW;

		if (!dimName.isEmpty()) {
			g.setColor(CanvasRenderer.color(0x36FFFFFF));
			g.fill(new Rectangle2D.Float(curX + 6.0f, 5.5f, 0.75f, PILL_H - 11.0f));
			curX += 13.0f;
			CanvasRenderer.drawTextVerticallyCentered(g, dimFont, dimName, curX, 0, PILL_H, 0xCBD8E4F2);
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

	private static String resolveBiomeName(Identifier id) {
		String key = "biome." + id.getNamespace() + "." + id.getPath();
		String translated = Component.translatable(key).getString();
		if (!translated.equals(key)) {
			return translated;
		}
		String[] words = id.getPath().split("_");
		StringBuilder sb = new StringBuilder();
		for (String w : words) {
			if (w.isEmpty()) continue;
			if (!sb.isEmpty()) sb.append(' ');
			sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
		}
		return sb.toString();
	}

	private static String resolveDimensionName(String path) {
		return switch (path) {
			case "overworld" -> "Overworld";
			case "the_nether" -> "Nether";
			case "the_end" -> "The End";
			default -> {
				String[] words = path.split("_");
				StringBuilder sb = new StringBuilder();
				for (String w : words) {
					if (w.isEmpty()) continue;
					if (!sb.isEmpty()) sb.append(' ');
					sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
				}
				yield sb.toString();
			}
		};
	}

	private static int pickBiomeAccent(String path, String dim) {
		if ("the_nether".equals(dim) || path.contains("nether") || path.contains("crimson") || path.contains("basalt")) {
			return path.contains("warped") ? 0x2EE6D6 : (path.contains("soul") ? 0x5AC8FA : 0xFF6B4A);
		}
		if ("the_end".equals(dim) || path.contains("end")) {
			return 0xC882FF;
		}
		if (path.contains("cherry") || path.contains("blossom")) return 0xFF7EB6;
		if (path.contains("snow") || path.contains("frozen") || path.contains("ice") || path.contains("peaks")) return 0x70D7FF;
		if (path.contains("desert") || path.contains("badlands") || path.contains("savanna")) return 0xFFB340;
		if (path.contains("ocean") || path.contains("river") || path.contains("beach")) return 0x4DA6FF;
		if (path.contains("mushroom")) return 0xBF5AF2;
		return 0x4CD97B;
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.BiomeModule mod = MehrVisualsClient.getModuleManager().getBiomeModule();
		float scale = mod.scale.getFloat();
		int sw = Math.round(cachedW * scale);
		int sh = Math.round(PILL_H * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.BiomeModule mod = MehrVisualsClient.getModuleManager().getBiomeModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.BiomeModule mod = MehrVisualsClient.getModuleManager().getBiomeModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		mod.posY.setValue(ny);
	}
}

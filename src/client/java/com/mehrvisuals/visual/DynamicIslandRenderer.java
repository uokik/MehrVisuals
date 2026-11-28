package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.ClickGuiScreen;
import com.mehrvisuals.gui.render.CanvasRenderer;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.mixin.GuiGraphicsExtractorAccessor;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public final class DynamicIslandRenderer {
	private static final Identifier TEX_ID = Identifier.fromNamespaceAndPath(MehrVisualsClient.MOD_ID, "dynamic_island_canvas");
	private static final int MAX_W = 266;
	private static final int MAX_H = 90;
	private static final int PAD = 12;
	private static final float EAR_R = 8.5f;
	private static final int SCALE = 3;
	private static final long DURABILITY_COOLDOWN_MS = 25000L;
	private static final long MUSIC_CHANGE_EXPAND_MS = 3800L;
	private static final long PAUSED_HIDE_DELAY_MS = 20000L;
	private static final long HOVER_GRACE_MS = 140L;

	private enum DisplayState {
		IDLE,
		MUSIC_COMPACT,
		MUSIC_EXPANDED,
		SCREENSHOT,
		DURABILITY
	}

	private static BufferedImage image;
	private static int[] pixels;
	private static int[] abgrBuffer;
	private static DynamicTexture texture;
	private static Font fontReg;
	private static Font fontBold;

	private static DisplayState activeAlert = DisplayState.IDLE;
	private static DisplayState currState = DisplayState.IDLE;
	private static DisplayState outgoingState = DisplayState.IDLE;
	private static float currAlpha = 0.0f;
	private static float outgoingAlpha = 0.0f;
	private static long alertStartMs = 0L;
	private static long alertDurationMs = 4000L;

	private static BufferedImage screenshotThumb;
	private static String screenshotDims = "";

	private static ItemStack durabilityStack = ItemStack.EMPTY;
	private static String durabilityItemName = "";
	private static float durabilityPct = 100.0f;
	private static final Map<String, Long> WARNED_TIMESTAMPS = new HashMap<>();

	// Media playback UI animation tracking
	private static String lastTrackKey = "";
	private static long musicExpandUntilMs = 0L;
	private static long trackChangeMs = 0L;
	private static long lastPlayingMs = 0L;
	private static MediaIntegrationService.MediaTrack cachedRenderTrack;
	private static float waveActivity = 0.0f;
	private static float pauseArtScale = 1.0f;
	private static float wavePhase = 0.0f;

	// MacBook-like interactive hover, click, & seek scrubbing state
	private static boolean mouseHoverActive = false;
	private static long lastHoverMs = 0L;
	private static boolean seekingWithMouse = false;
	private static float seekPreviewFrac = 0.0f;
	private static long lastLiveSeekMs = 0L;
	private static int hoveredControl = -1; // -1=none, 0=prev, 1=play, 2=next, 3=seekbar
	private static final float[] ctrlHoverAnim = new float[3];
	private static final float[] ctrlPressAnim = new float[3];
	private static float seekBarHoverAnim = 0.0f;

	// Subpixel Spring-damper physics (MacBook Pro Notch / Alcove fluid bounce)
	private static float curW = 98.0f;
	private static float curH = 17.0f;
	private static float curCornerR = 9.0f;
	private static float velW = 0.0f;
	private static float velH = 0.0f;
	private static float velCornerR = 0.0f;
	private static float islandAlpha = 0.0f;
	private static float animGaugePct = 0.0f;
	private static long lastNanos = System.nanoTime();

	private DynamicIslandRenderer() {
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
		texture = new DynamicTexture(() -> "mehrvisuals_dynamicisland", pw, ph, false);
		Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);

		fontReg = loadTtf("/assets/mehrvisuals/font/poppins_medium.ttf", new Font(Font.SANS_SERIF, Font.PLAIN, 10));
		fontBold = loadTtf("/assets/mehrvisuals/font/poppins_semibold.ttf", new Font(Font.SANS_SERIF, Font.BOLD, 10));
		MediaIntegrationService.startIfNeeded();
	}

	private static Font loadTtf(String path, Font fallback) {
		try (InputStream is = DynamicIslandRenderer.class.getResourceAsStream(path)) {
			if (is != null) return Font.createFont(Font.TRUETYPE_FONT, is);
		} catch (Exception ignored) {
		}
		return fallback;
	}

	public static void onScreenshot(NativeImage nativeImg) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		if (!mod.isEnabled() || !mod.screenshotAlert.getValue() || nativeImg == null) {
			return;
		}
		int srcW = nativeImg.getWidth();
		int srcH = nativeImg.getHeight();
		if (srcW <= 0 || srcH <= 0) {
			return;
		}

		int thumbW = 192;
		int thumbH = 108;
		BufferedImage thumb = new BufferedImage(thumbW, thumbH, BufferedImage.TYPE_INT_ARGB);
		int[] tPixels = ((DataBufferInt) thumb.getRaster().getDataBuffer()).getData();
		for (int y = 0; y < thumbH; y++) {
			int sy = Math.min(srcH - 1, (y * srcH) / thumbH);
			int row = y * thumbW;
			for (int x = 0; x < thumbW; x++) {
				int sx = Math.min(srcW - 1, (x * srcW) / thumbW);
				int argb = nativeImg.getPixel(sx, sy);
				tPixels[row + x] = 0xFF000000 | (argb & 0x00FFFFFF);
			}
		}

		screenshotThumb = thumb;
		screenshotDims = srcW + " \u00D7 " + srcH;
		activeAlert = DisplayState.SCREENSHOT;
		alertStartMs = System.currentTimeMillis();
		alertDurationMs = Math.round(mod.duration.getValue() * 1000.0);
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		if (!mod.isEnabled() || client.player == null || client.level == null) {
			if (client.level == null) {
				WARNED_TIMESTAMPS.clear();
				activeAlert = DisplayState.IDLE;
				currState = DisplayState.IDLE;
				outgoingState = DisplayState.IDLE;
				currAlpha = 0.0f;
				outgoingAlpha = 0.0f;
				seekingWithMouse = false;
				mouseHoverActive = false;
			}
			return;
		}

		if (mod.mediaPlayer.getValue()) {
			MediaIntegrationService.startIfNeeded();
		}

		long now = System.currentTimeMillis();
		if (activeAlert != DisplayState.IDLE && (now - alertStartMs) >= alertDurationMs) {
			activeAlert = DisplayState.IDLE;
		}

		if (!mod.durabilityAlert.getValue()) {
			return;
		}

		double thresholdPct = mod.threshold.getValue();
		EquipmentSlot[] slots = {
			EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND
		};

		for (EquipmentSlot slot : slots) {
			ItemStack stack = client.player.getItemBySlot(slot);
			String key = slot.getName();
			if (stack.isEmpty() || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
				WARNED_TIMESTAMPS.remove(key);
				continue;
			}

			int max = stack.getMaxDamage();
			int left = Math.max(0, max - stack.getDamageValue());
			float pct = (left * 100.0f) / max;

			if (pct > thresholdPct + 2.0) {
				WARNED_TIMESTAMPS.remove(key);
				continue;
			}

			if (pct <= thresholdPct) {
				Long prevWarn = WARNED_TIMESTAMPS.get(key);
				if (prevWarn == null || (now - prevWarn) > DURABILITY_COOLDOWN_MS) {
					WARNED_TIMESTAMPS.put(key, now);
					if (activeAlert == DisplayState.SCREENSHOT && (now - alertStartMs) < 1200L) {
						continue;
					}
					durabilityStack = stack.copy();
					durabilityItemName = stack.getHoverName().getString();
					durabilityPct = pct;
					animGaugePct = 0.0f;
					activeAlert = DisplayState.DURABILITY;
					alertStartMs = now;
					alertDurationMs = Math.round(mod.duration.getValue() * 1000.0);
					break;
				}
			}
		}
	}

	// =========================================================================
	// HUD Pass (when no Screen is open) & Screen Overlay Pass (on top of GUIs)
	// =========================================================================

	public static void renderHud(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != null) {
			return;
		}
		renderInternal(mcGraphics, -1.0, -1.0, false);
	}

	private static boolean isAllowedScreen(Screen screen) {
		return screen instanceof ClickGuiScreen || screen instanceof IslandCursorScreen;
	}

	public static void renderScreenOverlay(Screen screen, GuiGraphicsExtractor mcGraphics, int mouseX, int mouseY) {
		if (!isAllowedScreen(screen)) {
			mouseHoverActive = false;
			seekingWithMouse = false;
			hoveredControl = -1;
			return;
		}
		renderInternal(mcGraphics, mouseX, mouseY, true);
	}

	private static float targetWidthFor(DisplayState s, boolean notchStyle) {
		return switch (s) {
			case SCREENSHOT -> 216.0f;
			case DURABILITY -> 202.0f;
			case MUSIC_EXPANDED -> 242.0f;
			case MUSIC_COMPACT -> notchStyle ? 152.0f : 126.0f;
			case IDLE -> notchStyle ? 98.0f : 86.0f;
		};
	}

	private static float targetHeightFor(DisplayState s, boolean notchStyle) {
		return switch (s) {
			case SCREENSHOT -> 48.0f;
			case DURABILITY -> 38.0f;
			case MUSIC_EXPANDED -> 74.0f;
			case MUSIC_COMPACT -> notchStyle ? 19.0f : 20.0f;
			case IDLE -> 17.0f;
		};
	}

	private static float targetRadiusFor(DisplayState s, boolean notchStyle) {
		return switch (s) {
			case SCREENSHOT -> notchStyle ? 15.0f : 20.0f;
			case DURABILITY -> notchStyle ? 13.5f : 18.0f;
			case MUSIC_EXPANDED -> notchStyle ? 18.0f : 22.0f;
			case MUSIC_COMPACT -> notchStyle ? 9.5f : 10.0f;
			case IDLE -> notchStyle ? 9.0f : 8.5f;
		};
	}

	private static void renderInternal(GuiGraphicsExtractor mcGraphics, double mouseX, double mouseY, boolean hasCursor) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		Minecraft mc = Minecraft.getInstance();
		long nowNanos = System.nanoTime();
		float rawDt = Math.min(0.035f, Math.max(0.0005f, (nowNanos - lastNanos) / 1_000_000_000.0f));
		lastNanos = nowNanos;

		long nowMs = System.currentTimeMillis();
		if (activeAlert != DisplayState.IDLE && (nowMs - alertStartMs) >= alertDurationMs) {
			activeAlert = DisplayState.IDLE;
		}

		MediaIntegrationService.MediaTrack liveTrack = mod.isEnabled() && mod.mediaPlayer.getValue()
			? MediaIntegrationService.getCurrentTrack()
			: null;

		if (liveTrack != null) {
			cachedRenderTrack = liveTrack;
			if (!liveTrack.key().equals(lastTrackKey)) {
				lastTrackKey = liveTrack.key();
				trackChangeMs = nowMs;
				if ("On Change".equals(mod.mediaLayout.getValue())) {
					musicExpandUntilMs = nowMs + MUSIC_CHANGE_EXPAND_MS;
				}
			}
			if (liveTrack.playing()) {
				lastPlayingMs = nowMs;
			}
		} else {
			lastTrackKey = "";
			musicExpandUntilMs = 0L;
		}

		boolean inGui = mc.gui.screen() instanceof ClickGuiScreen;
		boolean inCursorScreen = mc.gui.screen() instanceof IslandCursorScreen;
		boolean hiddenIdle = "Hidden".equals(mod.idleMode.getValue());
		boolean showMusic = liveTrack != null && (liveTrack.playing() || !hiddenIdle || (nowMs - lastPlayingMs) < PAUSED_HIDE_DELAY_MS);

		updateHoverTracking(mcGraphics.guiWidth(), mcGraphics.guiHeight(), mouseX, mouseY, hasCursor, nowMs, mod);

		DisplayState desiredState;
		if (activeAlert != DisplayState.IDLE) {
			desiredState = activeAlert;
		} else if (showMusic) {
			String mediaView = mod.mediaLayout.getValue();
			boolean wantExpanded = "Always".equals(mediaView)
				|| inCursorScreen
				|| mouseHoverActive
				|| seekingWithMouse
				|| ("On Change".equals(mediaView) && nowMs < musicExpandUntilMs);
			desiredState = wantExpanded ? DisplayState.MUSIC_EXPANDED : DisplayState.MUSIC_COMPACT;
		} else {
			desiredState = DisplayState.IDLE;
		}

		boolean visible = mod.isEnabled() && mc.player != null
			&& (desiredState != DisplayState.IDLE || !hiddenIdle || inGui);

		islandAlpha = ColorUtil.smoothStep(islandAlpha, visible ? 1.0f : 0.0f, visible ? 18.0f : 14.0f, rawDt);
		if (islandAlpha <= 0.02f || mc.player == null) {
			return;
		}

		ensureInit();

		// State transition cross-morph handling (never snaps content abruptly)
		if (desiredState != currState) {
			if (currState != DisplayState.IDLE && currAlpha > 0.05f) {
				outgoingState = currState;
				outgoingAlpha = currAlpha;
			}
			currState = desiredState;
			currAlpha = 0.0f;
		}

		boolean notchStyle = "Notch".equals(mod.style.getValue());
		float targetW = targetWidthFor(currState, notchStyle);
		float targetH = targetHeightFor(currState, notchStyle);
		float targetCornerR = targetRadiusFor(currState, notchStyle);

		// Asymmetric Apple spring-damper physics: bouncy expand, crisp cushioned collapse
		// Sub-stepped <= 10ms per step so 60Hz and 240Hz feel identical
		boolean expanding = targetH > curH + 0.5f || targetW > curW + 0.5f;
		float stiffness = expanding ? 330.0f : 310.0f;
		float damping = expanding ? 23.0f : 27.0f;
		int steps = Math.max(1, (int) Math.ceil(rawDt / 0.01f));
		float subDt = rawDt / steps;
		for (int s = 0; s < steps; s++) {
			velW += ((targetW - curW) * stiffness - velW * damping) * subDt;
			velH += ((targetH - curH) * stiffness - velH * damping) * subDt;
			velCornerR += ((targetCornerR - curCornerR) * stiffness - velCornerR * damping) * subDt;
			curW = Math.max(48.0f, Math.min(MAX_W, curW + velW * subDt));
			curH = Math.max(14.0f, Math.min(MAX_H, curH + velH * subDt));
			curCornerR = Math.max(6.0f, Math.min(26.0f, curCornerR + velCornerR * subDt));
		}

		// Outgoing content quickly tucks away & fades out BEFORE container shrinks into it
		if (outgoingState != DisplayState.IDLE) {
			outgoingAlpha = ColorUtil.smoothStep(outgoingAlpha, 0.0f, 24.0f, rawDt);
			if (outgoingAlpha <= 0.02f) {
				outgoingAlpha = 0.0f;
				outgoingState = DisplayState.IDLE;
			}
		}

		// Incoming content waits cleanly until container size matches closely in BOTH expand and collapse directions
		boolean sizeMatchedForIncoming = curW >= targetW * 0.76f && curW <= targetW * 1.26f
			&& curH >= targetH * 0.66f && curH <= Math.max(targetH * 1.55f, targetH + 11.0f);
		boolean readyForIncoming = currState != DisplayState.IDLE
			&& outgoingAlpha < 0.25f
			&& sizeMatchedForIncoming;
		if (currState != DisplayState.IDLE) {
			float targetIn = readyForIncoming ? 1.0f : 0.0f;
			currAlpha = ColorUtil.smoothStep(currAlpha, targetIn, readyForIncoming ? 17.0f : 22.0f, rawDt);
		} else {
			currAlpha = 0.0f;
			if (outgoingAlpha <= 0.02f && Math.abs(curH - targetH) < 1.5f) {
				cachedRenderTrack = liveTrack;
			}
		}

		boolean playingNow = liveTrack != null && liveTrack.playing();
		waveActivity = ColorUtil.smoothStep(waveActivity, playingNow ? 1.0f : 0.0f, playingNow ? 10.0f : 7.0f, rawDt);
		pauseArtScale = ColorUtil.smoothStep(pauseArtScale, playingNow ? 1.0f : 0.88f, 12.0f, rawDt);
		wavePhase += rawDt * (2.5f + 5.2f * waveActivity);
		animGaugePct = ColorUtil.smoothStep(animGaugePct, durabilityPct, 9.0f, rawDt);

		for (int i = 0; i < 3; i++) {
			float targetHover = (hoveredControl == i) ? 1.0f : 0.0f;
			ctrlHoverAnim[i] = ColorUtil.smoothStep(ctrlHoverAnim[i], targetHover, 18.0f, rawDt);
			ctrlPressAnim[i] = ColorUtil.smoothStep(ctrlPressAnim[i], 0.0f, 15.0f, rawDt);
		}
		float targetBarHover = (hoveredControl == 3 || seekingWithMouse) ? 1.0f : 0.0f;
		seekBarHoverAnim = ColorUtil.smoothStep(seekBarHoverAnim, targetBarHover, 16.0f, rawDt);

		float safeCornerR = Math.min(curCornerR, curH * 0.49f);

		float elapsedAlertMs = Math.max(0L, nowMs - alertStartMs);
		float timeLeftFrac = (activeAlert == DisplayState.SCREENSHOT || activeAlert == DisplayState.DURABILITY)
			? Math.max(0.0f, Math.min(1.0f, 1.0f - elapsedAlertMs / (float) Math.max(1L, alertDurationMs)))
			: 0.0f;
		float popIn = Math.min(1.0f, elapsedAlertMs / 360.0f);

		redrawIsland(curW, curH, safeCornerR, notchStyle, timeLeftFrac, popIn, nowMs);

		float scale = mod.scale.getFloat();
		int guiW = mcGraphics.guiWidth();
		int guiH = mcGraphics.guiHeight();
		float exactSw = curW * scale;
		float exactSh = curH * scale;
		float exactSx = mod.posX.getFloat() * Math.max(0.0f, guiW - exactSw);
		float exactSy = notchStyle ? 0.0f : mod.posY.getFloat() * Math.max(0.0f, guiH - exactSh);

		mcGraphics.pose().pushMatrix();
		mcGraphics.pose().translate(exactSx, exactSy);
		mcGraphics.pose().scale(scale, scale);

		int tint = ColorUtil.withAlpha(0xFFFFFFFF, islandAlpha);
		GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		((GuiGraphicsExtractorAccessor) mcGraphics).invokeInnerBlit(
			RenderPipelines.GUI_TEXTURED, texture.getTextureView(), sampler,
			-PAD, -PAD, MAX_W + PAD, MAX_H + PAD,
			0.0f, 1.0f, 0.0f, 1.0f, tint
		);

		float durabilityVis = (currState == DisplayState.DURABILITY ? currAlpha : (outgoingState == DisplayState.DURABILITY ? outgoingAlpha : 0.0f));
		if (durabilityVis > 0.78f && !durabilityStack.isEmpty()) {
			int itemX = Math.round((curW - 202.0f) * 0.5f + 11.0f);
			mcGraphics.item(durabilityStack, itemX, Math.round((curH - 16) * 0.5f));
		}

		mcGraphics.pose().popMatrix();
	}

	// =========================================================================
	// Mouse Interaction (macOS Notch hover-expand, Prev/Play/Next, Timeline Scrub)
	// =========================================================================

	private static void updateHoverTracking(
		int guiW, int guiH, double mouseX, double mouseY, boolean hasCursor,
		long nowMs, VisualPresetModules.DynamicIslandModule mod
	) {
		if (!hasCursor || mouseX < 0 || mouseY < 0) {
			mouseHoverActive = false;
			hoveredControl = -1;
			seekingWithMouse = false;
			return;
		}
		float scale = mod.scale.getFloat();
		boolean notch = "Notch".equals(mod.style.getValue());
		float exactSw = curW * scale;
		float exactSh = curH * scale;
		float exactSx = mod.posX.getFloat() * Math.max(0.0f, guiW - exactSw);
		float exactSy = notch ? 0.0f : mod.posY.getFloat() * Math.max(0.0f, guiH - exactSh);

		float lx = (float) ((mouseX - exactSx) / scale);
		float ly = (float) ((mouseY - exactSy) / scale);

		float pad = mouseHoverActive ? 4.0f : 1.0f;
		boolean inside = lx >= -pad && lx <= curW + pad && ly >= (notch ? -2.0f : -pad) && ly <= curH + pad;
		boolean farOutside = lx < -20.0f || lx > curW + 20.0f || ly < -12.0f || ly > curH + 20.0f;

		if (inside || seekingWithMouse) {
			mouseHoverActive = true;
			lastHoverMs = nowMs;
		} else if (farOutside || (nowMs - lastHoverMs) > HOVER_GRACE_MS) {
			mouseHoverActive = false;
		}

		if (currState == DisplayState.MUSIC_EXPANDED && inside) {
			hoveredControl = hitTestExpandedControl(lx, ly, Math.round(curW), Math.round(curH));
		} else if (!seekingWithMouse) {
			hoveredControl = -1;
		}
	}

	private static int hitTestExpandedControl(float lx, float ly, int w, int h) {
		if (ly >= h - 32.0f && ly <= h - 19.0f && lx >= 10.0f && lx <= w - 10.0f) {
			return 3;
		}
		if (ly >= h - 20.0f && ly <= h + 2.0f) {
			float cx = w * 0.5f;
			if (Math.abs(lx - (cx - 34.0f)) <= 13.0f) return 0;
			if (Math.abs(lx - cx) <= 15.0f) return 1;
			if (Math.abs(lx - (cx + 34.0f)) <= 13.0f) return 2;
		}
		return -1;
	}

	private static float computeSeekFrac(float lx, int w) {
		float barX = 12.0f;
		float barW = Math.max(40.0f, w - 24.0f);
		return Math.max(0.0f, Math.min(1.0f, (lx - barX) / barW));
	}

	public static boolean handleMouseClick(Screen screen, MouseButtonEvent event) {
		if (!isAllowedScreen(screen) || event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return true;
		}
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		if (!mod.isEnabled()) {
			return true;
		}

		Minecraft mc = Minecraft.getInstance();
		int guiW = mc.getWindow().getGuiScaledWidth();
		int guiH = mc.getWindow().getGuiScaledHeight();
		int[] b = getScreenBounds(guiW, guiH);
		float scale = mod.scale.getFloat();
		float lx = (float) ((event.x() - b[0]) / scale);
		float ly = (float) ((event.y() - b[1]) / scale);
		int w = Math.round(curW);
		int h = Math.round(curH);

		boolean inside = lx >= 0 && lx <= w && ly >= 0 && ly <= h;
		if (!inside) {
			return true;
		}

		if (currState == DisplayState.MUSIC_EXPANDED && currAlpha > 0.45f && cachedRenderTrack != null) {
			int hit = hitTestExpandedControl(lx, ly, w, h);
			if (hit == 0) {
				ctrlPressAnim[0] = 1.0f;
				MediaIntegrationService.previousTrack();
				return false;
			}
			if (hit == 1) {
				ctrlPressAnim[1] = 1.0f;
				MediaIntegrationService.togglePlayPause();
				return false;
			}
			if (hit == 2) {
				ctrlPressAnim[2] = 1.0f;
				MediaIntegrationService.nextTrack();
				return false;
			}
			if (hit == 3) {
				seekingWithMouse = true;
				seekPreviewFrac = computeSeekFrac(lx, w);
				return false;
			}
		}

		if (screen instanceof ClickGuiScreen) {
			return true;
		}
		return false;
	}

	public static boolean handleMouseDrag(Screen screen, MouseButtonEvent event) {
		if (!seekingWithMouse || cachedRenderTrack == null) {
			return true;
		}
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		Minecraft mc = Minecraft.getInstance();
		int guiW = mc.getWindow().getGuiScaledWidth();
		int guiH = mc.getWindow().getGuiScaledHeight();
		int[] b = getScreenBounds(guiW, guiH);
		float scale = mod.scale.getFloat();
		float lx = (float) ((event.x() - b[0]) / scale);
		int w = Math.round(curW);

		seekPreviewFrac = computeSeekFrac(lx, w);
		long now = System.currentTimeMillis();
		if (cachedRenderTrack.durationMs() > 0 && now - lastLiveSeekMs >= 160L) {
			lastLiveSeekMs = now;
			MediaIntegrationService.seekToMs(Math.round(seekPreviewFrac * cachedRenderTrack.durationMs()));
		}
		return false;
	}

	public static boolean handleMouseRelease(Screen screen, MouseButtonEvent event) {
		if (!seekingWithMouse) {
			return true;
		}
		seekingWithMouse = false;
		if (cachedRenderTrack != null && cachedRenderTrack.durationMs() > 0) {
			Minecraft mc = Minecraft.getInstance();
			VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
			int guiW = mc.getWindow().getGuiScaledWidth();
			int guiH = mc.getWindow().getGuiScaledHeight();
			int[] b = getScreenBounds(guiW, guiH);
			float scale = mod.scale.getFloat();
			float lx = (float) ((event.x() - b[0]) / scale);
			seekPreviewFrac = computeSeekFrac(lx, Math.round(curW));
			MediaIntegrationService.seekToMs(Math.round(seekPreviewFrac * cachedRenderTrack.durationMs()));
		}
		return false;
	}

	public static boolean handleMouseScroll(Screen screen, double mouseX, double mouseY, double vScroll) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		if (!isAllowedScreen(screen) || !mod.isEnabled() || currState != DisplayState.MUSIC_EXPANDED || cachedRenderTrack == null) {
			return true;
		}
		Minecraft mc = Minecraft.getInstance();
		int guiW = mc.getWindow().getGuiScaledWidth();
		int guiH = mc.getWindow().getGuiScaledHeight();
		if (!isEnabledAndHovered(mouseX, mouseY, guiW, guiH)) {
			return true;
		}
		if (cachedRenderTrack.durationMs() > 0 && Math.abs(vScroll) > 0.01) {
			long target = cachedRenderTrack.estimatedPositionMs() + Math.round(vScroll * 5000.0);
			MediaIntegrationService.seekToMs(target);
			return false;
		}
		return true;
	}

	// =========================================================================
	// Vector Rendering (1:1 MacBook Pro OLED Notch & macOS Dynamic Island)
	// =========================================================================

	private static void redrawIsland(float w, float h, float cornerR, boolean notchStyle, float timeLeftFrac, float popIn, long nowMs) {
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

		Shape shellShape = notchStyle
			? buildMacBookNotchShape(w, h, cornerR, EAR_R)
			: new RoundRectangle2D.Float(0, 0, w, h, cornerR * 2.0f, cornerR * 2.0f);

		float expandAmt = Math.max(0.0f, Math.min(1.0f, (h - 19.0f) / 28.0f));
		if (!notchStyle || expandAmt > 0.02f) {
			float shadowMul = !notchStyle ? 1.0f : expandAmt;
			for (int i = 4; i >= 1; i--) {
				g.setColor(CanvasRenderer.color(ColorUtil.setAlpha(0x000000, Math.round((5 - i) * 5.0f * shadowMul))));
				g.fill(notchStyle
					? buildMacBookNotchShape(w + i * 1.2f, h + i * 1.1f, cornerR + i * 0.35f, EAR_R)
					: new RoundRectangle2D.Float(-i * 0.6f, -i * 0.1f + 1.2f, w + i * 1.2f, h + i * 1.2f, (cornerR + i * 0.4f) * 2.0f, (cornerR + i * 0.4f) * 2.0f));
			}
		}

		// Pure pitch-black 1:1 Apple OLED body (zero border lines, zero simulated camera)
		g.setColor(Color.BLACK);
		g.fill(shellShape);

		Shape prevClip = g.getClip();
		g.clip(shellShape);

		// Render outgoing layer fading/tucking out cleanly first, then incoming layer zooming/fading in
		if (outgoingState != DisplayState.IDLE && outgoingAlpha > 0.02f) {
			drawStateLayer(g, outgoingState, outgoingAlpha, w, h, notchStyle, timeLeftFrac, popIn, nowMs);
		}
		if (currState != DisplayState.IDLE && currAlpha > 0.02f) {
			drawStateLayer(g, currState, currAlpha, w, h, notchStyle, timeLeftFrac, popIn, nowMs);
		}

		g.setClip(prevClip);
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

	private static void drawStateLayer(
		Graphics2D g, DisplayState state, float alpha, float w, float h,
		boolean notchStyle, float timeLeftFrac, float popIn, long nowMs
	) {
		float lw = targetWidthFor(state, notchStyle);
		float lh = targetHeightFor(state, notchStyle);
		float scaleFx = 0.88f + 0.12f * alpha;
		var prevTx = g.getTransform();
		var prevComp = g.getComposite();

		// Center the layer's native canonical canvas inside the currently morphing shell
		g.translate(w * 0.5f, h * 0.5f);
		g.scale(scaleFx, scaleFx);
		g.translate(-lw * 0.5f, -lh * 0.5f);
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.0f, Math.min(1.0f, alpha))));

		int iw = Math.round(lw);
		int ih = Math.round(lh);
		switch (state) {
			case SCREENSHOT -> drawScreenshotContent(g, iw, ih, timeLeftFrac, popIn);
			case DURABILITY -> drawDurabilityContent(g, iw, ih);
			case MUSIC_COMPACT -> drawMusicCompactContent(g, iw, ih, notchStyle);
			case MUSIC_EXPANDED -> drawMusicExpandedContent(g, iw, ih, nowMs);
			default -> {
			}
		}

		g.setComposite(prevComp);
		g.setTransform(prevTx);
	}

	private static void drawScreenshotContent(Graphics2D g, int w, int h, float timeLeftFrac, float popIn) {
		if (screenshotThumb == null) return;
		int tx = 9;
		int ty = 7;
		int tw = 60;
		int th = Math.max(18, h - ty - 7);

		Shape thumbPrev = g.getClip();
		g.clip(new RoundRectangle2D.Float(tx, ty, tw, th, 10.0f, 10.0f));
		g.drawImage(screenshotThumb, tx, ty, tw, th, null);
		g.setClip(thumbPrev);

		int textX = tx + tw + 9;
		int textW = w - textX - 30;
		CanvasRenderer.drawTextVerticallyCentered(g, fontReg.deriveFont(6.6f), "Screenshot", textX, h * 0.5f - 10.5f, 10, 0xFF8E8E93);
		CanvasRenderer.drawTextVerticallyCentered(g, fontBold.deriveFont(7.6f),
			CanvasRenderer.trimText(g, fontBold.deriveFont(7.6f), screenshotDims, textW),
			textX, h * 0.5f + 0.5f, 11, 0xFFFFFFFF);

		float ringR = 7.5f;
		float rcx = w - 18.0f;
		float rcy = h * 0.5f;
		g.setColor(new Color(48, 209, 88, 52));
		g.setStroke(new BasicStroke(1.55f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Ellipse2D.Float(rcx - ringR, rcy - ringR, ringR * 2, ringR * 2));

		g.setColor(new Color(48, 209, 88, 255));
		g.draw(new Arc2D.Float(rcx - ringR, rcy - ringR, ringR * 2, ringR * 2, 90, -360.0f * timeLeftFrac, Arc2D.OPEN));

		float chkScale = Math.min(1.0f, popIn / 0.7f);
		if (chkScale > 0.05f) {
			g.setColor(Color.WHITE);
			g.setStroke(new BasicStroke(1.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			GeneralPath check = new GeneralPath();
			check.moveTo(rcx - 3.1f * chkScale, rcy + 0.1f * chkScale);
			check.lineTo(rcx - 0.8f * chkScale, rcy + 2.4f * chkScale);
			check.lineTo(rcx + 3.4f * chkScale, rcy - 2.2f * chkScale);
			g.draw(check);
		}
	}

	private static void drawDurabilityContent(Graphics2D g, int w, int h) {
		if (durabilityStack.isEmpty()) return;
		boolean critical = durabilityPct <= 7.0f;
		Color appleWarn = critical ? new Color(255, 69, 58) : new Color(255, 159, 10);

		int slotSize = 22;
		int slotX = 8;
		int slotY = Math.round((h - slotSize) * 0.5f);
		CanvasRenderer.fillRoundRect(g, slotX, slotY, slotSize, slotSize, 6.0f, 0xFF161618);

		int textX = slotX + slotSize + 8;
		int textW = w - textX - 32;
		CanvasRenderer.drawTextVerticallyCentered(g, fontReg.deriveFont(6.5f), "Low Durability", textX, h * 0.5f - 10.0f, 10,
			critical ? 0xFFFF453A : 0xFFFF9F0A);
		CanvasRenderer.drawTextVerticallyCentered(g, fontBold.deriveFont(7.4f),
			CanvasRenderer.trimText(g, fontBold.deriveFont(7.4f), durabilityItemName, textW),
			textX, h * 0.5f + 0.5f, 11, 0xFFFFFFFF);

		float ringR = 8.5f;
		float rcx = w - 18.0f;
		float rcy = h * 0.5f;
		g.setColor(new Color(appleWarn.getRed(), appleWarn.getGreen(), appleWarn.getBlue(), 52));
		g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Ellipse2D.Float(rcx - ringR, rcy - ringR, ringR * 2, ringR * 2));

		g.setColor(appleWarn);
		g.draw(new Arc2D.Float(rcx - ringR, rcy - ringR, ringR * 2, ringR * 2, 90, -360.0f * (animGaugePct / 100.0f), Arc2D.OPEN));

		String pctStr = Integer.toString(Math.round(durabilityPct));
		CanvasRenderer.drawTextCentered(g, fontBold.deriveFont(5.6f), pctStr, rcx - ringR, rcy - ringR, ringR * 2, ringR * 2 + 0.5f, 0xFFFFFFFF);
	}

	private static void drawMusicCompactContent(Graphics2D g, int w, int h, boolean notchStyle) {
		MediaIntegrationService.MediaTrack track = cachedRenderTrack;
		if (track == null) return;

		float artSize = notchStyle ? 12.5f : 13.5f;
		float artX = notchStyle ? 6.0f : 5.5f;
		float artY = (h - artSize) * 0.5f;
		drawAlbumArtwork(g, track.artwork(), artX, artY, artSize, notchStyle ? 3.5f : 4.2f, pauseArtScale);

		drawAppleWaveform(g, w - 18.0f, h * 0.5f, 9.5f, track.accentRgb());
	}

	private static void drawMusicExpandedContent(Graphics2D g, int w, int h, long nowMs) {
		MediaIntegrationService.MediaTrack track = cachedRenderTrack;
		if (track == null) return;

		float artSize = 33.0f;
		float artX = 12.0f;
		float artY = 9.0f;
		drawAlbumArtwork(g, track.artwork(), artX, artY, artSize, 7.5f, pauseArtScale);

		float textX = artX + artSize + 10.0f;
		float textW = Math.max(44.0f, w - textX - 28.0f);

		Font titleFont = fontBold.deriveFont(7.7f);
		g.setFont(titleFont);
		FontMetrics fm = g.getFontMetrics();
		float titlePx = fm.stringWidth(track.title());
		Shape prevClip = g.getClip();
		g.clip(new RoundRectangle2D.Float(textX, artY - 1.0f, textW, 13.0f, 0.0f, 0.0f));
		if (titlePx <= textW) {
			CanvasRenderer.drawTextVerticallyCentered(g, titleFont, track.title(), textX, artY + 1.5f, 11, 0xFFFFFFFF);
		} else {
			float overflow = titlePx - textW + 6.0f;
			float cycleSec = ((nowMs - trackChangeMs) / 1000.0f) % (overflow / 16.0f + 3.2f);
			float scroll = 0.0f;
			if (cycleSec > 1.4f) {
				float moveDur = overflow / 16.0f;
				float t = Math.min(1.0f, (cycleSec - 1.4f) / Math.max(0.5f, moveDur));
				scroll = overflow * t;
			}
			CanvasRenderer.drawTextVerticallyCentered(g, titleFont, track.title(), textX - scroll, artY + 1.5f, 11, 0xFFFFFFFF);
		}
		g.setClip(prevClip);

		String artist = track.artist().isEmpty() ? track.sourceName() : track.artist();
		Font artistFont = fontReg.deriveFont(6.5f);
		CanvasRenderer.drawTextVerticallyCentered(g, artistFont,
			CanvasRenderer.trimText(g, artistFont, artist, textW),
			textX, artY + 13.0f, 10, 0xFF98989D);

		String subMeta = !track.album().isEmpty() ? track.album() : track.sourceName();
		Font metaFont = fontReg.deriveFont(5.6f);
		CanvasRenderer.drawTextVerticallyCentered(g, metaFont,
			CanvasRenderer.trimText(g, metaFont, subMeta, textW),
			textX, artY + 23.0f, 9, 0xFF636366);

		drawAppleWaveform(g, w - 18.0f, artY + 14.0f, 12.0f, track.accentRgb());

		long dur = track.durationMs();
		long pos = seekingWithMouse && dur > 0 ? Math.round(seekPreviewFrac * dur) : track.estimatedPositionMs();
		float frac = seekingWithMouse ? seekPreviewFrac : (dur > 0L ? Math.max(0.0f, Math.min(1.0f, pos / (float) dur)) : 0.0f);

		float barY = h - 25.5f;
		float barX = 12.0f;
		float barW = Math.max(40.0f, w - 24.0f);
		float barH = lerp(2.2f, 3.8f, seekBarHoverAnim);

		CanvasRenderer.fillRoundRect(g, barX, barY - barH * 0.5f, barW, barH, barH * 0.5f, 0x2CFFFFFF);
		if (frac > 0.0f) {
			int fillCol = 0xFF000000 | playingColorMix(track.accentRgb());
			CanvasRenderer.fillRoundRect(g, barX, barY - barH * 0.5f, Math.max(barH, barW * frac), barH, barH * 0.5f, fillCol);
		}
		if (seekBarHoverAnim > 0.04f) {
			float knobX = barX + barW * frac;
			float knobR = 3.1f * seekBarHoverAnim;
			g.setColor(new Color(255, 255, 255, Math.round(255 * seekBarHoverAnim)));
			g.fill(new Ellipse2D.Float(knobX - knobR, barY - knobR, knobR * 2.0f, knobR * 2.0f));
		}

		Font timeFont = fontReg.deriveFont(5.3f);
		String posStr = formatTime(pos);
		String remStr = dur > 0L ? "-" + formatTime(Math.max(0L, dur - pos)) : "--:--";
		int timeCol = seekBarHoverAnim > 0.35f ? 0xFFD1D1D6 : 0xFF8E8E93;
		float ctrlY = h - 11.5f;
		CanvasRenderer.drawTextVerticallyCentered(g, timeFont, posStr, 12.0f, ctrlY - 4.0f, 8.0f, timeCol);
		g.setFont(timeFont);
		float remW = g.getFontMetrics().stringWidth(remStr);
		CanvasRenderer.drawTextVerticallyCentered(g, timeFont, remStr, w - 12.0f - remW, ctrlY - 4.0f, 8.0f, timeCol);

		float cx = w * 0.5f;
		drawTransportButton(g, cx - 34.0f, ctrlY, 0, track.playing());
		drawTransportButton(g, cx, ctrlY, 1, track.playing());
		drawTransportButton(g, cx + 34.0f, ctrlY, 2, track.playing());
	}

	private static void drawTransportButton(Graphics2D g, float cx, float cy, int idx, boolean playing) {
		float hover = ctrlHoverAnim[idx];
		float press = ctrlPressAnim[idx];
		float btnScale = 1.0f + 0.08f * hover - 0.16f * press;

		if (hover > 0.02f) {
			float pillW = idx == 1 ? 22.0f : 20.0f;
			float pillH = 15.0f;
			g.setColor(new Color(255, 255, 255, Math.round(36 * hover)));
			g.fill(new RoundRectangle2D.Float(cx - pillW * 0.5f, cy - pillH * 0.5f, pillW, pillH, pillH, pillH));
		}

		var prevTx = g.getTransform();
		g.translate(cx, cy);
		g.scale(btnScale, btnScale);

		int bright = Math.round(lerp(225.0f, 255.0f, hover));
		g.setColor(new Color(bright, bright, bright, 255));

		if (idx == 0) {
			g.fill(new RoundRectangle2D.Float(-5.5f, -3.6f, 1.35f, 7.2f, 1.0f, 1.0f));
			drawRoundedTriangle(g, -4.2f, 0.0f, -0.3f, -3.2f, -0.3f, 3.2f);
			drawRoundedTriangle(g, -0.1f, 0.0f, 3.8f, -3.2f, 3.8f, 3.2f);
		} else if (idx == 1) {
			if (playing) {
				g.fill(new RoundRectangle2D.Float(-3.6f, -4.6f, 2.5f, 9.2f, 1.8f, 1.8f));
				g.fill(new RoundRectangle2D.Float(1.1f, -4.6f, 2.5f, 9.2f, 1.8f, 1.8f));
			} else {
				drawRoundedTriangle(g, 4.8f, 0.0f, -3.3f, -4.5f, -3.3f, 4.5f);
			}
		} else {
			drawRoundedTriangle(g, 0.1f, 0.0f, -3.8f, -3.2f, -3.8f, 3.2f);
			drawRoundedTriangle(g, 4.2f, 0.0f, 0.3f, -3.2f, 0.3f, 3.2f);
			g.fill(new RoundRectangle2D.Float(4.15f, -3.6f, 1.35f, 7.2f, 1.0f, 1.0f));
		}

		g.setTransform(prevTx);
	}

	private static void drawRoundedTriangle(Graphics2D g, float x1, float y1, float x2, float y2, float x3, float y3) {
		GeneralPath tri = new GeneralPath();
		tri.moveTo(x1, y1);
		tri.lineTo(x2, y2);
		tri.lineTo(x3, y3);
		tri.closePath();
		g.fill(tri);
		g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(tri);
	}

	private static int playingColorMix(int accentRgb) {
		int r = (accentRgb >>> 16) & 0xFF;
		int g = (accentRgb >>> 8) & 0xFF;
		int b = accentRgb & 0xFF;
		int mr = Math.round(lerp(r, 255, 0.35f));
		int mg = Math.round(lerp(g, 255, 0.35f));
		int mb = Math.round(lerp(b, 255, 0.35f));
		return (mr << 16) | (mg << 8) | mb;
	}

	private static void drawAlbumArtwork(Graphics2D g, BufferedImage art, float x, float y, float size, float radius, float animScale) {
		float drawSize = size * animScale;
		float dx = x + (size - drawSize) * 0.5f;
		float dy = y + (size - drawSize) * 0.5f;
		Shape prev = g.getClip();
		g.clip(new RoundRectangle2D.Float(dx, dy, drawSize, drawSize, radius * 2.0f, radius * 2.0f));
		if (art != null) {
			g.drawImage(art, (int) Math.floor(dx), (int) Math.floor(dy), (int) Math.ceil(drawSize), (int) Math.ceil(drawSize), null);
		} else {
			CanvasRenderer.fillRoundRect(g, dx, dy, drawSize, drawSize, radius, 0xFF1C1C1E);
			g.setColor(new Color(235, 235, 245, 200));
			float cx = dx + drawSize * 0.45f;
			float cy = dy + drawSize * 0.62f;
			g.fill(new Ellipse2D.Float(cx - drawSize * 0.14f, cy - drawSize * 0.10f, drawSize * 0.24f, drawSize * 0.18f));
			g.setStroke(new BasicStroke(Math.max(1.0f, drawSize * 0.08f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.drawLine(Math.round(cx + drawSize * 0.07f), Math.round(cy - drawSize * 0.02f),
				Math.round(cx + drawSize * 0.07f), Math.round(dy + drawSize * 0.24f));
		}
		g.setClip(prev);
	}

	private static void drawAppleWaveform(Graphics2D g, float cx, float cy, float maxH, int accentRgb) {
		int bars = 5;
		float barW = 1.55f;
		float gap = 1.15f;
		float totalW = bars * barW + (bars - 1) * gap;
		float startX = cx - totalW * 0.5f;

		int r = (accentRgb >>> 16) & 0xFF;
		int gr = (accentRgb >>> 8) & 0xFF;
		int b = accentRgb & 0xFF;
		int alpha = Math.round(lerp(95.0f, 245.0f, waveActivity));
		g.setColor(new Color(r, gr, b, alpha));

		for (int i = 0; i < bars; i++) {
			float freq = 1.35f + i * 0.37f;
			float wave = 0.5f + 0.5f * (float) Math.sin(wavePhase * freq + i * 1.45f);
			float envelope = (i == 2) ? 1.0f : (i == 1 || i == 3) ? 0.84f : 0.62f;
			float minH = 2.0f;
			float bh = lerp(minH, minH + (maxH - minH) * wave * envelope, waveActivity);
			float bx = startX + i * (barW + gap);
			g.fill(new RoundRectangle2D.Float(bx, cy - bh * 0.5f, barW, bh, barW, barW));
		}
	}

	private static String formatTime(long ms) {
		long totalSec = Math.max(0L, ms / 1000L);
		long mins = totalSec / 60L;
		long secs = totalSec % 60L;
		return mins + ":" + (secs < 10 ? "0" : "") + secs;
	}

	/** 1:1 Latest MacBook Pro Notch silhouette: continuous cubic Bezier inverted top ears + smooth bottom curves. */
	private static GeneralPath buildMacBookNotchShape(float w, float h, float botR, float earR) {
		float br = Math.min(botR, Math.min(w * 0.45f, h - 1.5f));
		float er = Math.min(earR, h * 0.48f);
		GeneralPath p = new GeneralPath();
		p.moveTo(-er, 0);
		p.curveTo(-er * 0.35f, 0, 0, er * 0.32f, 0, er);
		p.lineTo(0, h - br);
		p.curveTo(0, h - br * 0.42f, br * 0.42f, h, br, h);
		p.lineTo(w - br, h);
		p.curveTo(w - br * 0.42f, h, w, h - br * 0.42f, w, h - br);
		p.lineTo(w, er);
		p.curveTo(w, er * 0.32f, w + er * 0.35f, 0, w + er, 0);
		p.closePath();
		return p;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * Math.max(0.0f, Math.min(1.0f, t));
	}

	public static int[] getScreenBounds(int guiWidth, int guiHeight) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		boolean notch = "Notch".equals(mod.style.getValue());
		return getScreenBounds(guiWidth, guiHeight, Math.round(curW), Math.round(curH), mod.scale.getFloat(), notch);
	}

	private static int[] getScreenBounds(int guiWidth, int guiHeight, int w, int h, float scale, boolean notch) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		int sw = Math.round(w * scale);
		int sh = Math.round(h * scale);
		int sx = Math.round(mod.posX.getFloat() * Math.max(1, guiWidth - sw));
		int sy = notch ? 0 : Math.round(mod.posY.getFloat() * Math.max(1, guiHeight - sh));
		return new int[]{sx, sy, sw, sh};
	}

	public static boolean isEnabledAndHovered(double mouseX, double mouseY, int guiWidth, int guiHeight) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		if (!mod.isEnabled()) {
			return false;
		}
		int[] b = getScreenBounds(guiWidth, guiHeight);
		return mouseX >= b[0] && mouseX <= b[0] + b[2] && mouseY >= b[1] && mouseY <= b[1] + b[3];
	}

	public static void dragTo(double mouseX, double mouseY, double grabOffX, double grabOffY, int guiWidth, int guiHeight) {
		VisualPresetModules.DynamicIslandModule mod = MehrVisualsClient.getModuleManager().getDynamicIslandModule();
		int[] b = getScreenBounds(guiWidth, guiHeight);
		int maxX = Math.max(1, guiWidth - b[2]);
		int maxY = Math.max(1, guiHeight - b[3]);
		double nx = Math.max(0.0, Math.min(1.0, (mouseX - grabOffX) / maxX));
		double ny = Math.max(0.0, Math.min(1.0, (mouseY - grabOffY) / maxY));
		mod.posX.setValue(nx);
		if (!"Notch".equals(mod.style.getValue())) {
			mod.posY.setValue(ny);
		}
	}
}

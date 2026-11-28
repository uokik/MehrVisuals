package com.mehrvisuals.gui;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.CanvasRenderer;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.gui.render.Icons;
import com.mehrvisuals.gui.render.UiRenderer;
import com.mehrvisuals.module.Category;
import com.mehrvisuals.module.Module;
import com.mehrvisuals.module.impl.ClickGuiModule;
import com.mehrvisuals.module.setting.BooleanSetting;
import com.mehrvisuals.module.setting.ColorSetting;
import com.mehrvisuals.module.setting.ModeSetting;
import com.mehrvisuals.module.setting.NumberSetting;
import com.mehrvisuals.module.setting.Setting;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.IntConsumer;

public class ClickGuiScreen extends Screen {
	private static final int WIN_W = 478;
	private static final int WIN_H = 290;
	private static final int HEADER_H = 34;
	private static final int SIDEBAR_W = 108;
	private static final int SHADOW_PAD = 12;

	private static final int CARD_GAP = 8;
	private static final int CARD_W = (WIN_W - SIDEBAR_W - 24 - CARD_GAP) / 2; // 169px wide Ventura cards

	private static CanvasRenderer canvas;
	private static CanvasRenderer popoverCanvas;
	private static BufferedImage staticBg;
	private static int cachedBgPrimary = 0;
	private static boolean cachedBgGlow = false;

	private int winX = -1;
	private int winY = -1;
	private boolean draggingWindow;
	private double dragOffsetX;
	private double dragOffsetY;
	private int draggingHudIndex = -1;
	private double hudGrabX;
	private double hudGrabY;
	private boolean draggingCluster = false;
	private final Map<Integer, double[]> clusterStartRel = new HashMap<>();
	private boolean snapGuideX;
	private boolean snapGuideY;
	private int snapGuideXPos;
	private int snapGuideYPos;
	private boolean dockWeldV = false;
	private boolean dockWeldH = false;
	private int dockWeldCoord = 0;
	private int dockWeldSpanA = 0;
	private int dockWeldSpanB = 0;

	private static Category savedCategory = null;
	private static boolean savedFavouritesOnly = false;

	private Category selectedCategory = savedCategory;
	private boolean favouritesOnly = savedFavouritesOnly;
	private Module popoverModule = null;
	private int popoverX;
	private int popoverY;
	private static final int POPOVER_W = 170;
	private static final int POPOVER_GAP = 10;
	private int popoverH = 110;

	private Module bindingModule;
	private String searchQuery = "";
	private boolean searchFocused;

	private float contentScroll;
	private float targetContentScroll;

	private NumberSetting draggingSlider;
	private int draggingSliderX;
	private int draggingSliderW;
	private ColorSetting draggingColorSb;
	private ColorSetting draggingColorHue;
	private ColorSetting draggingColorAlpha;

	private float openProgress = 0.0f;
	private boolean closing = false;
	private long lastFrameNanos = System.nanoTime();
	private final Map<Module, Float> toggleAnims = new HashMap<>();
	private final Map<Module, Float> cardHoverAnims = new HashMap<>();
	private final Map<Module, Float> starFillAnims = new HashMap<>();
	private final Map<Setting<?>, Float> settingAnims = new HashMap<>();
	private final Map<Setting<?>, Float> sliderHoverAnims = new HashMap<>();
	private final Map<ModeSetting, Float> modeSlideAnims = new HashMap<>();
	private final Map<Integer, Float> sidebarHoverAnims = new HashMap<>();

	private float sidebarIndicatorY = -1.0f;
	private float targetSidebarIndicatorY = -1.0f;
	private float contentTransition = 1.0f;
	private float popoverAnim = 0.0f;
	private boolean closingPopover = false;

	private boolean dirty = true;
	private int lastMouseX = -999;
	private int lastMouseY = -999;
	private long lastCaretFlip = 0;

	private record HitZone(String label, float x, float y, float w, float h, IntConsumer action) {
		boolean contains(double mx, double my) {
			return mx >= x && mx <= x + w && my >= y && my <= y + h;
		}
	}

	private final List<HitZone> hitZones = new ArrayList<>();

	private void addHit(String label, float x, float y, float w, float h, IntConsumer action) {
		hitZones.add(new HitZone(label, x, y, w, h, action));
	}

	public ClickGuiScreen() {
		super(Component.literal("MehrVisuals"));
	}

	private static CanvasRenderer getCanvas() {
		if (canvas == null) {
			canvas = new CanvasRenderer(WIN_W + SHADOW_PAD * 2, WIN_H + SHADOW_PAD * 2, 3);
		}
		return canvas;
	}

	private static CanvasRenderer getPopoverCanvas() {
		if (popoverCanvas == null) {
			popoverCanvas = new CanvasRenderer("clickgui_popover_canvas", POPOVER_W + SHADOW_PAD * 2, WIN_H + SHADOW_PAD * 2, 3);
		}
		return popoverCanvas;
	}

	private void updatePopoverSidePos(int preferredY) {
		if (winX + WIN_W + POPOVER_GAP + POPOVER_W <= this.width - 8 || winX - POPOVER_W - POPOVER_GAP < 8) {
			popoverX = WIN_W + POPOVER_GAP;
		} else {
			popoverX = -POPOVER_W - POPOVER_GAP;
		}
		popoverY = Math.max(0, Math.min(WIN_H - popoverH, preferredY));
	}

	@Override
	protected void init() {
		super.init();
		if (winX < 0 || winY < 0) {
			winX = (this.width - WIN_W) / 2;
			winY = (this.height - WIN_H) / 2;
		}
		clampWindowPosition();
		lastFrameNanos = System.nanoTime();
		dirty = true;
	}

	private void clampWindowPosition() {
		winX = Math.max(8, Math.min(this.width - WIN_W - 8, winX));
		winY = Math.max(8, Math.min(this.height - WIN_H - 8, winY));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean isInputCaptured() {
		return searchFocused;
	}

	@Override
	public boolean capturesInput() {
		return searchFocused;
	}

	private void setSearchFocused(boolean focused) {
		if (this.searchFocused != focused) {
			this.searchFocused = focused;
			if (this.minecraft != null) {
				this.minecraft.onTextInputFocusChange(this, focused);
			}
			dirty = true;
		}
	}

	public void startClosing() {
		if (!closing) {
			closing = true;
			setSearchFocused(false);
			bindingModule = null;
			popoverModule = null;
			MehrVisualsClient.getConfigManager().save();
		}
	}

	@Override
	public void onClose() {
		startClosing();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		ClickGuiModule gui = MehrVisualsClient.getModuleManager().getClickGuiModule();
		if (gui.blurBackground.getValue()) {
			g.fill(0, 0, this.width, this.height, ColorUtil.withAlpha(0x1606080C, openProgress));
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor mcGraphics, int mouseX, int mouseY, float delta) {
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastFrameNanos) / 1_000_000_000.0f));
		lastFrameNanos = now;

		ClickGuiModule gui = MehrVisualsClient.getModuleManager().getClickGuiModule();
		float animSpeed = gui.animationSpeed.getFloat() * 14.0f;
		openProgress = ColorUtil.smoothStep(openProgress, closing ? 0.0f : 1.0f, animSpeed, dt);

		if (closing && openProgress <= 0.02f) {
			super.onClose();
			return;
		}

		float scale = gui.guiScale.getFloat() * (0.96f + 0.04f * openProgress);
		float centerX = winX + WIN_W / 2.0f;
		float centerY = winY + WIN_H / 2.0f;

		int localMouseX = Math.round((mouseX - centerX) / scale + centerX) - winX;
		int localMouseY = Math.round((mouseY - centerY) / scale + centerY) - winY;

		if (localMouseX != lastMouseX || localMouseY != lastMouseY) {
			lastMouseX = localMouseX;
			lastMouseY = localMouseY;
			boolean overMain = UiRenderer.isHovered(localMouseX, localMouseY, 0, 0, WIN_W, WIN_H);
			boolean overSide = popoverModule != null && UiRenderer.isHovered(localMouseX, localMouseY, popoverX, popoverY, POPOVER_W, popoverH);
			if (overMain || overSide) {
				dirty = true;
			}
		}

		if (searchFocused) {
			long caretStep = System.currentTimeMillis() / 500;
			if (caretStep != lastCaretFlip) {
				lastCaretFlip = caretStep;
				dirty = true;
			}
		}

		if (draggingSlider != null || draggingColorSb != null || draggingColorHue != null || draggingColorAlpha != null) {
			dirty = true;
		}
		if (Math.abs(contentScroll - targetContentScroll) > 0.25f) {
			dirty = true;
		}
		if (sidebarIndicatorY >= 0 && Math.abs(sidebarIndicatorY - targetSidebarIndicatorY) > 0.2f) {
			dirty = true;
		}
		if (contentTransition < 0.995f) {
			contentTransition = ColorUtil.smoothStep(contentTransition, 1.0f, animSpeed * 1.1f, dt);
			if (contentTransition > 0.995f) contentTransition = 1.0f;
			dirty = true;
		}
		if (popoverModule != null) {
			float targetPop = closingPopover ? 0.0f : 1.0f;
			if (Math.abs(popoverAnim - targetPop) > 0.01f) {
				popoverAnim = ColorUtil.smoothStep(popoverAnim, targetPop, animSpeed * 1.3f, dt);
				dirty = true;
			} else {
				popoverAnim = targetPop;
				if (closingPopover) {
					popoverModule = null;
					closingPopover = false;
					dirty = true;
				}
			}
			if (bindingModule == popoverModule) {
				dirty = true;
			}
		}
		if (hasActiveRainbow()) {
			dirty = true;
		}

		contentScroll = ColorUtil.smoothStep(contentScroll, targetContentScroll, 16.0f, dt);

		CanvasRenderer cr = getCanvas();
		if (dirty) {
			dirty = false;
			hitZones.clear();
			int primary = 0xFFF4F4F6; // Pure monochrome Liquid Glass accent (no purple)
			int secondary = 0xFFD4D4DC;

			Graphics2D g = cr.beginFrame();
			BufferedImage bg = getOrBakeBackground(primary, false);
			g.drawImage(bg, 0, 0, WIN_W + SHADOW_PAD * 2, WIN_H + SHADOW_PAD * 2, null);

			g.translate(SHADOW_PAD, SHADOW_PAD);
			Shape windowClip = CanvasRenderer.roundClip(0, 0, WIN_W, WIN_H, 12);
			g.setClip(windowClip);

			renderSidebar(g, cr, localMouseX, localMouseY, primary);
			renderHeader(g, cr, localMouseX, localMouseY, primary);
			renderCardsGrid(g, cr, localMouseX, localMouseY, primary, secondary, dt, animSpeed);

			g.setClip(null);
			cr.upload(g);

			if (popoverModule != null) {
				renderPopoverToSideCanvas(localMouseX, localMouseY, primary, secondary);
			}
		}

		mcGraphics.pose().pushMatrix();
		mcGraphics.pose().translate(centerX, centerY);
		mcGraphics.pose().scale(scale, scale);
		mcGraphics.pose().translate(-centerX, -centerY);
		float glassTint = gui.glassTint.getFloat();
		float glassRefract = gui.refraction.getFloat();
		com.mehrvisuals.gui.render.LiquidGlassRenderer.draw(mcGraphics, winX, winY, WIN_W, WIN_H, 12.0f, glassTint, glassRefract, openProgress);
		cr.blitCached(mcGraphics, winX - SHADOW_PAD, winY - SHADOW_PAD, openProgress);
		if (popoverModule != null) {
			updatePopoverSidePos(popoverY);
			int slidePx = Math.round((1.0f - popoverAnim) * (popoverX >= 0 ? -8.0f : 8.0f));
			int popScreenX = winX + popoverX + slidePx;
			int popScreenY = winY + popoverY;
			float popAlpha = openProgress * popoverAnim;
			com.mehrvisuals.gui.render.LiquidGlassRenderer.draw(mcGraphics, popScreenX, popScreenY, POPOVER_W, popoverH, 12.0f, glassTint, glassRefract, popAlpha);
			getPopoverCanvas().blitCached(mcGraphics, popScreenX - SHADOW_PAD, popScreenY - SHADOW_PAD, popAlpha);
		}
		mcGraphics.pose().popMatrix();

		if (draggingHudIndex >= 0) {
			renderHudAlignmentGuides(mcGraphics);
		}

		super.extractRenderState(mcGraphics, mouseX, mouseY, delta);
	}

	private void renderHudAlignmentGuides(GuiGraphicsExtractor g) {
		if (snapGuideX) {
			g.fill(snapGuideXPos - 1, 0, snapGuideXPos + 2, this.height, 0x2E38BDF8);
			g.fill(snapGuideXPos, 0, snapGuideXPos + 1, this.height, 0xEEBAE6FD);
		}
		if (snapGuideY) {
			g.fill(0, snapGuideYPos - 1, this.width, snapGuideYPos + 2, 0x2E38BDF8);
			g.fill(0, snapGuideYPos, this.width, snapGuideYPos + 1, 0xEEBAE6FD);
		}
		if (dockWeldV) {
			g.fill(dockWeldCoord - 1, dockWeldSpanA, dockWeldCoord + 2, dockWeldSpanB, 0x4438BDF8);
			g.fill(dockWeldCoord, dockWeldSpanA, dockWeldCoord + 1, dockWeldSpanB, 0xF0FFFFFF);
		}
		if (dockWeldH) {
			g.fill(dockWeldSpanA, dockWeldCoord - 1, dockWeldSpanB, dockWeldCoord + 2, 0x4438BDF8);
			g.fill(dockWeldSpanA, dockWeldCoord, dockWeldSpanB, dockWeldCoord + 1, 0xF0FFFFFF);
		}
	}

	private static BufferedImage getOrBakeBackground(int primary, boolean glow) {
		if (staticBg != null && cachedBgPrimary == primary && cachedBgGlow == glow) {
			return staticBg;
		}
		cachedBgPrimary = primary;
		cachedBgGlow = glow;
		int pw = (WIN_W + SHADOW_PAD * 2) * 2;
		int ph = (WIN_H + SHADOW_PAD * 2) * 2;
		staticBg = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = staticBg.createGraphics();
		g.scale(2, 2);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.translate(SHADOW_PAD, SHADOW_PAD);

		// Outer drop shadow + glass hairline dividers (background refraction comes from LiquidGlassRenderer shader)
		for (int i = 5; i >= 1; i--) {
			int alpha = Math.round((6 - i) * 3.8f);
			CanvasRenderer.fillRoundRect(g, -i, -i * 0.5f + 2.0f, WIN_W + i * 2.0f, WIN_H + i * 2.0f, 12 + i * 0.4f,
				ColorUtil.setAlpha(0x000000, alpha));
		}

		// Clear interior inside window clip so GPU LiquidGlassRenderer shines through cleanly
		Shape windowClip = CanvasRenderer.roundClip(0, 0, WIN_W, WIN_H, 12);
		g.setClip(windowClip);
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, WIN_W, WIN_H);
		g.setComposite(AlphaComposite.SrcOver);

		// Subtle glass dividers
		g.setColor(CanvasRenderer.color(0x22FFFFFF));
		g.fill(new Rectangle2D.Float(SIDEBAR_W, 0, 1, WIN_H));
		g.fill(new Rectangle2D.Float(0, HEADER_H, WIN_W, 1));
		g.setClip(null);
		g.dispose();
		return staticBg;
	}

	private boolean hasActiveRainbow() {
		if (popoverModule != null) {
			for (Setting<?> s : popoverModule.getSettings()) {
				if (s instanceof ColorSetting c && c.isRainbow()) {
					return true;
				}
			}
		}
		return false;
	}

	private void renderSidebar(Graphics2D g, CanvasRenderer cr, int mouseX, int mouseY, int primary) {
		Font brandFont = cr.bold(9.4f);
		Font sectionFont = cr.regular(6.5f);
		Font itemFont = cr.regular(7.6f);
		Font activeFont = cr.bold(7.6f);

		// Centered minimalist MV logo + brand title
		float logoSize = 9.5f;
		float titleW = CanvasRenderer.textWidth(g, brandFont, "MehrVisuals");
		float totalW = logoSize + 5.5f + titleW;
		float startX = (SIDEBAR_W - totalW) * 0.5f;
		Icons.drawBrandLogo(g, startX + logoSize * 0.5f, HEADER_H * 0.5f, logoSize, 0xFFF8F9FC);
		CanvasRenderer.drawTextVerticallyCentered(g, brandFont, "MehrVisuals", startX + logoSize + 5.5f, 0, HEADER_H, 0xFFF4F4F6);

		// Section: Main
		int sy = HEADER_H + 10;
		CanvasRenderer.drawTextVerticallyCentered(g, sectionFont, "Main", 12, sy, 9, 0x99FFFFFF);
		sy += 12;

		int btnW = SIDEBAR_W - 16;
		int btnH = 19;

		int activeY = sy;
		if (favouritesOnly) {
			activeY = sy + (1 + Category.values().length) * (btnH + 2) + 18;
		} else if (selectedCategory != null) {
			activeY = sy + (selectedCategory.ordinal() + 1) * (btnH + 2);
		}
		targetSidebarIndicatorY = activeY;
		if (sidebarIndicatorY < 0) {
			sidebarIndicatorY = targetSidebarIndicatorY;
		} else if (Math.abs(sidebarIndicatorY - targetSidebarIndicatorY) > 0.2f) {
			sidebarIndicatorY = ColorUtil.smoothStep(sidebarIndicatorY, targetSidebarIndicatorY, 16.0f, 0.016f);
			dirty = true;
		} else {
			sidebarIndicatorY = targetSidebarIndicatorY;
		}

		// Liquid Glass active pill (frosted translucent white, NO black box)
		CanvasRenderer.fillRoundRect(g, 8, sidebarIndicatorY, btnW, btnH, 6, 0x2EFFFFFF);
		CanvasRenderer.strokeRoundRect(g, 8, sidebarIndicatorY, btnW, btnH, 6, 0.7f, 0x48FFFFFF);
		Icons.drawSixDots(g, 8 + btnW - 9, sidebarIndicatorY + btnH / 2.0f, 0xCCFFFFFF);

		renderSidebarItem(g, itemFont, activeFont, !favouritesOnly && selectedCategory == null,
			"All", 0, 8, sy, btnW, btnH, mouseX, mouseY, primary);
		sy += btnH + 2;

		for (Category cat : Category.values()) {
			boolean active = !favouritesOnly && selectedCategory == cat;
			renderSidebarItem(g, itemFont, activeFont, active,
				cat.getDisplayName(), cat.ordinal() + 1, 8, sy, btnW, btnH, mouseX, mouseY, primary);
			sy += btnH + 2;
		}

		// Section: Other
		sy += 6;
		CanvasRenderer.drawTextVerticallyCentered(g, sectionFont, "Other", 12, sy, 9, 0x99FFFFFF);
		sy += 12;
		renderSidebarItem(g, itemFont, activeFont, favouritesOnly,
			"Favourites", 6, 8, sy, btnW, btnH, mouseX, mouseY, primary);
	}

	private void renderSidebarItem(Graphics2D g, Font itemFont, Font activeFont, boolean active,
		String label, int iconType, int x, int y, int w, int h, int mouseX, int mouseY, int primary) {
		boolean hover = UiRenderer.isHovered(mouseX, mouseY, x, y, w, h);
		float targetHover = (!active && hover) ? 1.0f : 0.0f;
		float hoverAnim = sidebarHoverAnims.getOrDefault(iconType, targetHover);
		if (Math.abs(hoverAnim - targetHover) > 0.01f) {
			hoverAnim = ColorUtil.smoothStep(hoverAnim, targetHover, 14.0f, 0.016f);
			dirty = true;
		} else {
			hoverAnim = targetHover;
		}
		sidebarHoverAnims.put(iconType, hoverAnim);

		if (hoverAnim > 0.01f) {
			CanvasRenderer.fillRoundRect(g, x, y, w, h, 6, ColorUtil.withAlpha(0x0CFFFFFF, hoverAnim));
		}

		addHit("tab:" + label, x, y, w, h, btn -> {
			if (btn != InputConstants.MOUSE_BUTTON_LEFT) return;
			boolean changed = false;
			if (iconType == 0) {
				changed = favouritesOnly || selectedCategory != null;
				favouritesOnly = false;
				selectedCategory = null;
			} else if (iconType == 6) {
				changed = !favouritesOnly;
				favouritesOnly = true;
			} else {
				Category next = Category.values()[iconType - 1];
				changed = favouritesOnly || selectedCategory != next;
				favouritesOnly = false;
				selectedCategory = next;
			}
			if (changed) contentTransition = 0.0f;
			savedCategory = selectedCategory;
			savedFavouritesOnly = favouritesOnly;
			targetContentScroll = 0;
			closePopoverSmoothly();
		});

		int iconColor = active ? 0xFFFFFFFF : ColorUtil.lerpColor(0xB8FFFFFF, 0xFFF4F4F6, hoverAnim);
		drawCategoryIcon(g, iconType, x + 10, y + h / 2.0f, iconColor);
		CanvasRenderer.drawTextVerticallyCentered(g, active ? activeFont : itemFont, label,
			x + 21, y, h, active ? 0xFFFFFFFF : ColorUtil.lerpColor(0xD2FFFFFF, 0xFFFFFFFF, hoverAnim));
	}

	private void drawCategoryIcon(Graphics2D g, int type, float cx, float cy, int color) {
		switch (type) {
			case 0 -> Icons.drawGrid(g, cx, cy, 6.2f, color);
			case 1 -> Icons.drawGlobe(g, cx, cy, 3.5f, color);
			case 2 -> Icons.drawSwords(g, cx, cy, 3.5f, color);
			case 3 -> Icons.drawUser(g, cx, cy, 3.5f, color);
			case 4 -> Icons.drawHud(g, cx, cy, 3.6f, color);
			case 5 -> Icons.drawSparkle(g, cx, cy, 3.6f, color);
			default -> Icons.drawStar(g, cx, cy, 3.6f, color, true);
		}
	}

	private void renderHeader(Graphics2D g, CanvasRenderer cr, int mouseX, int mouseY, int primary) {
		Font crumbFont = cr.regular(7.8f);
		Font searchFont = cr.regular(7.4f);

		String crumb = favouritesOnly ? "favourites"
			: (selectedCategory == null ? "all modules" : selectedCategory.getDisplayName().toLowerCase(Locale.ROOT));
		CanvasRenderer.drawTextVerticallyCentered(g, crumbFont, crumb, SIDEBAR_W + 14, 0, HEADER_H, 0xD8FFFFFF);

		// Frosted Liquid Glass search bar
		int searchW = 114;
		int searchX = WIN_W - searchW - 30;
		int searchY = 8;
		int searchH = 18;
		boolean searchHover = UiRenderer.isHovered(mouseX, mouseY, searchX, searchY, searchW, searchH);
		int searchBg = searchFocused ? 0x2EFFFFFF : (searchHover ? 0x26FFFFFF : 0x1EFFFFFF);
		CanvasRenderer.fillRoundRect(g, searchX, searchY, searchW, searchH, 6, searchBg);
		CanvasRenderer.strokeRoundRect(g, searchX, searchY, searchW, searchH, 6, 0.75f,
			searchFocused ? 0x70FFFFFF : 0x36FFFFFF);
		addHit("search", searchX, searchY, searchW, searchH, btn -> {
			setSearchFocused(true);
			if (btn == InputConstants.MOUSE_BUTTON_RIGHT) searchQuery = "";
		});

		String displaySearch = searchQuery.isEmpty() && !searchFocused
			? "Search..."
			: searchQuery + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : "");
		int textColor = searchQuery.isEmpty() && !searchFocused ? 0xAAFFFFFF : 0xFFFFFFFF;
		CanvasRenderer.drawTextVerticallyCentered(g, searchFont,
			CanvasRenderer.trimText(g, searchFont, displaySearch, searchW - 14),
			searchX + 8, searchY, searchH, textColor);

		// Frosted Liquid Glass close button
		int closeX = WIN_W - 24;
		int closeY = 8;
		boolean closeHover = UiRenderer.isHovered(mouseX, mouseY, closeX, closeY, 18, 18);
		CanvasRenderer.fillRoundRect(g, closeX, closeY, 18, 18, 6, closeHover ? 0x48F43F5E : 0x1EFFFFFF);
		CanvasRenderer.strokeRoundRect(g, closeX, closeY, 18, 18, 6, 0.75f, closeHover ? 0x80FDA4AF : 0x36FFFFFF);
		Icons.drawClose(g, closeX + 9, closeY + 9, 2.7f, closeHover ? 0xFFFFFFFF : 0xE0FFFFFF);
		addHit("close", closeX, closeY, 18, 18, btn -> {
			if (btn == InputConstants.MOUSE_BUTTON_LEFT) startClosing();
		});
	}

	private List<Module> getFilteredModules() {
		String query = searchQuery.trim().toLowerCase(Locale.ROOT);
		return MehrVisualsClient.getModuleManager().getModules().stream()
			.filter(m -> !favouritesOnly || m.isFavourite())
			.filter(m -> favouritesOnly || selectedCategory == null || m.getCategory() == selectedCategory)
			.filter(m -> query.isEmpty()
				|| m.getName().toLowerCase(Locale.ROOT).contains(query)
				|| m.getDescription().toLowerCase(Locale.ROOT).contains(query))
			.toList();
	}

	private int computeCardHeight(Module mod) {
		int h = 22; // header
		List<Setting<?>> inline = getInlineSettings(mod);
		for (Setting<?> s : inline) {
			h += 16; // 1-row Ventura inline controls
		}
		return h + 20; // Customize > sub-row + bottom pad
	}

	private List<Setting<?>> getInlineSettings(Module mod) {
		return mod.getSettings().stream()
			.filter(Setting::isVisible)
			.filter(s -> !(s instanceof ColorSetting))
			.limit(3)
			.toList();
	}

	private List<Setting<?>> getPopoverSettings(Module mod) {
		List<Setting<?>> inline = getInlineSettings(mod);
		return mod.getSettings().stream()
			.filter(Setting::isVisible)
			.filter(s -> s instanceof ColorSetting || !inline.contains(s))
			.toList();
	}

	private boolean hasPopoverContent(Module mod) {
		return true; // Always allow Customize/Keybind/Reset popover
	}

	private void renderCardsGrid(Graphics2D g, CanvasRenderer cr, int mouseX, int mouseY, int primary, int secondary, float dt, float animSpeed) {
		int areaX = SIDEBAR_W + 12;
		int areaY = HEADER_H + 10;
		int areaW = WIN_W - SIDEBAR_W - 24;
		int areaH = WIN_H - HEADER_H - 18;

		List<Module> modules = getFilteredModules();
		int totalH = 0;
		for (int i = 0; i < modules.size(); i += 2) {
			int h0 = computeCardHeight(modules.get(i));
			int h1 = (i + 1 < modules.size()) ? computeCardHeight(modules.get(i + 1)) : h0;
			totalH += Math.max(h0, h1) + CARD_GAP;
		}
		int maxScroll = Math.max(0, totalH - areaH);
		targetContentScroll = Math.max(0, Math.min(maxScroll, targetContentScroll));

		Shape prevClip = g.getClip();
		g.clip(new Rectangle2D.Float(areaX - 2, areaY, areaW + 4, areaH));
		Composite prevComp = g.getComposite();
		if (contentTransition < 0.995f) {
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0.05f, contentTransition)));
		}

		if (modules.isEmpty()) {
			CanvasRenderer.drawTextCentered(g, cr.regular(8.5f),
				favouritesOnly ? "No favourite modules yet" : "No modules found",
				areaX, areaY + 30, areaW, 20, 0xFF6B7082);
		}

		int slideY = Math.round((1.0f - contentTransition) * 7.0f);
		int rowY = areaY - Math.round(contentScroll) + slideY;
		for (int i = 0; i < modules.size(); i += 2) {
			Module m0 = modules.get(i);
			Module m1 = (i + 1 < modules.size()) ? modules.get(i + 1) : null;
			int rowH = Math.max(computeCardHeight(m0), m1 != null ? computeCardHeight(m1) : 0);

			renderModuleCard(g, cr, m0, areaX, rowY, CARD_W, rowH, mouseX, mouseY, primary, secondary, dt, animSpeed);
			if (m1 != null) {
				renderModuleCard(g, cr, m1, areaX + CARD_W + CARD_GAP, rowY, CARD_W, rowH, mouseX, mouseY, primary, secondary, dt, animSpeed);
			}
			rowY += rowH + CARD_GAP;
		}
		g.setComposite(prevComp);
		g.setClip(prevClip);
	}

	private void renderModuleCard(Graphics2D g, CanvasRenderer cr, Module mod,
		int x, int y, int w, int h, int mouseX, int mouseY, int primary, int secondary, float dt, float animSpeed) {
		float targetAnim = mod.isEnabled() ? 1.0f : 0.0f;
		float anim = toggleAnims.getOrDefault(mod, targetAnim);
		if (Math.abs(anim - targetAnim) > 0.005f) {
			anim = ColorUtil.smoothStep(anim, targetAnim, animSpeed, dt);
			dirty = true;
		} else {
			anim = targetAnim;
		}
		toggleAnims.put(mod, anim);

		boolean cardHover = UiRenderer.isHovered(mouseX, mouseY, x, y, w, h);
		float targetCardHover = cardHover ? 1.0f : 0.0f;
		float cardHoverAnim = cardHoverAnims.getOrDefault(mod, targetCardHover);
		if (Math.abs(cardHoverAnim - targetCardHover) > 0.01f) {
			cardHoverAnim = ColorUtil.smoothStep(cardHoverAnim, targetCardHover, animSpeed, dt);
			dirty = true;
		} else {
			cardHoverAnim = targetCardHover;
		}
		cardHoverAnims.put(mod, cardHoverAnim);

		// Liquid Glass card with Fresnel rim & lens sheen
		CanvasRenderer.drawLiquidGlass(g, x, y, w, h, 8, mod.isEnabled() || cardHoverAnim > 0.3f);

		// Card header: icon + name on left, star + status dot on right
		Icons.drawSparkle(g, x + 11, y + 11.5f, 3.2f, mod.isEnabled() ? 0xFFFFFFFF : 0xB8FFFFFF);
		CanvasRenderer.drawTextVerticallyCentered(g, cr.bold(7.8f), mod.getName(), x + 19, y + 3, 17,
			mod.isEnabled() ? 0xFFFFFFFF : 0xE0FFFFFF);

		// Star button
		boolean starHover = UiRenderer.isHovered(mouseX, mouseY, x + w - 32, y + 4, 13, 14);
		float targetStar = mod.isFavourite() ? 1.0f : 0.0f;
		float starAnim = starFillAnims.getOrDefault(mod, targetStar);
		if (Math.abs(starAnim - targetStar) > 0.01f) {
			starAnim = ColorUtil.smoothStep(starAnim, targetStar, animSpeed, dt);
			dirty = true;
		} else {
			starAnim = targetStar;
		}
		starFillAnims.put(mod, starAnim);
		int starColor = ColorUtil.lerpColor(starHover ? 0xD8FFFFFF : 0x8CFFFFFF, 0xFFFFFFFF, starAnim);
		Icons.drawStar(g, x + w - 25.5f, y + 11.5f, 3.15f, starColor, starAnim > 0.45f);
		addHit("star:" + mod.getName(), x + w - 32, y + 4, 13, 14, btn -> {
			if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
				mod.toggleFavourite();
				MehrVisualsClient.getConfigManager().save();
			}
		});

		// Glass status dot
		int dotCol = ColorUtil.lerpColor(0x48FFFFFF, 0xFFFFFFFF, anim);
		CanvasRenderer.fillCircle(g, x + w - 12, y + 11.5f, 2.7f, dotCol);
		addHit("toggle:" + mod.getName(), x + w - 18, y + 4, 14, 15, btn -> {
			if (btn == InputConstants.MOUSE_BUTTON_LEFT) mod.toggle();
		});

		int sy = y + 23;
		for (Setting<?> s : getInlineSettings(mod)) {
			switch (s) {
				case ModeSetting m -> {
					renderInlineMode(g, cr, m, x + 8, sy, w - 16, primary, dt);
					sy += 16;
				}
				case NumberSetting n -> {
					renderInlineSlider(g, cr, n, x + 8, sy, w - 16, primary, secondary, mouseX, dt);
					sy += 16;
				}
				case BooleanSetting b -> {
					renderInlineBool(g, cr, b, x + 8, sy, w - 16, primary, dt, animSpeed);
					sy += 16;
				}
				default -> {
				}
			}
		}

		// Glass Customize sub-row
		int custY = y + h - 18;
		boolean custHover = UiRenderer.isHovered(mouseX, mouseY, x + 6, custY, w - 12, 14);
		if (custHover || popoverModule == mod) {
			CanvasRenderer.fillRoundRect(g, x + 6, custY, w - 12, 14, 4, 0x20FFFFFF);
		}
		Icons.drawMiniSlider(g, x + 12, custY + 7, 2.6f, popoverModule == mod ? 0xFFFFFFFF : 0xB8FFFFFF);
		String custLabel = bindingModule == mod ? "Press a key..." : "Customize";
		CanvasRenderer.drawTextVerticallyCentered(g, cr.regular(7.0f), custLabel, x + 18, custY, 14,
			popoverModule == mod ? 0xFFFFFFFF : 0xD8FFFFFF);
		Icons.drawChevronRight(g, x + w - 11, custY + 7, 2.6f, popoverModule == mod ? 0xFFFFFFFF : 0xB8FFFFFF);
		addHit("customize:" + mod.getName(), x + 6, custY, w - 12, 14, btn -> {
			if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
				if (popoverModule == mod && !closingPopover) {
					closePopoverSmoothly();
				} else {
					boolean switching = popoverModule != null && !closingPopover;
					popoverModule = mod;
					closingPopover = false;
					if (!switching) {
						popoverAnim = 0.0f;
					}
					popoverH = computePopoverHeight(mod);
					updatePopoverSidePos(Math.max(0, custY - 24));
				}
			}
		});
	}

	private void renderInlineMode(Graphics2D g, CanvasRenderer cr, ModeSetting m, int x, int y, int w, int primary, float dt) {
		Font f = cr.regular(7.0f);
		List<String> modes = m.getModes();
		if (modes.size() <= 3) {
			int count = modes.size();
			CanvasRenderer.fillRoundRect(g, x, y + 1, w, 13, 4.0f, 0x16FFFFFF);
			CanvasRenderer.strokeRoundRect(g, x, y + 1, w, 13, 4.0f, 0.7f, 0x2CFFFFFF);
			float segW = (float) w / count;

			int targetIdx = Math.max(0, modes.indexOf(m.getValue()));
			float animIdx = modeSlideAnims.getOrDefault(m, (float) targetIdx);
			if (Math.abs(animIdx - targetIdx) > 0.005f) {
				animIdx = ColorUtil.smoothStep(animIdx, targetIdx, 18.0f, dt);
				dirty = true;
			} else {
				animIdx = targetIdx;
			}
			modeSlideAnims.put(m, animIdx);

			float activeX = x + animIdx * segW;
			CanvasRenderer.fillRoundRect(g, activeX + 1, y + 2, segW - 2, 11, 3.0f, 0x36FFFFFF);
			CanvasRenderer.strokeRoundRect(g, activeX + 1, y + 2, segW - 2, 11, 3.0f, 0.65f, 0x56FFFFFF);

			for (int i = 0; i < count; i++) {
				String mode = modes.get(i);
				float sx = x + i * segW;
				float prox = Math.max(0.0f, 1.0f - Math.abs(animIdx - i));
				boolean active = mode.equals(m.getValue());
				int textCol = ColorUtil.lerpColor(0xB8FFFFFF, 0xFFFFFFFF, prox);
				CanvasRenderer.drawTextCentered(g, active ? cr.bold(7.0f) : f, mode, sx, y + 1, segW, 13, textCol);
				addHit("mode:" + m.getName() + ":" + mode, sx, y + 1, segW, 13, btn -> {
					if (btn == InputConstants.MOUSE_BUTTON_LEFT) m.setValue(mode);
				});
			}
		} else {
			CanvasRenderer.drawTextVerticallyCentered(g, f, m.getName(), x, y, 14, 0xDCFFFFFF);
			float cw = Math.max(36, CanvasRenderer.textWidth(g, f, m.getValue()) + 12);
			CanvasRenderer.fillRoundRect(g, x + w - cw, y + 1, cw, 12, 3.5f, 0x24FFFFFF);
			CanvasRenderer.strokeRoundRect(g, x + w - cw, y + 1, cw, 12, 3.5f, 0.7f, 0x3CFFFFFF);
			CanvasRenderer.drawTextCentered(g, cr.bold(6.9f), m.getValue(), x + w - cw, y + 1, cw, 12, 0xFFFFFFFF);
		}
	}

	private void renderInlineSlider(Graphics2D g, CanvasRenderer cr, NumberSetting n, int x, int y, int w, int primary, int secondary, int mouseX, float dt) {
		Font lf = cr.regular(6.9f);
		Font vf = cr.regular(6.9f);
		Icons.drawMiniSlider(g, x + 4, y + 7.5f, 2.5f, 0xB8FFFFFF);
		CanvasRenderer.drawTextVerticallyCentered(g, lf, CanvasRenderer.trimText(g, lf, n.getName(), w - 88), x + 10, y, 15, 0xE0FFFFFF);

		// Ventura 1-row inline slider: [label] [----●---] [value]
		int barW = 46;
		int barX = x + w - barW - 26;
		int barY = y + 6;
		int barH = 2;

		if (draggingSlider == n) {
			double ratio = Math.max(0.0, Math.min(1.0, (double) (mouseX - barX) / barW));
			n.setValue(n.getMin() + ratio * (n.getMax() - n.getMin()));
		}
		double norm = (n.getValue() - n.getMin()) / Math.max(1e-9, n.getMax() - n.getMin());
		float targetFill = (float) Math.max(0.0, Math.min(1.0, norm));
		float animFill = settingAnims.getOrDefault(n, targetFill);
		if (draggingSlider == n) {
			animFill = targetFill;
		} else if (Math.abs(animFill - targetFill) > 0.003f) {
			animFill = ColorUtil.smoothStep(animFill, targetFill, 18.0f, dt);
			dirty = true;
		} else {
			animFill = targetFill;
		}
		settingAnims.put(n, animFill);

		CanvasRenderer.fillRoundRect(g, barX, barY, barW, barH, 1.0f, 0x2CFFFFFF);
		float fillW = Math.max(2.0f, barW * animFill);
		CanvasRenderer.fillRoundRect(g, barX, barY, fillW, barH, 1.0f, 0xEAFFFFFF);

		boolean sliderHover = draggingSlider == n || UiRenderer.isHovered(lastMouseX, lastMouseY, barX - 3, y, barW + 6, 15);
		float targetThumb = sliderHover ? 3.0f : 2.3f;
		float thumbR = sliderHoverAnims.getOrDefault(n, 2.3f);
		if (Math.abs(thumbR - targetThumb) > 0.02f) {
			thumbR = ColorUtil.smoothStep(thumbR, targetThumb, 16.0f, dt);
			dirty = true;
		} else {
			thumbR = targetThumb;
		}
		sliderHoverAnims.put(n, thumbR);
		CanvasRenderer.fillCircle(g, barX + barW * animFill, barY + barH / 2.0f, thumbR, 0xFFFFFFFF);

		String valStr = n.getFormattedValue();
		float vw = CanvasRenderer.textWidth(g, vf, valStr);
		CanvasRenderer.drawTextVerticallyCentered(g, vf, valStr, x + w - vw, y, 15, 0xFFFFFFFF);
	}

	private void renderInlineBool(Graphics2D g, CanvasRenderer cr, BooleanSetting b, int x, int y, int w, int primary, float dt, float animSpeed) {
		CanvasRenderer.drawTextVerticallyCentered(g, cr.regular(7.0f), b.getName(), x, y, 14, 0xE0FFFFFF);
		float target = b.getValue() ? 1.0f : 0.0f;
		float anim = settingAnims.getOrDefault(b, target);
		if (Math.abs(anim - target) > 0.005f) {
			anim = ColorUtil.smoothStep(anim, target, animSpeed, dt);
			dirty = true;
		} else {
			anim = target;
		}
		settingAnims.put(b, anim);

		int swX = x + w - 13;
		int swY = y + 3;
		CanvasRenderer.fillRoundRect(g, swX, swY, 13, 7, 3.5f, ColorUtil.lerpColor(0x28FFFFFF, 0x72FFFFFF, anim));
		CanvasRenderer.strokeRoundRect(g, swX, swY, 13, 7, 3.5f, 0.6f, ColorUtil.lerpColor(0x40FFFFFF, 0x80FFFFFF, anim));
		CanvasRenderer.fillCircle(g, swX + 3.5f + anim * 6.0f, swY + 3.5f, 2.2f, 0xFFFFFFFF);
	}

	private int computePopoverHeight(Module mod) {
		List<Setting<?>> extra = getPopoverSettings(mod);
		int h = 50; // header (28) + keybind (17) + bottom pad
		for (Setting<?> s : extra) {
			h += (s instanceof ColorSetting ? 68 : (s instanceof NumberSetting ? 17 : 18));
		}
		return Math.min(WIN_H, h);
	}

	private void renderPopoverToSideCanvas(int mouseX, int mouseY, int primary, int secondary) {
		popoverH = computePopoverHeight(popoverModule);
		updatePopoverSidePos(popoverY);

		CanvasRenderer pCr = getPopoverCanvas();
		Graphics2D g = pCr.beginFrame();
		g.translate(SHADOW_PAD, SHADOW_PAD);

		// Same Liquid Glass outer shadow + cleared interior as main ClickGUI window
		for (int i = 5; i >= 1; i--) {
			int alpha = Math.round((6 - i) * 3.8f);
			CanvasRenderer.fillRoundRect(g, -i, -i * 0.5f + 2.0f, POPOVER_W + i * 2.0f, popoverH + i * 2.0f, 12 + i * 0.4f,
				ColorUtil.setAlpha(0x000000, alpha));
		}
		Shape panelClip = CanvasRenderer.roundClip(0, 0, POPOVER_W, popoverH, 12);
		g.setClip(panelClip);
		g.setComposite(AlphaComposite.Clear);
		g.fillRect(0, 0, POPOVER_W, popoverH);
		g.setComposite(AlphaComposite.SrcOver);

		// Matching glass header divider
		g.setColor(CanvasRenderer.color(0x22FFFFFF));
		g.fill(new Rectangle2D.Float(0, 26, POPOVER_W, 1));

		int hitsBefore = hitZones.size();
		renderPopover(g, pCr, mouseX - popoverX, mouseY - popoverY, primary, secondary);
		if (hitZones.size() > hitsBefore) {
			hitZones.subList(hitsBefore, hitZones.size()).clear();
		}

		g.setClip(null);
		pCr.upload(g);
	}

	private void renderPopover(Graphics2D g, CanvasRenderer cr, int relMouseX, int relMouseY, int primary, int secondary) {
		List<Setting<?>> extra = getPopoverSettings(popoverModule);

		// Header: module name + Reset
		CanvasRenderer.drawTextVerticallyCentered(g, cr.bold(8.2f), popoverModule.getName(), 10, 6, 15, 0xFFF4F4F6);
		CanvasRenderer.fillRoundRect(g, POPOVER_W - 38, 7, 30, 12, 4.0f, 0x24FFFFFF);
		CanvasRenderer.strokeRoundRect(g, POPOVER_W - 38, 7, 30, 12, 4.0f, 0.65f, 0x3CFFFFFF);
		CanvasRenderer.drawTextCentered(g, cr.regular(6.8f), "Reset", POPOVER_W - 38, 7, 30, 12, 0xFFFFFFFF);

		int sy = 31;
		// Keybind row
		CanvasRenderer.drawTextVerticallyCentered(g, cr.regular(7.2f), "Keybind", 10, sy, 14, 0xFFE8EAF0);
		String bindStr = bindingModule == popoverModule ? "..." : getKeyName(popoverModule.getKeyCode());
		float bw = Math.max(24, CanvasRenderer.textWidth(g, cr.regular(6.8f), bindStr) + 8);
		CanvasRenderer.fillRoundRect(g, POPOVER_W - bw - 10, sy + 1, bw, 12, 3.5f,
			bindingModule == popoverModule ? 0x48FFFFFF : 0x22FFFFFF);
		CanvasRenderer.strokeRoundRect(g, POPOVER_W - bw - 10, sy + 1, bw, 12, 3.5f, 0.65f, 0x3CFFFFFF);
		CanvasRenderer.drawTextCentered(g, cr.regular(6.8f), bindStr, POPOVER_W - bw - 10, sy + 1, bw, 12, 0xFFFFFFFF);
		sy += 17;

		for (Setting<?> s : extra) {
			switch (s) {
				case ColorSetting c -> {
					renderPopoverColor(g, cr, c, 10, sy, POPOVER_W - 20, primary);
					sy += 68;
				}
				case NumberSetting n -> {
					renderInlineSlider(g, cr, n, 10, sy, POPOVER_W - 20, primary, secondary, relMouseX, 0.016f);
					sy += 17;
				}
				case ModeSetting m -> {
					renderInlineMode(g, cr, m, 10, sy, POPOVER_W - 20, primary, 0.016f);
					sy += 18;
				}
				case BooleanSetting b -> {
					renderInlineBool(g, cr, b, 10, sy, POPOVER_W - 20, primary, 0.016f, 12.0f);
					sy += 18;
				}
				default -> {
				}
			}
		}
	}

	private void closePopoverSmoothly() {
		if (popoverModule != null && !closingPopover) {
			closingPopover = true;
			bindingModule = null;
			dirty = true;
		}
	}

	private void renderPopoverColor(Graphics2D g, CanvasRenderer cr, ColorSetting c, int x, int y, int w, int primary) {
		CanvasRenderer.drawTextVerticallyCentered(g, cr.regular(7.2f), c.getName(), x, y, 12, 0xFFE6EAF2);

		int rbW = 24;
		int rbX = x + w - rbW - 15;
		CanvasRenderer.fillRoundRect(g, rbX, y + 1, rbW, 10, 3, c.isRainbow() ? ColorUtil.setAlpha(primary, 85) : 0x12FFFFFF);
		CanvasRenderer.drawTextCentered(g, cr.regular(6.5f), "RGB", rbX, y + 1, rbW, 10, c.isRainbow() ? 0xFFFFFFFF : 0xFF8B8FA3);
		CanvasRenderer.fillRoundRect(g, x + w - 11, y + 1, 11, 10, 3, c.getEffectiveColor());

		float[] hsb = c.getHsb();
		int sbY = y + 15;
		int sbW = w - 14;
		int sbH = 34;

		int relMouseX = lastMouseX - popoverX;
		int relMouseY = lastMouseY - popoverY;

		if (draggingColorSb == c) {
			float s = Math.max(0.0f, Math.min(1.0f, (float) (relMouseX - x) / sbW));
			float b = 1.0f - Math.max(0.0f, Math.min(1.0f, (float) (relMouseY - sbY) / sbH));
			c.setFromHsb(hsb[0], s, b, c.getAlpha());
			hsb = c.getHsb();
		}

		Shape prevClip = g.getClip();
		g.clip(CanvasRenderer.roundClip(x, sbY, sbW, sbH, 4));
		g.setPaint(new GradientPaint(x, sbY, Color.WHITE, x + sbW, sbY, new Color(Color.HSBtoRGB(hsb[0], 1.0f, 1.0f))));
		g.fillRect(x, sbY, sbW, sbH);
		g.setPaint(new GradientPaint(x, sbY, new Color(0, 0, 0, 0), x, sbY + sbH, Color.BLACK));
		g.fillRect(x, sbY, sbW, sbH);
		g.setClip(prevClip);

		CanvasRenderer.fillCircle(g, x + hsb[1] * sbW, sbY + (1.0f - hsb[2]) * sbH, 2.8f, 0xFFFFFFFF);
		CanvasRenderer.fillCircle(g, x + hsb[1] * sbW, sbY + (1.0f - hsb[2]) * sbH, 1.6f, c.getValue() | 0xFF000000);

		int hueX = x + sbW + 5;
		int hueW = 8;
		if (draggingColorHue == c) {
			float h = Math.max(0.0f, Math.min(1.0f, (float) (relMouseY - sbY) / sbH));
			c.setFromHsb(h, hsb[1], hsb[2], c.getAlpha());
			hsb = c.getHsb();
		}
		g.clip(CanvasRenderer.roundClip(hueX, sbY, hueW, sbH, 3));
		for (int i = 0; i < sbH; i++) {
			g.setColor(new Color(Color.HSBtoRGB((float) i / Math.max(1, sbH - 1), 1.0f, 1.0f)));
			g.fillRect(hueX, sbY + i, hueW, 1);
		}
		g.setClip(prevClip);
		CanvasRenderer.fillRoundRect(g, hueX - 1, sbY + hsb[0] * (sbH - 2), hueW + 2, 2.2f, 1, 0xFFFFFFFF);

		int alphaY = sbY + sbH + 5;
		if (draggingColorAlpha == c) {
			int alpha = Math.round(Math.max(0.0f, Math.min(1.0f, (float) (relMouseX - x) / w)) * 255.0f);
			c.setValue(ColorUtil.setAlpha(c.getValue(), alpha));
		}
		CanvasRenderer.fillRoundGradient(g, x, alphaY, w, 5, 2.5f,
			ColorUtil.setAlpha(c.getValue(), 15), ColorUtil.setAlpha(c.getValue(), 255));
		CanvasRenderer.fillCircle(g, x + (c.getAlpha() / 255.0f) * w, alphaY + 2.5f, 2.8f, 0xFFFFFFFF);
	}

	private int toLocalX(double rawX) {
		float scale = MehrVisualsClient.getModuleManager().getClickGuiModule().guiScale.getFloat();
		float centerX = winX + WIN_W / 2.0f;
		return (int) Math.round((rawX - centerX) / scale + centerX) - winX;
	}

	private int toLocalY(double rawY) {
		float scale = MehrVisualsClient.getModuleManager().getClickGuiModule().guiScale.getFloat();
		float centerY = winY + WIN_H / 2.0f;
		return (int) Math.round((rawY - centerY) / scale + centerY) - winY;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (closing) {
			return true;
		}
		dirty = true;
		int mx = toLocalX(event.x());
		int my = toLocalY(event.y());
		int button = event.button();

		// Popover interaction first
		if (popoverModule != null && !closingPopover) {
			if (UiRenderer.isHovered(mx, my, popoverX, popoverY, POPOVER_W, popoverH)) {
				return handlePopoverClick(mx, my, button) || true;
			}
			closePopoverSmoothly();
		}

		// Exact HitZone dispatch (topmost drawn element first!)
		for (int i = hitZones.size() - 1; i >= 0; i--) {
			HitZone hz = hitZones.get(i);
			if (hz.contains(mx, my)) {
				hz.action().accept(button);
				return true;
			}
		}

		setSearchFocused(false);

		// Cards grid inline settings (sliders, modes, bools, right-click toggle)
		int areaX = SIDEBAR_W + 12;
		int areaY = HEADER_H + 10;
		int areaW = WIN_W - SIDEBAR_W - 24;
		int areaH = WIN_H - HEADER_H - 18;
		if (UiRenderer.isHovered(mx, my, areaX, areaY, areaW, areaH)) {
			List<Module> modules = getFilteredModules();
			int rowY = areaY - Math.round(contentScroll);
			for (int i = 0; i < modules.size(); i += 2) {
				Module m0 = modules.get(i);
				Module m1 = (i + 1 < modules.size()) ? modules.get(i + 1) : null;
				int rowH = Math.max(computeCardHeight(m0), m1 != null ? computeCardHeight(m1) : 0);

				if (UiRenderer.isHovered(mx, my, areaX, rowY, CARD_W, rowH)) {
					if (handleCardClick(m0, areaX, rowY, CARD_W, mx, my, button)) {
						return true;
					}
				}
				if (m1 != null && UiRenderer.isHovered(mx, my, areaX + CARD_W + CARD_GAP, rowY, CARD_W, rowH)) {
					if (handleCardClick(m1, areaX + CARD_W + CARD_GAP, rowY, CARD_W, mx, my, button)) {
						return true;
					}
				}
				rowY += rowH + CARD_GAP;
			}
		}

		// Window dragging (empty header or sidebar background)
		if (button == InputConstants.MOUSE_BUTTON_LEFT && (UiRenderer.isHovered(mx, my, 0, 0, WIN_W, HEADER_H)
			|| UiRenderer.isHovered(mx, my, 0, 0, SIDEBAR_W, WIN_H))) {
			draggingWindow = true;
			dragOffsetX = event.x() - winX;
			dragOffsetY = event.y() - winY;
			return true;
		}

		// Dragging any enabled HUD element outside ClickGUI window (Shift or Right-drag moves whole connected Liquid Glass cluster)
		boolean hudDragBtn = (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT);
		if (hudDragBtn && !UiRenderer.isHovered(mx, my, 0, 0, WIN_W, WIN_H)) {
			for (int hudType = 0; hudType <= 7; hudType++) {
				if (isHudHovered(hudType, event.x(), event.y())) {
					int[] b = getHudBounds(hudType);
					draggingHudIndex = hudType;
					hudGrabX = event.x() - b[0];
					hudGrabY = event.y() - b[1];

					boolean shiftHeld = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
						|| InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
					draggingCluster = (hudType != 3) && (button == InputConstants.MOUSE_BUTTON_RIGHT || shiftHeld);
					clusterStartRel.clear();
					if (draggingCluster) {
						var group = com.mehrvisuals.visual.HudGlassComposer.getConnectedCluster(hudType, this.width, this.height);
						if (group.size() <= 1) {
							draggingCluster = false;
						} else {
							for (int member : group) {
								int[] mb = getHudBounds(member);
								clusterStartRel.put(member, new double[]{mb[0] - b[0], mb[1] - b[1]});
							}
						}
					}
					return true;
				}
			}
		}

		return super.mouseClicked(event, doubleClick);
	}

	private boolean handleCardClick(Module mod, int x, int y, int w, int mx, int my, int button) {
		// Right-click card header toggles module
		if (button == InputConstants.MOUSE_BUTTON_RIGHT && UiRenderer.isHovered(mx, my, x, y, w, 21)) {
			mod.toggle();
			return true;
		}

		int sy = y + 23;
		for (Setting<?> s : getInlineSettings(mod)) {
			int sh = 16;
			if (UiRenderer.isHovered(mx, my, x + 6, sy, w - 12, sh)) {
				if (s instanceof ModeSetting m) {
					m.cycle(button == InputConstants.MOUSE_BUTTON_RIGHT ? -1 : 1);
					return true;
				}
				if (s instanceof NumberSetting n && button == InputConstants.MOUSE_BUTTON_LEFT) {
					int innerW = w - 16;
					draggingSlider = n;
					draggingSliderW = 46;
					draggingSliderX = (x + 8) + innerW - 46 - 26;
					updateSliderFromMouse(mx);
					return true;
				}
				if (s instanceof BooleanSetting b && button == InputConstants.MOUSE_BUTTON_LEFT) {
					b.toggle();
					return true;
				}
			}
			sy += sh;
		}
		return false;
	}

	private boolean handlePopoverClick(int mx, int my, int button) {
		int px = popoverX;
		int py = popoverY;
		if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, px + POPOVER_W - 38, py + 7, 30, 12)) {
			popoverModule.getSettings().forEach(Setting::reset);
			return true;
		}
		int sy = py + 31;
		if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, px + 8, sy, POPOVER_W - 16, 15)) {
			bindingModule = (bindingModule == popoverModule) ? null : popoverModule;
			return true;
		}
		sy += 17;
		for (Setting<?> s : getPopoverSettings(popoverModule)) {
			int sh = (s instanceof ColorSetting ? 68 : (s instanceof NumberSetting ? 17 : 18));
			if (UiRenderer.isHovered(mx, my, px + 8, sy, POPOVER_W - 16, sh)) {
				switch (s) {
					case ColorSetting c -> {
						int w = POPOVER_W - 20;
						int x = px + 10;
						int rbW = 24;
						int rbX = x + w - rbW - 15;
						if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, rbX, sy + 1, rbW, 10)) {
							c.setRainbow(!c.isRainbow());
							return true;
						}
						int sbY = sy + 15;
						int sbW = w - 14;
						int sbH = 34;
						if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, x, sbY, sbW, sbH)) {
							draggingColorSb = c;
							return true;
						}
						if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, x + sbW + 5, sbY, 8, sbH)) {
							draggingColorHue = c;
							return true;
						}
						if (button == InputConstants.MOUSE_BUTTON_LEFT && UiRenderer.isHovered(mx, my, x, sbY + sbH + 5, w, 6)) {
							draggingColorAlpha = c;
							return true;
						}
					}
					case NumberSetting n -> {
						if (button == InputConstants.MOUSE_BUTTON_LEFT) {
							int innerW = POPOVER_W - 20;
							draggingSlider = n;
							draggingSliderW = 46;
							draggingSliderX = (px + 10) + innerW - 46 - 26;
							updateSliderFromMouse(mx);
							return true;
						}
					}
					case ModeSetting m -> {
						m.cycle(button == InputConstants.MOUSE_BUTTON_RIGHT ? -1 : 1);
						return true;
					}
					case BooleanSetting b -> {
						if (button == InputConstants.MOUSE_BUTTON_LEFT) {
							b.toggle();
							return true;
						}
					}
					default -> {
					}
				}
			}
			sy += sh;
		}
		return false;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingHudIndex >= 0) {
			draggingHudIndex = -1;
			draggingCluster = false;
			clusterStartRel.clear();
			snapGuideX = false;
			snapGuideY = false;
			dockWeldV = false;
			dockWeldH = false;
			MehrVisualsClient.getConfigManager().save();
		}
		draggingWindow = false;
		draggingSlider = null;
		draggingColorSb = null;
		draggingColorHue = null;
		draggingColorAlpha = null;
		dirty = true;
		return super.mouseReleased(event);
	}

	private void updateSliderFromMouse(int mx) {
		if (draggingSlider != null && draggingSliderW > 0) {
			double ratio = Math.max(0.0, Math.min(1.0, (double) (mx - draggingSliderX) / draggingSliderW));
			draggingSlider.setValue(draggingSlider.getMin() + ratio * (draggingSlider.getMax() - draggingSlider.getMin()));
			dirty = true;
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (draggingHudIndex >= 0) {
			dragHudWithSnap(draggingHudIndex, event.x(), event.y());
			return true;
		}
		if (draggingWindow) {
			winX = (int) Math.round(event.x() - dragOffsetX);
			winY = (int) Math.round(event.y() - dragOffsetY);
			clampWindowPosition();
			return true;
		}
		if (draggingSlider != null) {
			updateSliderFromMouse(toLocalX(event.x()));
			return true;
		}
		if (draggingColorSb != null || draggingColorHue != null || draggingColorAlpha != null) {
			lastMouseX = toLocalX(event.x());
			lastMouseY = toLocalY(event.y());
			dirty = true;
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	private void dragHudWithSnap(int activeType, double mouseX, double mouseY) {
		snapGuideX = false;
		snapGuideY = false;
		dockWeldV = false;
		dockWeldH = false;

		if (draggingCluster && clusterStartRel.size() > 1) {
			double leadLeft = mouseX - hudGrabX;
			double leadTop = mouseY - hudGrabY;
			double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE;
			double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
			for (var entry : clusterStartRel.entrySet()) {
				int[] mb = getHudBounds(entry.getKey());
				double lx = leadLeft + entry.getValue()[0];
				double ly = leadTop + entry.getValue()[1];
				minX = Math.min(minX, lx);
				minY = Math.min(minY, ly);
				maxX = Math.max(maxX, lx + mb[2]);
				maxY = Math.max(maxY, ly + mb[3]);
			}
			double clusterCx = (minX + maxX) * 0.5;
			double clusterCy = (minY + maxY) * 0.5;
			double screenCx = this.width * 0.5;
			double screenCy = this.height * 0.5;
			if (Math.abs(clusterCx - screenCx) <= 6.5) {
				leadLeft += screenCx - clusterCx;
				snapGuideX = true;
				snapGuideXPos = (int) Math.round(screenCx);
			}
			if (Math.abs(clusterCy - screenCy) <= 6.5) {
				leadTop += screenCy - clusterCy;
				snapGuideY = true;
				snapGuideYPos = (int) Math.round(screenCy);
			}
			for (var entry : clusterStartRel.entrySet()) {
				int member = entry.getKey();
				double mx = leadLeft + entry.getValue()[0];
				double my = leadTop + entry.getValue()[1];
				moveHudTo(member, mx + hudGrabX, my + hudGrabY);
			}
			return;
		}

		int[] b = getHudBounds(activeType);
		int w = b[2];
		int h = b[3];

		double rawLeft = mouseX - hudGrabX;
		double rawTop = mouseY - hudGrabY;
		double cx = rawLeft + w * 0.5;
		double cy = rawTop + h * 0.5;

		double screenCx = this.width * 0.5;
		double screenCy = this.height * 0.5;

		double bestDx = 6.5;
		double bestSnapX = 0;
		if (Math.abs(cx - screenCx) <= bestDx) {
			bestDx = Math.abs(cx - screenCx);
			bestSnapX = screenCx;
			snapGuideX = true;
		}
		double bestDy = 6.5;
		double bestSnapY = 0;
		if (Math.abs(cy - screenCy) <= bestDy) {
			bestDy = Math.abs(cy - screenCy);
			bestSnapY = screenCy;
			snapGuideY = true;
		}

		// Liquid Glass edge docking (when dragging any Liquid Glass HUD near another Liquid Glass HUD)
		boolean isGlassHud = (activeType != 3);
		double dockDist = 7.5;
		for (int other = 0; other <= 7; other++) {
			if (other == activeType || !isHudEnabled(other)) continue;
			int[] ob = getHudBounds(other);
			double ocx = ob[0] + ob[2] * 0.5;
			double ocy = ob[1] + ob[3] * 0.5;

			double dx = Math.abs(cx - ocx);
			if (dx <= 5.0 && (!snapGuideX || dx < bestDx)) {
				bestDx = dx;
				bestSnapX = ocx;
				snapGuideX = true;
			}
			double dy = Math.abs(cy - ocy);
			if (dy <= 5.0 && (!snapGuideY || dy < bestDy)) {
				bestDy = dy;
				bestSnapY = ocy;
				snapGuideY = true;
			}

			if (!isGlassHud || other == 3) continue;

			// Side-by-side magnetic dock (right-to-left or left-to-right when Y overlaps)
			boolean yOverlap = (rawTop + h > ob[1] - 4) && (rawTop < ob[1] + ob[3] + 4);
			if (yOverlap) {
				if (Math.abs((rawLeft + w) - ob[0]) <= dockDist) {
					rawLeft = ob[0] - w;
					snapGuideX = false;
					if (Math.abs(cy - ocy) <= 9.0) {
						rawTop = ocy - h * 0.5;
						snapGuideY = false;
					}
					dockWeldV = true;
					dockWeldCoord = ob[0];
					dockWeldSpanA = (int) Math.min(rawTop, ob[1]);
					dockWeldSpanB = (int) Math.max(rawTop + h, ob[1] + ob[3]);
				} else if (Math.abs(rawLeft - (ob[0] + ob[2])) <= dockDist) {
					rawLeft = ob[0] + ob[2];
					snapGuideX = false;
					if (Math.abs(cy - ocy) <= 9.0) {
						rawTop = ocy - h * 0.5;
						snapGuideY = false;
					}
					dockWeldV = true;
					dockWeldCoord = ob[0] + ob[2];
					dockWeldSpanA = (int) Math.min(rawTop, ob[1]);
					dockWeldSpanB = (int) Math.max(rawTop + h, ob[1] + ob[3]);
				}
			}

			// Stacked magnetic dock (bottom-to-top or top-to-bottom when X overlaps)
			boolean xOverlap = (rawLeft + w > ob[0] - 4) && (rawLeft < ob[0] + ob[2] + 4);
			if (xOverlap) {
				if (Math.abs((rawTop + h) - ob[1]) <= dockDist) {
					rawTop = ob[1] - h;
					snapGuideY = false;
					if (Math.abs(cx - ocx) <= 11.0) {
						rawLeft = ocx - w * 0.5;
						snapGuideX = false;
					}
					dockWeldH = true;
					dockWeldCoord = ob[1];
					dockWeldSpanA = (int) Math.min(rawLeft, ob[0]);
					dockWeldSpanB = (int) Math.max(rawLeft + w, ob[0] + ob[2]);
				} else if (Math.abs(rawTop - (ob[1] + ob[3])) <= dockDist) {
					rawTop = ob[1] + ob[3];
					snapGuideY = false;
					if (Math.abs(cx - ocx) <= 11.0) {
						rawLeft = ocx - w * 0.5;
						snapGuideX = false;
					}
					dockWeldH = true;
					dockWeldCoord = ob[1] + ob[3];
					dockWeldSpanA = (int) Math.min(rawLeft, ob[0]);
					dockWeldSpanB = (int) Math.max(rawLeft + w, ob[0] + ob[2]);
				}
			}
		}

		if (snapGuideX) {
			rawLeft = bestSnapX - w * 0.5;
			snapGuideXPos = (int) Math.round(bestSnapX);
		}
		if (snapGuideY) {
			rawTop = bestSnapY - h * 0.5;
			snapGuideYPos = (int) Math.round(bestSnapY);
		}

		moveHudTo(activeType, rawLeft + hudGrabX, rawTop + hudGrabY);
	}

	private void moveHudTo(int activeType, double adjustedX, double adjustedY) {
		switch (activeType) {
			case 0 -> com.mehrvisuals.visual.TargetHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 1 -> com.mehrvisuals.visual.CoordinatesHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 2 -> com.mehrvisuals.visual.WatermarkHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 3 -> com.mehrvisuals.visual.DynamicIslandRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 4 -> com.mehrvisuals.visual.PotionEffectsHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 5 -> com.mehrvisuals.visual.CompassHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			case 6 -> com.mehrvisuals.visual.BiomeHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
			default -> com.mehrvisuals.visual.ArmorHudRenderer.dragTo(adjustedX, adjustedY, hudGrabX, hudGrabY, this.width, this.height);
		}
	}

	private boolean isHudHovered(int type, double mx, double my) {
		return switch (type) {
			case 0 -> com.mehrvisuals.visual.TargetHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 1 -> com.mehrvisuals.visual.CoordinatesHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 2 -> com.mehrvisuals.visual.WatermarkHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 3 -> com.mehrvisuals.visual.DynamicIslandRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 4 -> com.mehrvisuals.visual.PotionEffectsHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 5 -> com.mehrvisuals.visual.CompassHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			case 6 -> com.mehrvisuals.visual.BiomeHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
			default -> com.mehrvisuals.visual.ArmorHudRenderer.isEnabledAndHovered(mx, my, this.width, this.height);
		};
	}

	private int[] getHudBounds(int type) {
		return switch (type) {
			case 0 -> com.mehrvisuals.visual.TargetHudRenderer.getScreenBounds(this.width, this.height);
			case 1 -> com.mehrvisuals.visual.CoordinatesHudRenderer.getScreenBounds(this.width, this.height);
			case 2 -> com.mehrvisuals.visual.WatermarkHudRenderer.getScreenBounds(this.width, this.height);
			case 3 -> com.mehrvisuals.visual.DynamicIslandRenderer.getScreenBounds(this.width, this.height);
			case 4 -> com.mehrvisuals.visual.PotionEffectsHudRenderer.getScreenBounds(this.width, this.height);
			case 5 -> com.mehrvisuals.visual.CompassHudRenderer.getScreenBounds(this.width, this.height);
			case 6 -> com.mehrvisuals.visual.BiomeHudRenderer.getScreenBounds(this.width, this.height);
			default -> com.mehrvisuals.visual.ArmorHudRenderer.getScreenBounds(this.width, this.height);
		};
	}

	private boolean isHudEnabled(int type) {
		return switch (type) {
			case 0 -> MehrVisualsClient.getModuleManager().getTargetHudModule().isEnabled();
			case 1 -> MehrVisualsClient.getModuleManager().getCoordinatesModule().isEnabled();
			case 2 -> MehrVisualsClient.getModuleManager().getWatermarkModule().isEnabled();
			case 3 -> MehrVisualsClient.getModuleManager().getDynamicIslandModule().isEnabled();
			case 4 -> MehrVisualsClient.getModuleManager().getPotionsModule().isEnabled();
			case 5 -> MehrVisualsClient.getModuleManager().getCompassModule().isEnabled();
			case 6 -> MehrVisualsClient.getModuleManager().getBiomeModule().isEnabled();
			default -> MehrVisualsClient.getModuleManager().getArmorHudModule().isEnabled();
		};
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		dirty = true;
		int mx = toLocalX(mouseX);
		int my = toLocalY(mouseY);
		if (UiRenderer.isHovered(mx, my, SIDEBAR_W, HEADER_H, WIN_W - SIDEBAR_W, WIN_H - HEADER_H)) {
			targetContentScroll = Math.max(0, targetContentScroll - (float) verticalAmount * 16.0f);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		dirty = true;
		int key = event.key();
		if (bindingModule != null) {
			if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
				bindingModule.setKeyCode(-1);
			} else {
				bindingModule.setKeyCode(key);
			}
			bindingModule = null;
			return true;
		}

		if (MehrVisualsClient.getOpenGuiKey().matches(event)) {
			if (closing) {
				closing = false;
			} else {
				startClosing();
			}
			return true;
		}

		if (searchFocused) {
			if (key == InputConstants.KEY_ESCAPE) {
				setSearchFocused(false);
				return true;
			}
			if (key == InputConstants.KEY_BACKSPACE && !searchQuery.isEmpty()) {
				searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
				targetContentScroll = 0;
				contentTransition = 0.0f;
				return true;
			}
		}

		if (key == InputConstants.KEY_TAB) {
			List<Category> cats = List.of(Category.values());
			if (favouritesOnly) {
				favouritesOnly = false;
				selectedCategory = null;
			} else if (selectedCategory == null) {
				selectedCategory = cats.getFirst();
			} else {
				int idx = cats.indexOf(selectedCategory);
				if (idx + 1 < cats.size()) {
					selectedCategory = cats.get(idx + 1);
				} else {
					favouritesOnly = true;
				}
			}
			savedCategory = selectedCategory;
			savedFavouritesOnly = favouritesOnly;
			targetContentScroll = 0;
			contentTransition = 0.0f;
			return true;
		}

		if (key == InputConstants.KEY_ESCAPE) {
			if (popoverModule != null && !closingPopover) {
				closePopoverSmoothly();
			} else {
				startClosing();
			}
			return true;
		}

		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (searchFocused && event.isAllowedChatCharacter()) {
			searchQuery += event.codepointAsString();
			targetContentScroll = 0;
			contentTransition = 0.0f;
			dirty = true;
			return true;
		}
		return super.charTyped(event);
	}

	private String getKeyName(int keyCode) {
		if (keyCode <= 0) {
			return "NONE";
		}
		String name = InputConstants.Type.KEYBOARD.getOrCreate(keyCode).getDisplayName().getString();
		if (name != null && !name.isBlank()) {
			return name.toUpperCase(Locale.ROOT);
		}
		return "K" + keyCode;
	}
}

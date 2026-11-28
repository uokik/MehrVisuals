package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.LiquidGlassRenderer;
import com.mehrvisuals.module.impl.ClickGuiModule;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Orchestrates proximity-based iPhone iOS 26 Liquid Glass metaball fusion
 * with automatic row/column dimension matching and zero-seam SDF unioning.
 */
public final class HudGlassComposer {
	public static final float MERGE_RANGE_PX = 20.0f;
	private static final float EQUALIZE_RANGE_PX = 14.0f;
	private static final float WELD_GAP_PX = 3.5f;

	@FunctionalInterface
	public interface ForegroundDrawer {
		void draw(GuiGraphicsExtractor graphics, boolean merged, float offsetX, float offsetY);
	}

	public static final class PreparedHud {
		public final int hudId;
		public final List<LiquidGlassRenderer.ClusterBox> boxes;
		public final float alpha;
		public final ForegroundDrawer foreground;

		public PreparedHud(int hudId, List<LiquidGlassRenderer.ClusterBox> boxes, float alpha, ForegroundDrawer foreground) {
			this.hudId = hudId;
			this.boxes = boxes;
			this.alpha = alpha;
			this.foreground = foreground;
		}
	}

	private HudGlassComposer() {
	}

	public static void renderAll(GuiGraphicsExtractor mcGraphics, DeltaTracker deltaTracker) {
		List<PreparedHud> active = new ArrayList<>(6);
		addIfPresent(active, TargetHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, CoordinatesHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, WatermarkHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, PotionEffectsHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, CompassHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, BiomeHudRenderer.prepareHud(mcGraphics, deltaTracker));
		addIfPresent(active, ArmorHudRenderer.prepareHud(mcGraphics, deltaTracker));

		if (active.isEmpty()) {
			return;
		}

		int n = active.size();
		boolean[] visited = new boolean[n];
		boolean[] mergedFlag = new boolean[n];
		float[] fgOffsetX = new float[n];
		float[] fgOffsetY = new float[n];
		List<List<Integer>> clusters = new ArrayList<>();

		for (int i = 0; i < n; i++) {
			if (visited[i]) continue;
			List<Integer> comp = new ArrayList<>();
			List<Integer> queue = new ArrayList<>();
			visited[i] = true;
			queue.add(i);
			for (int q = 0; q < queue.size(); q++) {
				int cur = queue.get(q);
				comp.add(cur);
				if (active.get(cur).alpha < 0.45f) {
					continue;
				}
				for (int j = 0; j < n; j++) {
					if (visited[j] || active.get(j).alpha < 0.45f) continue;
					if (minEdgeDistance(active.get(cur).boxes, active.get(j).boxes) <= MERGE_RANGE_PX) {
						visited[j] = true;
						queue.add(j);
					}
				}
			}
			clusters.add(comp);
		}

		ClickGuiModule gui = MehrVisualsClient.getModuleManager().getClickGuiModule();
		float tint = gui.glassTint.getFloat();
		float refract = gui.refraction.getFloat();

		LiquidGlassRenderer.beginMergeFrame();
		int clusterId = 0;

		for (List<Integer> comp : clusters) {
			if (comp.size() == 1) {
				int idx = comp.get(0);
				PreparedHud p = active.get(idx);
				for (LiquidGlassRenderer.ClusterBox b : p.boxes) {
					if (clusterId < LiquidGlassRenderer.MAX_CLUSTERS) {
						submitClusterPass(mcGraphics, clusterId++, List.of(b), 0.0f, tint, refract, p.alpha);
					} else {
						LiquidGlassRenderer.draw(mcGraphics, Math.round(b.x()), Math.round(b.y()),
							Math.round(b.w()), Math.round(b.h()), b.cornerRadius(), tint, refract, p.alpha);
					}
				}
			} else {
				float minGap = Float.MAX_VALUE;
				float clusterAlpha = 0.0f;
				for (int idxA : comp) {
					PreparedHud pa = active.get(idxA);
					clusterAlpha = Math.max(clusterAlpha, pa.alpha);
					for (int idxB : comp) {
						if (idxA < idxB) {
							minGap = Math.min(minGap, minEdgeDistance(pa.boxes, active.get(idxB).boxes));
						}
					}
				}

				float smoothK = computeSmoothK(minGap);
				boolean hideInnerBorders = minGap <= 13.0f;
				for (int idx : comp) {
					mergedFlag[idx] = hideInnerBorders;
				}

				List<LiquidGlassRenderer.ClusterBox> allBoxes = equalizeAndWeldGeometry(active, comp, fgOffsetX, fgOffsetY);
				if (clusterId < LiquidGlassRenderer.MAX_CLUSTERS && allBoxes.size() <= LiquidGlassRenderer.MAX_BOXES_PER_CLUSTER) {
					float effK = allBoxes.size() <= 1 ? 0.0f : smoothK;
					submitClusterPass(mcGraphics, clusterId++, allBoxes, effK, tint, refract, clusterAlpha);
				} else {
					for (int idx : comp) {
						PreparedHud p = active.get(idx);
						mergedFlag[idx] = false;
						fgOffsetX[idx] = 0.0f;
						fgOffsetY[idx] = 0.0f;
						for (LiquidGlassRenderer.ClusterBox b : p.boxes) {
							LiquidGlassRenderer.draw(mcGraphics, Math.round(b.x()), Math.round(b.y()),
								Math.round(b.w()), Math.round(b.h()), b.cornerRadius(), tint, refract, p.alpha);
						}
					}
				}
			}
		}

		LiquidGlassRenderer.uploadMergeFrame();

		for (int i = 0; i < n; i++) {
			active.get(i).foreground.draw(mcGraphics, mergedFlag[i], fgOffsetX[i], fgOffsetY[i]);
		}
	}

	/**
	 * 1) Equalizes heights of side-by-side pills & widths of stacked cards.
	 * 2) Collapses flush colinear boxes into ONE seamless rounded box (zero waist pinch!).
	 * 3) Extends internal touching edges on L/T-junctions so concave corners fillet smoothly without seam notches.
	 */
	private static List<LiquidGlassRenderer.ClusterBox> equalizeAndWeldGeometry(
		List<PreparedHud> active, List<Integer> comp, float[] fgOffsetX, float[] fgOffsetY
	) {
		int m = comp.size();
		boolean[] singleBox = new boolean[m];
		float[] x = new float[m];
		float[] y = new float[m];
		float[] w = new float[m];
		float[] h = new float[m];
		float[] r = new float[m];
		float[] origX = new float[m];
		float[] origY = new float[m];

		for (int i = 0; i < m; i++) {
			PreparedHud p = active.get(comp.get(i));
			if (p.boxes.size() == 1) {
				LiquidGlassRenderer.ClusterBox b = p.boxes.get(0);
				singleBox[i] = true;
				x[i] = origX[i] = b.x();
				y[i] = origY[i] = b.y();
				w[i] = b.w();
				h[i] = b.h();
				r[i] = b.cornerRadius();
			}
		}

		// Row-linked equalization (side-by-side widgets -> unified height & vertical center)
		boolean[] rowVis = new boolean[m];
		for (int i = 0; i < m; i++) {
			if (!singleBox[i] || rowVis[i]) continue;
			List<Integer> rowGroup = new ArrayList<>();
			rowVis[i] = true;
			rowGroup.add(i);
			for (int q = 0; q < rowGroup.size(); q++) {
				int a = rowGroup.get(q);
				for (int b = 0; b < m; b++) {
					if (!singleBox[b] || rowVis[b]) continue;
					if (isRowNeighbor(x[a], y[a], w[a], h[a], x[b], y[b], w[b], h[b])) {
						rowVis[b] = true;
						rowGroup.add(b);
					}
				}
			}
			if (rowGroup.size() > 1) {
				float maxH = 0.0f;
				float maxR = 0.0f;
				float cySum = 0.0f;
				float minGap = EQUALIZE_RANGE_PX;
				for (int k : rowGroup) {
					maxH = Math.max(maxH, h[k]);
					maxR = Math.max(maxR, r[k]);
					cySum += (y[k] + h[k] * 0.5f);
					for (int k2 : rowGroup) {
						if (k < k2) {
							float g = Math.max(0.0f, Math.max(x[k] - (x[k2] + w[k2]), x[k2] - (x[k] + w[k])));
							minGap = Math.min(minGap, g);
						}
					}
				}
				float blend = clamp01(1.0f - minGap / EQUALIZE_RANGE_PX);
				float targetCy = cySum / rowGroup.size();
				for (int k : rowGroup) {
					float newH = lerp(h[k], maxH, blend);
					float curCy = y[k] + h[k] * 0.5f;
					float newCy = lerp(curCy, targetCy, blend);
					y[k] = newCy - newH * 0.5f;
					h[k] = newH;
					r[k] = lerp(r[k], Math.min(maxR, newH * 0.5f), blend);
				}
			}
		}

		// Column-linked equalization (stacked widgets -> unified width & horizontal center)
		boolean[] colVis = new boolean[m];
		for (int i = 0; i < m; i++) {
			if (!singleBox[i] || colVis[i]) continue;
			List<Integer> colGroup = new ArrayList<>();
			colVis[i] = true;
			colGroup.add(i);
			for (int q = 0; q < colGroup.size(); q++) {
				int a = colGroup.get(q);
				for (int b = 0; b < m; b++) {
					if (!singleBox[b] || colVis[b]) continue;
					if (isColumnNeighbor(x[a], y[a], w[a], h[a], x[b], y[b], w[b], h[b])) {
						colVis[b] = true;
						colGroup.add(b);
					}
				}
			}
			if (colGroup.size() > 1) {
				float maxW = 0.0f;
				float cxSum = 0.0f;
				float minGap = EQUALIZE_RANGE_PX;
				for (int k : colGroup) {
					maxW = Math.max(maxW, w[k]);
					cxSum += (x[k] + w[k] * 0.5f);
					for (int k2 : colGroup) {
						if (k < k2) {
							float g = Math.max(0.0f, Math.max(y[k] - (y[k2] + h[k2]), y[k2] - (y[k] + h[k])));
							minGap = Math.min(minGap, g);
						}
					}
				}
				float blend = clamp01(1.0f - minGap / EQUALIZE_RANGE_PX);
				float targetCx = cxSum / colGroup.size();
				for (int k : colGroup) {
					float newW = lerp(w[k], maxW, blend);
					float curCx = x[k] + w[k] * 0.5f;
					float newCx = lerp(curCx, targetCx, blend);
					x[k] = newCx - newW * 0.5f;
					w[k] = newW;
				}
			}
		}

		List<LiquidGlassRenderer.ClusterBox> boxes = new ArrayList<>();
		for (int i = 0; i < m; i++) {
			int globalIdx = comp.get(i);
			PreparedHud p = active.get(globalIdx);
			if (singleBox[i]) {
				LiquidGlassRenderer.ClusterBox orig = p.boxes.get(0);
				fgOffsetX[globalIdx] = (x[i] + (w[i] - orig.w()) * 0.5f) - origX[i];
				fgOffsetY[globalIdx] = (y[i] + (h[i] - orig.h()) * 0.5f) - origY[i];
				boxes.add(new LiquidGlassRenderer.ClusterBox(x[i], y[i], w[i], h[i], r[i]));
			} else {
				boxes.addAll(p.boxes);
			}
		}

		return weldAlignedBoxes(boxes);
	}

	/**
	 * Eliminates waist pinches on docked edges: merges colinear flush boxes into a single unified
	 * rounded rectangle and tucks inner corners inside adjacent step neighbors on T/L shapes.
	 */
	private static List<LiquidGlassRenderer.ClusterBox> weldAlignedBoxes(List<LiquidGlassRenderer.ClusterBox> input) {
		List<LiquidGlassRenderer.ClusterBox> list = new ArrayList<>(input);
		boolean mergedAny = true;
		while (mergedAny) {
			mergedAny = false;
			outer:
			for (int i = 0; i < list.size(); i++) {
				for (int j = i + 1; j < list.size(); j++) {
					LiquidGlassRenderer.ClusterBox a = list.get(i);
					LiquidGlassRenderer.ClusterBox b = list.get(j);
					LiquidGlassRenderer.ClusterBox unified = tryMergeColinear(a, b);
					if (unified != null) {
						list.set(i, unified);
						list.remove(j);
						mergedAny = true;
						break outer;
					}
				}
			}
		}

		if (list.size() <= 1) {
			return list;
		}

		// For L / T junctions (different heights side-by-side or different widths stacked):
		// tuck the docked inner corners slightly inside the neighbor so no hourglass notch forms on the straight side.
		List<LiquidGlassRenderer.ClusterBox> out = new ArrayList<>(list.size());
		for (int i = 0; i < list.size(); i++) {
			LiquidGlassRenderer.ClusterBox a = list.get(i);
			float ax = a.x(), ay = a.y(), aw = a.w(), ah = a.h(), ar = a.cornerRadius();
			for (int j = 0; j < list.size(); j++) {
				if (i == j) continue;
				LiquidGlassRenderer.ClusterBox b = list.get(j);

				// Horizontal touch: A is narrower in height or either wants its touching vertical edge tucked in
				float yOv = Math.min(ay + ah, b.y() + b.h()) - Math.max(ay, b.y());
				if (yOv > ar * 0.8f) {
					float gapRightToLeft = b.x() - (ax + aw);
					if (gapRightToLeft >= -2.0f && gapRightToLeft <= WELD_GAP_PX && (ah <= b.h() + 0.5f)) {
						float tuck = Math.min(ar + gapRightToLeft, b.w() * 0.45f);
						aw += Math.max(0.0f, tuck);
					}
					float gapLeftToRight = ax - (b.x() + b.w());
					if (gapLeftToRight >= -2.0f && gapLeftToRight <= WELD_GAP_PX && (ah <= b.h() + 0.5f)) {
						float tuck = Math.min(ar + gapLeftToRight, b.w() * 0.45f);
						if (tuck > 0.0f) {
							ax -= tuck;
							aw += tuck;
						}
					}
				}

				// Vertical touch: tuck horizontal edge into wider neighbor
				float xOv = Math.min(ax + aw, b.x() + b.w()) - Math.max(ax, b.x());
				if (xOv > ar * 0.8f) {
					float gapBotToTop = b.y() - (ay + ah);
					if (gapBotToTop >= -2.0f && gapBotToTop <= WELD_GAP_PX && (aw <= b.w() + 0.5f)) {
						float tuck = Math.min(ar + gapBotToTop, b.h() * 0.45f);
						ah += Math.max(0.0f, tuck);
					}
					float gapTopToBot = ay - (b.y() + b.h());
					if (gapTopToBot >= -2.0f && gapTopToBot <= WELD_GAP_PX && (aw <= b.w() + 0.5f)) {
						float tuck = Math.min(ar + gapTopToBot, b.h() * 0.45f);
						if (tuck > 0.0f) {
							ay -= tuck;
							ah += tuck;
						}
					}
				}
			}
			out.add(new LiquidGlassRenderer.ClusterBox(ax, ay, aw, ah, ar));
		}
		return out;
	}

	private static LiquidGlassRenderer.ClusterBox tryMergeColinear(LiquidGlassRenderer.ClusterBox a, LiquidGlassRenderer.ClusterBox b) {
		float hGap = Math.max(a.x() - (b.x() + b.w()), b.x() - (a.x() + a.w()));
		float vGap = Math.max(a.y() - (b.y() + b.h()), b.y() - (a.y() + a.h()));

		// Flush horizontal pair (same top Y and same height within 1.5px)
		if (hGap <= WELD_GAP_PX && Math.abs(a.y() - b.y()) <= 1.5f && Math.abs(a.h() - b.h()) <= 1.5f) {
			float nx = Math.min(a.x(), b.x());
			float ny = (a.y() + b.y()) * 0.5f;
			float nr = Math.max(a.x() + a.w(), b.x() + b.w());
			float nh = Math.max(a.h(), b.h());
			float radius = Math.min(Math.max(a.cornerRadius(), b.cornerRadius()), nh * 0.5f);
			return new LiquidGlassRenderer.ClusterBox(nx, ny, nr - nx, nh, radius);
		}

		// Flush vertical pair (same left X and same width within 1.5px)
		if (vGap <= WELD_GAP_PX && Math.abs(a.x() - b.x()) <= 1.5f && Math.abs(a.w() - b.w()) <= 1.5f) {
			float nx = (a.x() + b.x()) * 0.5f;
			float ny = Math.min(a.y(), b.y());
			float nw = Math.max(a.w(), b.w());
			float nb = Math.max(a.y() + a.h(), b.y() + b.h());
			float radius = Math.min(Math.max(a.cornerRadius(), b.cornerRadius()), nw * 0.5f);
			return new LiquidGlassRenderer.ClusterBox(nx, ny, nw, nb - ny, radius);
		}
		return null;
	}

	private static boolean isRowNeighbor(float x1, float y1, float w1, float h1, float x2, float y2, float w2, float h2) {
		float hGap = Math.max(0.0f, Math.max(x1 - (x2 + w2), x2 - (x1 + w1)));
		float overlapY = Math.min(y1 + h1, y2 + h2) - Math.max(y1, y2);
		float minH = Math.min(h1, h2);
		float maxH = Math.max(h1, h2);
		return hGap <= EQUALIZE_RANGE_PX && overlapY >= minH * 0.45f && (maxH / Math.max(1.0f, minH)) <= 1.75f;
	}

	private static boolean isColumnNeighbor(float x1, float y1, float w1, float h1, float x2, float y2, float w2, float h2) {
		float vGap = Math.max(0.0f, Math.max(y1 - (y2 + h2), y2 - (y1 + h1)));
		float overlapX = Math.min(x1 + w1, x2 + w2) - Math.max(x1, x2);
		float minW = Math.min(w1, w2);
		float maxW = Math.max(w1, w2);
		return vGap <= EQUALIZE_RANGE_PX && overlapX >= minW * 0.45f && (maxW / Math.max(1.0f, minW)) <= 1.85f;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * clamp01(t);
	}

	private static float clamp01(float v) {
		return Math.max(0.0f, Math.min(1.0f, v));
	}

	private static void submitClusterPass(
		GuiGraphicsExtractor g, int clusterId, List<LiquidGlassRenderer.ClusterBox> boxes,
		float smoothK, float tint, float refract, float alpha
	) {
		float minX = Float.MAX_VALUE;
		float minY = Float.MAX_VALUE;
		float maxX = -Float.MAX_VALUE;
		float maxY = -Float.MAX_VALUE;
		for (LiquidGlassRenderer.ClusterBox b : boxes) {
			minX = Math.min(minX, b.x());
			minY = Math.min(minY, b.y());
			maxX = Math.max(maxX, b.x() + b.w());
			maxY = Math.max(maxY, b.y() + b.h());
		}
		int pad = smoothK > 0.5f ? Math.round(smoothK + 6.0f) : 4;
		int qx = (int) Math.floor(minX - pad);
		int qy = (int) Math.floor(minY - pad);
		int qw = Math.max(4, (int) Math.ceil(maxX + pad) - qx);
		int qh = Math.max(4, (int) Math.ceil(maxY + pad) - qy);
		LiquidGlassRenderer.drawMergedCluster(g, clusterId, qx, qy, qw, qh, boxes, smoothK, tint, refract, alpha);
	}

	private static float computeSmoothK(float gap) {
		if (gap <= 2.0f) {
			return 10.0f;
		}
		if (gap <= 10.0f) {
			float t = (gap - 2.0f) / 8.0f;
			return 10.0f + t * 12.0f;
		}
		if (gap <= MERGE_RANGE_PX) {
			float t = (gap - 10.0f) / (MERGE_RANGE_PX - 10.0f);
			return 22.0f * (1.0f - t);
		}
		return 0.0f;
	}

	public static float minEdgeDistance(List<LiquidGlassRenderer.ClusterBox> a, List<LiquidGlassRenderer.ClusterBox> b) {
		float best = Float.MAX_VALUE;
		for (LiquidGlassRenderer.ClusterBox ba : a) {
			for (LiquidGlassRenderer.ClusterBox bb : b) {
				float dx = Math.max(0.0f, Math.max(ba.x() - (bb.x() + bb.w()), bb.x() - (ba.x() + ba.w())));
				float dy = Math.max(0.0f, Math.max(ba.y() - (bb.y() + bb.h()), bb.y() - (ba.y() + ba.h())));
				float dist = (float) Math.hypot(dx, dy);
				if (dist < best) best = dist;
			}
		}
		return best;
	}

	/** Returns all HUD indices currently docked/connected to `startHudId` (including `startHudId`). */
	public static Set<Integer> getConnectedCluster(int startHudId, int guiW, int guiH) {
		int[] allIds = {0, 1, 2, 4, 5, 6, 7};
		List<Integer> enabled = new ArrayList<>();
		List<int[]> boundsList = new ArrayList<>();
		int startPos = -1;

		for (int id : allIds) {
			if (!isHudEnabled(id)) continue;
			if (id == startHudId) startPos = enabled.size();
			enabled.add(id);
			boundsList.add(getHudBounds(id, guiW, guiH));
		}

		Set<Integer> result = new HashSet<>();
		result.add(startHudId);
		if (startPos < 0) return result;

		boolean[] vis = new boolean[enabled.size()];
		List<Integer> queue = new ArrayList<>();
		vis[startPos] = true;
		queue.add(startPos);

		for (int q = 0; q < queue.size(); q++) {
			int cur = queue.get(q);
			result.add(enabled.get(cur));
			int[] ba = boundsList.get(cur);
			for (int j = 0; j < enabled.size(); j++) {
				if (vis[j]) continue;
				int[] bb = boundsList.get(j);
				float dx = Math.max(0.0f, Math.max(ba[0] - (bb[0] + bb[2]), bb[0] - (ba[0] + ba[2])));
				float dy = Math.max(0.0f, Math.max(ba[1] - (bb[1] + bb[3]), bb[1] - (ba[1] + ba[3])));
				if (Math.hypot(dx, dy) <= 13.0f) {
					vis[j] = true;
					queue.add(j);
				}
			}
		}
		return result;
	}

	public static int[] getHudBounds(int type, int guiW, int guiH) {
		return switch (type) {
			case 0 -> TargetHudRenderer.getScreenBounds(guiW, guiH);
			case 1 -> CoordinatesHudRenderer.getScreenBounds(guiW, guiH);
			case 2 -> WatermarkHudRenderer.getScreenBounds(guiW, guiH);
			case 3 -> DynamicIslandRenderer.getScreenBounds(guiW, guiH);
			case 4 -> PotionEffectsHudRenderer.getScreenBounds(guiW, guiH);
			case 5 -> CompassHudRenderer.getScreenBounds(guiW, guiH);
			case 6 -> BiomeHudRenderer.getScreenBounds(guiW, guiH);
			default -> ArmorHudRenderer.getScreenBounds(guiW, guiH);
		};
	}

	public static boolean isHudEnabled(int type) {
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

	private static void addIfPresent(List<PreparedHud> list, PreparedHud p) {
		if (p != null) list.add(p);
	}
}

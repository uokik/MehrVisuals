package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;

public final class TrailsRenderer {
	private record RibbonPoint(Vec3 pos, long timeMs) {
	}

	private static final long DASH_FRAME_TIME_MS = 80L;
	private static final List<DashCubic> CUBICS = new ArrayList<>();
	private static final List<DashCubic> FILTERED = new ArrayList<>();
	private static final Deque<RibbonPoint> RIBBON_POINTS = new ArrayDeque<>();
	private static final Random RNG = new Random(1234567891L);

	private static float stateAnim = 0.0f;
	private static float lightAnim = 0.0f;
	private static float ribbonMoveAnim = 0.0f;
	private static double prevX, prevY, prevZ;
	private static double lastBackX = 0.0, lastBackZ = 1.0;
	private static boolean prevInit = false;

	private TrailsRenderer() {
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.TrailsModule mod = MehrVisualsClient.getModuleManager().getTrailsModule();
		if (!mod.isEnabled() || client.player == null || client.level == null) {
			CUBICS.clear();
			FILTERED.clear();
			RIBBON_POINTS.clear();
			stateAnim = 0.0f;
			ribbonMoveAnim = 0.0f;
			prevInit = false;
			return;
		}

		LocalPlayer player = client.player;
		stateAnim += (1.0f - stateAnim) * 0.08f;
		lightAnim += ((mod.lighting.getValue() ? 1.0f : 0.0f) - lightAnim) * 0.08f;

		if (!prevInit) {
			prevX = player.getX();
			prevY = player.getY();
			prevZ = player.getZ();
			prevInit = true;
			return;
		}

		long nowMs = System.currentTimeMillis();
		for (int i = 0; i < CUBICS.size(); i++) {
			DashCubic c = CUBICS.get(i);
			c.cachedTimePC = Math.min(1.0f, (nowMs - c.startTime) / (float) c.base.rMTime);
			if (c.cachedTimePC >= 1.0f && c.alphaTarget != 0.0f) {
				c.alphaTarget = 0.0f;
			}
			c.alphaAnim += (c.alphaTarget - c.alphaAnim) * 0.08f;
		}

		for (int i = CUBICS.size() - 1; i >= 0; i--) {
			DashCubic c = CUBICS.get(i);
			if (c.cachedTimePC >= 1.0f && c.alphaTarget == 0.0f && c.alphaAnim < 0.02f) {
				CUBICS.remove(i);
			}
		}

		FILTERED.clear();
		for (int i = 0; i < CUBICS.size(); i++) {
			DashCubic c = CUBICS.get(i);
			if (c.alphaAnim > 0.05f) {
				FILTERED.add(c);
			}
		}

		float cameraPitch = client.gameRenderer.mainCamera().xRot();
		boolean smooth = mod.motionSmooth.getValue();
		int fsz = FILTERED.size();
		for (int i = 0; i < fsz; i++) {
			DashCubic cur = FILTERED.get(i);
			DashCubic next = (smooth && i + 1 < fsz) ? FILTERED.get(i + 1) : null;
			if (next != null && next.base.entityId != cur.base.entityId) {
				next = null;
			}
			cur.motionProcess(next, cameraPitch);
		}

		double lx = prevX, ly = prevY, lz = prevZ;
		prevX = player.getX();
		prevY = player.getY();
		prevZ = player.getZ();

		String mode = mod.trailMode.getValue();
		if ("DashCubes".equals(mode)) {
			RIBBON_POINTS.clear();
			ribbonMoveAnim = 0.0f;
			spawnFor(player, lx, ly, lz, mod);
		} else {
			CUBICS.clear();
			FILTERED.clear();
			double mdx = player.getX() - lx;
			double mdy = player.getY() - ly;
			double mdz = player.getZ() - lz;
			boolean moving = (mdx * mdx + mdy * mdy + mdz * mdz) > 0.0006;
			ribbonMoveAnim += ((moving ? 1.0f : 0.0f) - ribbonMoveAnim) * 0.16f;

			if (moving) {
				Vec3 backPos = computeTrailingAnchor(player, mdx, mdz, 1.0f, true);
				RibbonPoint last = RIBBON_POINTS.peekLast();
				if (last == null || last.pos().distanceToSqr(backPos) > 0.002) {
					RIBBON_POINTS.addLast(new RibbonPoint(backPos, nowMs));
				}
			}
			int maxPts = Math.round(55 * mod.dashLength.getFloat());
			while (RIBBON_POINTS.size() > maxPts) {
				RIBBON_POINTS.pollFirst();
			}
			long maxAge = Math.round(1100 * mod.dashLength.getValue());
			while (!RIBBON_POINTS.isEmpty() && nowMs - RIBBON_POINTS.peekFirst().timeMs() > maxAge) {
				RIBBON_POINTS.pollFirst();
			}
		}
	}

	private static void spawnFor(LivingEntity entity, double lx, double ly, double lz, VisualPresetModules.TrailsModule mod) {
		double dx = entity.getX() - lx;
		double dy = entity.getY() - ly;
		double dz = entity.getZ() - lz;

		if (dx * dx + dz * dz < 0.0025) {
			return;
		}
		double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
		int count = (int) Math.max(1, Math.min(6, (float) (speed / 0.3f)));
		int baseColor = mod.color.getEffectiveColor();
		for (int i = 0; i < count; i++) {
			int rMTime = (int) ((550 + RNG.nextInt(300)) * mod.dashLength.getValue());
			CUBICS.add(new DashCubic(new DashBase(entity, 0.04f, (float) i / count, rMTime), baseColor));
		}
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.TrailsModule mod = MehrVisualsClient.getModuleManager().getTrailsModule();
		if (!mod.isEnabled() || stateAnim < 0.05f || (FILTERED.isEmpty() && RIBBON_POINTS.size() < 2)) {
			return;
		}
		VisualTextures.ensureLoaded();

		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 cam = camera.position();
		float camYaw = camera.yRot();
		float camPitch = camera.xRot();
		float ticks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);

		PoseStack matrix = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();
		long nowMs = System.currentTimeMillis();
		float alphaPC = stateAnim;
		float lightPC = lightAnim;
		boolean motionRot = mod.rotateMode.is("Motion");

		if ("Ribbon".equals(mod.trailMode.getValue()) && RIBBON_POINTS.size() >= 2 && ribbonMoveAnim > 0.02f) {
			renderRibbon(matrix, collector, cam, mod, alphaPC * ribbonMoveAnim, ticks, nowMs);
		}
		if (FILTERED.isEmpty()) {
			return;
		}

		Quaternionf bloomRot = new Quaternionf()
			.rotateY((float) Math.toRadians(-camYaw))
			.rotateX((float) Math.toRadians(camPitch));

		// 1. Render DashCubic textured particles grouped by texture
		for (int tIdx = 0; tIdx < VisualTextures.DASH_COUNT; tIdx++) {
			final int targetTexIdx = tIdx;
			Identifier tex = VisualTextures.DASH_CUBICS[tIdx];
			boolean any = false;
			for (DashCubic c : FILTERED) {
				if (c.getTextureIndex(nowMs) == targetTexIdx) {
					any = true;
					break;
				}
			}
			if (!any) continue;

			collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(tex), (pose, vc) -> {
				Matrix4f mat = new Matrix4f();
				for (DashCubic cubic : FILTERED) {
					if (cubic.getTextureIndex(nowMs) != targetTexIdx) continue;
					float aPC = cubic.alphaAnim * alphaPC;
					float ext = 128.0f * 0.033f * aPC * 0.3f;
					int col = ColorUtil.lerpColor(cubic.color, 0xFFFFFFFF, 0.4f);

					mat.set(pose.pose())
						.translate((float) (cubic.getRenderX(ticks) - cam.x), (float) (cubic.getRenderY(ticks) - cam.y), (float) (cubic.getRenderZ(ticks) - cam.z))
						.rotateY((float) Math.toRadians(motionRot ? -cubic.rotate[0] : -camYaw))
						.rotateX((float) Math.toRadians(motionRot ? cubic.rotate[1] : camPitch))
						.scale(-0.1f, -0.1f, 0.1f);
					drawTexQuad(vc, mat, -ext, -ext, ext, ext, ColorUtil.withAlpha(col, aPC));
				}
			});
		}

		// 2. Render multi-layered radial bloom around each DashCubic (enoughvisuals glow)
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			for (DashCubic cubic : FILTERED) {
				float aPC = cubic.alphaAnim * alphaPC;
				float base = 128.0f * 0.033f * aPC * 0.3f;
				float timePcOf = 1.0f - cubic.cachedTimePC;
				int baseCol = ColorUtil.lerpColor(cubic.color, 0xFFFFFFFF, 0.18f);

				mat.set(pose.pose())
					.translate((float) (cubic.getRenderX(ticks) - cam.x), (float) (cubic.getRenderY(ticks) - cam.y), (float) (cubic.getRenderZ(ticks) - cam.z))
					.rotate(bloomRot)
					.scale(-0.1f, -0.1f, 0.1f);

				drawTexQuad(vc, mat, -base * 6.0f, -base * 6.0f, base * 6.0f, base * 6.0f, ColorUtil.setAlpha(baseCol, Math.round(15.0f * aPC)));
				drawTexQuad(vc, mat, -base * 2.2f, -base * 2.2f, base * 2.2f, base * 2.2f, ColorUtil.setAlpha(baseCol, Math.round(70.0f * aPC)));
				drawTexQuad(vc, mat, -base * 1.1f, -base * 1.1f, base * 1.1f, base * 1.1f, ColorUtil.setAlpha(baseCol, Math.round(140.0f * aPC)));
				if (lightPC > 0.0f) {
					float aMul = aPC * lightPC;
					float bigExt = base * (1.0f + 8.0f * timePcOf * aMul);
					drawTexQuad(vc, mat, -bigExt, -bigExt, bigExt, bigExt, ColorUtil.setAlpha(baseCol, Math.round(45.0f * aMul)));
				}
			}
		});
	}

	private static Vec3 computeTrailingAnchor(LocalPlayer player, double moveDx, double moveDz, float partialTicks, boolean updateDir) {
		if (updateDir) {
			double vx = moveDx;
			double vz = moveDz;
			double speedSq = vx * vx + vz * vz;
			if (speedSq < 1e-5) {
				Vec3 vel = player.getDeltaMovement();
				vx = vel.x;
				vz = vel.z;
				speedSq = vx * vx + vz * vz;
			}
			if (speedSq > 1e-5) {
				double invLen = 1.0 / Math.sqrt(speedSq);
				double targetBackX = -vx * invLen;
				double targetBackZ = -vz * invLen;
				lastBackX += (targetBackX - lastBackX) * 0.45;
				lastBackZ += (targetBackZ - lastBackZ) * 0.45;
				double norm = Math.sqrt(lastBackX * lastBackX + lastBackZ * lastBackZ);
				if (norm > 1e-5) {
					lastBackX /= norm;
					lastBackZ /= norm;
				}
			} else {
				double yawRad = Math.toRadians(player.getViewYRot(partialTicks));
				lastBackX = Math.sin(yawRad);
				lastBackZ = -Math.cos(yawRad);
			}
		}
		double backDist = 0.34;
		return player.getPosition(partialTicks).add(lastBackX * backDist, 0.88, lastBackZ * backDist);
	}

	private static void renderRibbon(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam,
		VisualPresetModules.TrailsModule mod, float alphaPC, float ticks, long nowMs) {
		float baseRadius = mod.ribbonWidth.getFloat() * 0.42f;
		int baseColor = mod.color.getEffectiveColor();
		float maxAge = Math.max(200.0f, 1100.0f * mod.dashLength.getFloat());
		RibbonPoint[] raw = RIBBON_POINTS.toArray(RibbonPoint[]::new);
		if (raw.length < 2) return;

		Minecraft mc = Minecraft.getInstance();
		int totalRaw = raw.length;
		Vec3[] rawPos = new Vec3[totalRaw + 1];
		float[] rawLife = new float[totalRaw + 1];
		for (int i = 0; i < totalRaw; i++) {
			rawPos[i] = raw[i].pos();
			rawLife[i] = Math.max(0.0f, Math.min(1.0f, 1.0f - (nowMs - raw[i].timeMs()) / maxAge));
		}
		Vec3 playerPos = mc.player != null ? mc.player.getPosition(ticks) : null;
		if (mc.player != null) {
			rawPos[totalRaw] = computeTrailingAnchor(mc.player, 0.0, 0.0, ticks, false);
			rawLife[totalRaw] = 1.0f;
			totalRaw++;
		}

		// Subdivide with Catmull-Rom then uniformly sample every ~0.035 blocks so there are zero gaps or seams
		List<Vec3> densePts = new ArrayList<>();
		List<Float> denseFade = new ArrayList<>();
		for (int i = 0; i < totalRaw - 1; i++) {
			Vec3 p0 = rawPos[Math.max(0, i - 1)];
			Vec3 p1 = rawPos[i];
			Vec3 p2 = rawPos[i + 1];
			Vec3 p3 = rawPos[Math.min(totalRaw - 1, i + 2)];
			float l1 = rawLife[i];
			float l2 = rawLife[i + 1];
			double segLen = p1.distanceTo(p2);
			int steps = Math.max(2, Math.min(24, (int) Math.ceil(segLen / 0.035)));
			for (int s = 0; s < steps; s++) {
				double t = (double) s / steps;
				double t2 = t * t, t3 = t2 * t;
				Vec3 pos = new Vec3(
					0.5 * ((2 * p1.x) + (-p0.x + p2.x) * t + (2 * p0.x - 5 * p1.x + 4 * p2.x - p3.x) * t2 + (-p0.x + 3 * p1.x - 3 * p2.x + p3.x) * t3),
					0.5 * ((2 * p1.y) + (-p0.y + p2.y) * t + (2 * p0.y - 5 * p1.y + 4 * p2.y - p3.y) * t2 + (-p0.y + 3 * p1.y - 3 * p2.y + p3.y) * t3),
					0.5 * ((2 * p1.z) + (-p0.z + p2.z) * t + (2 * p0.z - 5 * p1.z + 4 * p2.z - p3.z) * t2 + (-p0.z + 3 * p1.z - 3 * p2.z + p3.z) * t3)
				);
				float idxFade = (float) (i + t) / (totalRaw - 1);
				float lifeFade = (float) (l1 + (l2 - l1) * t);
				float bodyClear = 1.0f;
				if (playerPos != null) {
					double px = pos.x - playerPos.x;
					double pz = pos.z - playerPos.z;
					double horizDist = Math.sqrt(px * px + pz * pz);
					// Soft fade-out only if trail enters inside the player's torso radius
					float clamp = (float) Math.max(0.0, Math.min(1.0, (horizDist - 0.18) / 0.16));
					bodyClear = clamp * clamp * (3.0f - 2.0f * clamp);
				}
				densePts.add(pos);
				denseFade.add(idxFade * lifeFade * bodyClear);
			}
		}
		densePts.add(rawPos[totalRaw - 1]);
		denseFade.add(rawLife[totalRaw - 1]);

		Camera camera = mc.gameRenderer.mainCamera();
		Quaternionf billboard = new Quaternionf()
			.rotateY((float) Math.toRadians(-camera.yRot()))
			.rotateX((float) Math.toRadians(camera.xRot()));

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			int n = densePts.size();
			// Pass 1: colored outer neon halo
			float outerMul = mod.lighting.getValue() ? 1.75f : 1.35f;
			for (int i = 0; i < n; i++) {
				float fade = denseFade.get(i);
				if (fade <= 0.01f) continue;
				Vec3 p = densePts.get(i);
				float r = baseRadius * outerMul * (0.35f + 0.65f * fade);
				int col = ColorUtil.withAlpha(baseColor, 0.36f * fade * alphaPC);
				mat.set(pose.pose())
					.translate((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -r, -r, r, r, col);
			}
			// Pass 2: bright white-hot inner core
			int coreBase = ColorUtil.lerpColor(baseColor, 0xFFFFFFFF, 0.88f);
			for (int i = 0; i < n; i++) {
				float fade = denseFade.get(i);
				if (fade <= 0.01f) continue;
				Vec3 p = densePts.get(i);
				float r = baseRadius * 0.72f * (0.3f + 0.7f * fade);
				int col = ColorUtil.withAlpha(coreBase, 0.85f * fade * alphaPC);
				mat.set(pose.pose())
					.translate((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -r, -r, r, r, col);
			}
		});
	}

	private static void drawTexQuad(VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int color) {
		buf.addVertex(mat, x1, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y2, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x1, y2, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
	}

	private static float computeMotionYaw(double mx, double mz) {
		int y = (int) (Math.toDegrees(Math.atan2(mz, mx)) - 90);
		return y < 0 ? y + 360 : y;
	}

	private static class DashCubic {
		float alphaAnim = 0.0f;
		float alphaTarget = 1.0f;
		float cachedTimePC = 0.0f;
		final long startTime = System.currentTimeMillis();
		final DashBase base;
		final int color;
		final float[] rotate = new float[2];
		final int startTexIdx;
		final boolean animated;

		DashCubic(DashBase base, int color) {
			this.base = base;
			this.color = color;
			this.startTexIdx = RNG.nextInt(VisualTextures.DASH_COUNT);
			this.animated = RNG.nextInt(100) > 40;
			recomputeRotate(Minecraft.getInstance().gameRenderer.mainCamera().xRot());
		}

		int getTextureIndex(long nowMs) {
			if (!animated) {
				return startTexIdx;
			}
			int frame = (int) ((nowMs - startTime) / DASH_FRAME_TIME_MS);
			return (startTexIdx + frame) % VisualTextures.DASH_COUNT;
		}

		void recomputeRotate(float cameraPitch) {
			double spd = Math.sqrt(base.motionX * base.motionX + base.motionZ * base.motionZ);
			if (spd < 5e-4) {
				rotate[0] = (float) (360 * Math.random());
				rotate[1] = cameraPitch;
			} else {
				float motYaw = computeMotionYaw(base.motionX, base.motionZ);
				rotate[0] = motYaw - 60.0f - (base.prevYaw - base.yaw) * 3.0f;
				float diff = Math.abs(motYaw + 26.3f - base.yaw) % 360.0f;
				if (diff > 180.0f) diff = 360.0f - diff;
				rotate[1] = (diff < 10.0f || diff > 160.0f) ? -90.0f : cameraPitch;
			}
		}

		double getRenderX(float pt) { return base.prevPosX + (base.posX - base.prevPosX) * pt; }
		double getRenderY(float pt) { return base.prevPosY + (base.posY - base.prevPosY) * pt; }
		double getRenderZ(float pt) { return base.prevPosZ + (base.posZ - base.prevPosZ) * pt; }

		void motionProcess(DashCubic next, float cameraPitch) {
			base.prevPosX = base.posX;
			base.prevPosY = base.posY;
			base.prevPosZ = base.posZ;

			base.motionX = (next != null ? next.base.motionX : base.motionX) / 1.05;
			base.posX += 5.0 * base.motionX;
			base.motionY = (next != null ? next.base.motionY : base.motionY) / 1.05;
			base.posY += 5.0 * base.motionY / (base.motionY < 0 ? 1.0 : 3.5);
			base.motionZ = (next != null ? next.base.motionZ : base.motionZ) / 1.05;
			base.posZ += 5.0 * base.motionZ;
			recomputeRotate(cameraPitch);
		}
	}

	private static class DashBase {
		final int entityId;
		double motionX, motionY, motionZ;
		double posX, posY, posZ;
		double prevPosX, prevPosY, prevPosZ;
		final int rMTime;
		final float yaw, prevYaw;

		DashBase(LivingEntity entity, float speed, float offsetPC, int rmTime) {
			entityId = entity.getId();
			rMTime = rmTime;
			yaw = entity.getYRot();
			prevYaw = entity.yRotO;

			double mx = -(entity.xo - entity.getX());
			double my = -(entity.yo - entity.getY());
			double mz = -(entity.zo - entity.getZ());
			motionX = mx;
			motionY = my;
			motionZ = mz;

			float h = entity.getBbHeight();
			float swimDiv = entity.isUnderWater() ? 2.4f : 1.0f;
			posX = entity.xo - mx * offsetPC + (-0.0875 + 0.175 * Math.random());
			posY = entity.yo - my * offsetPC + (h / swimDiv / 3.0 + h / swimDiv / 4.0 * Math.random() * 2.7);
			posZ = entity.zo - mz * offsetPC + (-0.0875 + 0.175 * Math.random());
			prevPosX = posX;
			prevPosY = posY;
			prevPosZ = posZ;
			motionX *= speed;
			motionY *= speed;
			motionZ *= speed;
		}
	}
}

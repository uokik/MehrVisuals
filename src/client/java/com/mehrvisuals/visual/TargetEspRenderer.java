package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class TargetEspRenderer {
	private static final long TARGET_TIMEOUT_MS = 4500L;
	private static LivingEntity activeTarget;
	private static long lastTargetMs;
	private static float alphaAnim = 0.0f;
	private static float hitFlash = 0.0f;
	private static float phase = 0.0f;
	private static long lastNanos = System.nanoTime();

	private TargetEspRenderer() {
	}

	public static void onAttack(LivingEntity entity) {
		if (entity != null && entity.isAlive()) {
			activeTarget = entity;
			lastTargetMs = System.currentTimeMillis();
			hitFlash = 1.0f;
		}
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.TargetEspModule mod = MehrVisualsClient.getModuleManager().getTargetEspModule();
		if (!mod.isEnabled() || client.player == null || client.level == null) {
			activeTarget = null;
			alphaAnim = 0.0f;
			hitFlash = 0.0f;
			return;
		}
		if (client.crosshairPickEntity instanceof LivingEntity living && living.isAlive()) {
			activeTarget = living;
			lastTargetMs = System.currentTimeMillis();
		}
		if (activeTarget != null) {
			long age = System.currentTimeMillis() - lastTargetMs;
			if (!activeTarget.isAlive() || activeTarget.isRemoved() || age > TARGET_TIMEOUT_MS
				|| activeTarget.distanceToSqr(client.player) > 324.0) {
				if (alphaAnim <= 0.02f) {
					activeTarget = null;
				}
			} else if (activeTarget.hurtTime > 6) {
				hitFlash = Math.max(hitFlash, 0.85f);
			}
		}
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.TargetEspModule mod = MehrVisualsClient.getModuleManager().getTargetEspModule();
		if (!mod.isEnabled() || activeTarget == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}

		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNanos) / 1_000_000_000.0f));
		lastNanos = now;

		long age = System.currentTimeMillis() - lastTargetMs;
		boolean valid = activeTarget.isAlive() && !activeTarget.isRemoved() && age <= TARGET_TIMEOUT_MS
			&& activeTarget.distanceToSqr(mc.player) <= 324.0;

		alphaAnim = ColorUtil.smoothStep(alphaAnim, valid ? 1.0f : 0.0f, valid ? 12.0f : 8.0f, dt);
		hitFlash = ColorUtil.smoothStep(hitFlash, 0.0f, 10.0f, dt);
		phase += dt * 2.6f * mod.speed.getFloat();

		if (alphaAnim < 0.02f) {
			return;
		}

		VisualTextures.ensureLoaded();
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 cam = camera.position();
		float ticks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		Vec3 targetPos = activeTarget.getPosition(ticks);
		float halfW = activeTarget.getBbWidth() * 0.5f;
		float height = activeTarget.getBbHeight();

		int baseCol = mod.color.getEffectiveColor();
		int hitCol = ColorUtil.lerpColor(baseCol, 0xFFFF4D6D, hitFlash * 0.75f);
		float scale = mod.size.getFloat();

		PoseStack matrix = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();
		String style = mod.style.getValue();

		if ("Souls".equals(style)) {
			renderSouls(matrix, collector, camera, cam, targetPos, halfW, height, hitCol, scale);
		} else {
			renderRing(matrix, collector, camera, cam, targetPos, halfW, height, hitCol, scale);
		}
	}

	private static void renderSouls(PoseStack matrix, SubmitNodeCollector collector, Camera camera, Vec3 cam,
		Vec3 targetPos, float halfW, float height, int baseColor, float scale) {
		Quaternionf billboard = new Quaternionf()
			.rotateY((float) Math.toRadians(-camera.yRot()))
			.rotateX((float) Math.toRadians(camera.xRot()));

		float orbitR = (halfW + 0.34f) * scale * (1.0f + hitFlash * 0.14f);
		float centerY = height * 0.52f;
		int orbCount = 3;
		int trailLen = 28;
		int secondaryCol = MehrVisualsClient.getModuleManager().getClickGuiModule().getSecondaryAccent();
		int coreColor = ColorUtil.lerpColor(baseColor, 0xFFFFFFFF, 0.88f);

		// 3 intersecting tilted orbital planes for a dynamic 3D celestial look
		float[][] tilts = {
			{ 0.58f,  0.22f},
			{-0.52f,  0.38f},
			{ 0.18f, -0.62f}
		};

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			// Pass 1: wide outer aura + colored tail
			for (int o = 0; o < orbCount; o++) {
				double baseAngle = phase * 1.15 + (Math.PI * 2.0 / orbCount) * o;
				float tx = tilts[o][0];
				float tz = tilts[o][1];
				for (int t = trailLen - 1; t >= 0; t--) {
					float frac = 1.0f - (float) t / trailLen;
					float smoothFrac = frac * frac;
					double a = baseAngle - t * 0.085;
					double lx = Math.cos(a) * orbitR;
					double lz = Math.sin(a) * orbitR;
					double ly = lx * tx + lz * tz + Math.sin(a * 2.0 + o) * 0.12 * height;

					double wx = targetPos.x + lx;
					double wy = targetPos.y + centerY + ly;
					double wz = targetPos.z + lz;

					int gradCol = ColorUtil.lerpColor(secondaryCol, baseColor, frac);
					float rOuter = (0.07f + 0.16f * frac) * scale * (1.0f + hitFlash * 0.2f);

					mat.set(pose.pose())
						.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
						.rotate(billboard);

					if (t == 0) {
						// Soft wide halo around soul head
						drawTexQuad(vc, mat, -rOuter * 1.9f, -rOuter * 1.9f, rOuter * 1.9f, rOuter * 1.9f,
							ColorUtil.withAlpha(gradCol, 0.24f * alphaAnim));
					}
					drawTexQuad(vc, mat, -rOuter, -rOuter, rOuter, rOuter,
						ColorUtil.withAlpha(gradCol, 0.44f * smoothFrac * alphaAnim));
				}
			}

			// Pass 2: continuous white-hot inner core
			for (int o = 0; o < orbCount; o++) {
				double baseAngle = phase * 1.15 + (Math.PI * 2.0 / orbCount) * o;
				float tx = tilts[o][0];
				float tz = tilts[o][1];
				for (int t = trailLen - 1; t >= 0; t--) {
					float frac = 1.0f - (float) t / trailLen;
					float smoothFrac = frac * frac;
					double a = baseAngle - t * 0.085;
					double lx = Math.cos(a) * orbitR;
					double lz = Math.sin(a) * orbitR;
					double ly = lx * tx + lz * tz + Math.sin(a * 2.0 + o) * 0.12 * height;

					double wx = targetPos.x + lx;
					double wy = targetPos.y + centerY + ly;
					double wz = targetPos.z + lz;

					float rCore = (0.03f + 0.075f * frac) * scale * (1.0f + hitFlash * 0.15f);
					mat.set(pose.pose())
						.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
						.rotate(billboard);
					drawTexQuad(vc, mat, -rCore, -rCore, rCore, rCore,
						ColorUtil.withAlpha(coreColor, 0.92f * smoothFrac * alphaAnim));
				}
			}
		});
	}

	private static void renderRing(PoseStack matrix, SubmitNodeCollector collector, Camera camera, Vec3 cam,
		Vec3 targetPos, float halfW, float height, int baseColor, float scale) {
		Quaternionf billboard = new Quaternionf()
			.rotateY((float) Math.toRadians(-camera.yRot()))
			.rotateX((float) Math.toRadians(camera.xRot()));

		float radius = (halfW + 0.30f) * scale * (1.0f + hitFlash * 0.14f);
		float yNorm = (float) (0.5 + 0.44 * Math.sin(phase * 1.35));
		float ringY = (float) (targetPos.y + height * yNorm);

		int secondaryCol = MehrVisualsClient.getModuleManager().getClickGuiModule().getSecondaryAccent();
		int coreColor = ColorUtil.lerpColor(baseColor, 0xFFFFFFFF, 0.88f);
		int segs = Math.max(96, (int) Math.ceil((Math.PI * 2.0 * radius) / 0.028));

		float rOuter = 0.155f * scale * (1.0f + hitFlash * 0.18f);
		float rCore = 0.072f * scale * (1.0f + hitFlash * 0.12f);

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();

			// Pass 1: smooth continuous colored outer neon halo (exact same volumetric technique as Ribbon)
			for (int i = 0; i < segs; i++) {
				double a = (Math.PI * 2.0 * i) / segs;
				double wx = targetPos.x + Math.cos(a) * radius;
				double wz = targetPos.z + Math.sin(a) * radius;
				float wave = (float) (0.5 + 0.5 * Math.sin(a * 2.0 - phase * 2.2));
				int col = ColorUtil.withAlpha(ColorUtil.lerpColor(baseColor, secondaryCol, wave * 0.65f), 0.26f * alphaAnim);

				mat.set(pose.pose())
					.translate((float) (wx - cam.x), (float) (ringY - cam.y), (float) (wz - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rOuter, -rOuter, rOuter, rOuter, col);
			}

			// Pass 2: continuous, uniform white-hot core (4.8x overlap so zero seams or dots)
			int coreCol = ColorUtil.withAlpha(coreColor, 0.72f * alphaAnim);
			for (int i = 0; i < segs; i++) {
				double a = (Math.PI * 2.0 * i) / segs;
				double wx = targetPos.x + Math.cos(a) * radius;
				double wz = targetPos.z + Math.sin(a) * radius;

				mat.set(pose.pose())
					.translate((float) (wx - cam.x), (float) (ringY - cam.y), (float) (wz - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rCore, -rCore, rCore, rCore, coreCol);
			}
		});
	}

	private static void drawTexQuad(VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int color) {
		buf.addVertex(mat, x1, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y2, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x1, y2, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
	}
}

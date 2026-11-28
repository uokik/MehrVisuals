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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

public final class HatRenderer {
	private static float animPhase = 0.0f;
	private static long lastNanos = System.nanoTime();

	private HatRenderer() {
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.HatModule mod = MehrVisualsClient.getModuleManager().getHatModule();
		if (!mod.isEnabled()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) {
			return;
		}
		Camera camera = mc.gameRenderer.mainCamera();
		if (!mod.firstPerson.getValue() && !camera.isDetached()) {
			return;
		}

		VisualTextures.ensureLoaded();
		long now = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNanos) / 1_000_000_000.0f));
		lastNanos = now;
		animPhase += dt * 1.8f;

		Vec3 cam = camera.position();
		float ticks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		Vec3 playerPos = player.getPosition(ticks);
		float baseY = (float) (playerPos.y + player.getBbHeight() + mod.heightOffset.getFloat());
		float scale = mod.size.getFloat();

		int primary = mod.color.getEffectiveColor();
		int secondary = MehrVisualsClient.getModuleManager().getClickGuiModule().getSecondaryAccent();
		String style = mod.style.getValue();

		PoseStack matrix = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();

		if ("ChinaHat".equals(style)) {
			renderChinaHat(matrix, collector, cam, playerPos.x, baseY, playerPos.z, scale, primary, secondary);
		} else {
			renderCrown(matrix, collector, camera, cam, playerPos.x, baseY, playerPos.z, scale, primary, secondary);
		}
	}

	private static void renderChinaHat(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam,
		double px, float baseY, double pz, float scale, int primary, int secondary) {
		float radius = 0.56f * scale;
		float coneH = 0.28f * scale;
		float rimHalf = 0.025f * scale;
		int segs = 64;

		matrix.pushPose();
		matrix.translate(-cam.x, -cam.y, -cam.z);
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.RIBBON), (pose, vc) -> {
			Matrix4f mat = pose.pose();
			float tipY = baseY + coneH;
			float x = (float) px;
			float z = (float) pz;

			for (int i = 0; i < segs; i++) {
				double a1 = (Math.PI * 2.0 * i) / segs;
				double a2 = (Math.PI * 2.0 * (i + 1)) / segs;
				float x1 = x + (float) (Math.cos(a1) * radius);
				float z1 = z + (float) (Math.sin(a1) * radius);
				float x2 = x + (float) (Math.cos(a2) * radius);
				float z2 = z + (float) (Math.sin(a2) * radius);

				float w1 = (float) (0.5 + 0.5 * Math.sin(a1 * 2.0 - animPhase));
				float w2 = (float) (0.5 + 0.5 * Math.sin(a2 * 2.0 - animPhase));
				int rim1 = ColorUtil.withAlpha(ColorUtil.lerpColor(primary, secondary, w1 * 0.7f), 0.78f);
				int rim2 = ColorUtil.withAlpha(ColorUtil.lerpColor(primary, secondary, w2 * 0.7f), 0.78f);
				int tipCol = ColorUtil.withAlpha(ColorUtil.lerpColor(primary, 0xFFFFFFFF, 0.55f), 0.88f);

				// Outer & inner cone faces
				emitQuadBoth(vc, mat, x, tipY, z, x1, baseY, z1, x2, baseY, z2, x, tipY, z,
					tipCol, rim1, rim2, tipCol, 0.5f, 0.5f);

				// Bright glowing rim edge
				int glowCol1 = ColorUtil.withAlpha(ColorUtil.lerpColor(rim1, 0xFFFFFFFF, 0.5f), 0.85f);
				int glowCol2 = ColorUtil.withAlpha(ColorUtil.lerpColor(rim2, 0xFFFFFFFF, 0.5f), 0.85f);
				emitQuadBoth(vc, mat, x1, baseY - rimHalf, z1, x1, baseY + rimHalf, z1,
					x2, baseY + rimHalf, z2, x2, baseY - rimHalf, z2,
					glowCol1, glowCol1, glowCol2, glowCol2, 0.0f, 1.0f);
			}
		});
		matrix.popPose();
	}

	private static void renderCrown(PoseStack matrix, SubmitNodeCollector collector, Camera camera, Vec3 cam,
		double px, float baseY, double pz, float scale, int primary, int secondary) {
		float radius = 0.34f * scale;
		float bandH = 0.14f * scale;
		float spikeH = 0.16f * scale;
		int points = 6;
		int segs = points * 4;

		matrix.pushPose();
		matrix.translate(-cam.x, -cam.y, -cam.z);
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.RIBBON), (pose, vc) -> {
			Matrix4f mat = pose.pose();
			float x = (float) px;
			float z = (float) pz;
			for (int i = 0; i < segs; i++) {
				double a1 = animPhase * 0.55 + (Math.PI * 2.0 * i) / segs;
				double a2 = animPhase * 0.55 + (Math.PI * 2.0 * (i + 1)) / segs;
				float x1 = x + (float) (Math.cos(a1) * radius);
				float z1 = z + (float) (Math.sin(a1) * radius);
				float x2 = x + (float) (Math.cos(a2) * radius);
				float z2 = z + (float) (Math.sin(a2) * radius);

				int m1 = i % 4;
				int m2 = (i + 1) % 4;
				float h1 = bandH + (m1 == 2 ? spikeH : (m1 == 1 || m1 == 3 ? spikeH * 0.45f : 0.0f));
				float h2 = bandH + (m2 == 2 ? spikeH : (m2 == 1 || m2 == 3 ? spikeH * 0.45f : 0.0f));

				int botCol = ColorUtil.withAlpha(primary, 0.72f);
				int topCol = ColorUtil.withAlpha(ColorUtil.lerpColor(secondary, 0xFFFFFFFF, 0.45f), 0.92f);
				emitQuadBoth(vc, mat, x1, baseY, z1, x1, baseY + h1, z1, x2, baseY + h2, z2, x2, baseY, z2,
					botCol, topCol, topCol, botCol, 0.5f, 0.5f);
			}
		});
		matrix.popPose();

		// Glowing gems at the tips of the 6 crown spikes
		Quaternionf billboard = new Quaternionf()
			.rotateY((float) Math.toRadians(-camera.yRot()))
			.rotateX((float) Math.toRadians(camera.xRot()));
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			float rGem = 0.07f * scale;
			int gemCol = ColorUtil.withAlpha(ColorUtil.lerpColor(secondary, 0xFFFFFFFF, 0.75f), 0.90f);
			for (int p = 0; p < points; p++) {
				double a = animPhase * 0.55 + (Math.PI * 2.0 * (p * 4 + 2)) / segs;
				double wx = px + Math.cos(a) * radius;
				double wz = pz + Math.sin(a) * radius;
				double wy = baseY + bandH + spikeH;
				mat.set(pose.pose())
					.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rGem, -rGem, rGem, rGem, gemCol);
			}
		});
	}

	private static void emitQuadBoth(VertexConsumer vc, Matrix4f mat,
		float x1, float y1, float z1, float x2, float y2, float z2,
		float x3, float y3, float z3, float x4, float y4, float z4,
		int c1, int c2, int c3, int c4, float vA, float vB) {
		vc.addVertex(mat, x1, y1, z1).setColor(c1).setUv(0.5f, vA).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 1, 0);
		vc.addVertex(mat, x2, y2, z2).setColor(c2).setUv(0.5f, vB).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 1, 0);
		vc.addVertex(mat, x3, y3, z3).setColor(c3).setUv(0.5f, vB).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 1, 0);
		vc.addVertex(mat, x4, y4, z4).setColor(c4).setUv(0.5f, vA).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 1, 0);

		vc.addVertex(mat, x4, y4, z4).setColor(c4).setUv(0.5f, vA).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, -1, 0);
		vc.addVertex(mat, x3, y3, z3).setColor(c3).setUv(0.5f, vB).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, -1, 0);
		vc.addVertex(mat, x2, y2, z2).setColor(c2).setUv(0.5f, vB).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, -1, 0);
		vc.addVertex(mat, x1, y1, z1).setColor(c1).setUv(0.5f, vA).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, -1, 0);
	}

	private static void drawTexQuad(VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int color) {
		buf.addVertex(mat, x1, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y2, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x1, y2, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
	}
}

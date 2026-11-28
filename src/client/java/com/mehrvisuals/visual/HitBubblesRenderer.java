package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

public final class HitBubblesRenderer {
	private record Bubble(Vec3 pos, long startMs, boolean crit) {
	}

	private static final List<Bubble> BUBBLES = new LinkedList<>();
	private static final long DURATION_MS = 680L;

	private HitBubblesRenderer() {
	}

	public static void onAttack(Entity target, boolean crit) {
		VisualPresetModules.HitBubblesModule mod = MehrVisualsClient.getModuleManager().getHitBubblesModule();
		if (!mod.isEnabled() || target == null) {
			return;
		}
		BUBBLES.add(new Bubble(target.getBoundingBox().getCenter(), System.currentTimeMillis(), crit));
	}

	public static void tick() {
		long now = System.currentTimeMillis();
		Iterator<Bubble> it = BUBBLES.iterator();
		while (it.hasNext()) {
			if (now - it.next().startMs() > DURATION_MS) {
				it.remove();
			}
		}
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.HitBubblesModule mod = MehrVisualsClient.getModuleManager().getHitBubblesModule();
		if (!mod.isEnabled() || BUBBLES.isEmpty()) {
			return;
		}
		VisualTextures.ensureLoaded();

		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 cam = camera.position();
		Quaternionf camRot = new Quaternionf(camera.rotation());
		PoseStack matrices = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();

		long now = System.currentTimeMillis();
		float scale = mod.scale.getFloat();
		int baseColor = mod.color.getEffectiveColor();
		int critColor = ColorUtil.lerpColor(baseColor, 0xFFFFFFFF, 0.50f);
		String shape = mod.shape.getValue();
		boolean critAccent = mod.critAccent.getValue();

		matrices.pushPose();
		matrices.translate(-cam.x, -cam.y, -cam.z);

		Identifier mainTex = "Flare".equals(shape) ? VisualTextures.HIT_FLARE : VisualTextures.HIT_BUBBLE;

		if ("Flare".equals(shape)) {
			// Soft ambient halo glow behind each flare
			collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
				Matrix4f mat = pose.pose();
				for (Bubble bubble : BUBBLES) {
					float p = Math.min(1.0f, (now - bubble.startMs()) / (float) DURATION_MS);
					float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
					float alpha = (1.0f - p) * (1.0f - p * 0.2f);
					float r = (0.34f + eased * 1.05f) * scale;
					emitBillboardQuad(vc, mat, camRot, bubble.pos, r, 0.0f, ColorUtil.withAlpha(baseColor, alpha * 0.42f));
				}
			});
			collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucentEmissive(VisualTextures.HIT_FLARE), (pose, vc) -> {
				Matrix4f mat = pose.pose();
				int coreColor = ColorUtil.lerpColor(baseColor, 0xFFFFFFFF, 0.70f);
				for (Bubble bubble : BUBBLES) {
					float p = Math.min(1.0f, (now - bubble.startMs()) / (float) DURATION_MS);
					float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
					float alpha = (1.0f - p) * (1.0f - p * 0.2f);
					float r = (0.32f + eased * 0.92f) * scale;
					float rot = p * 0.65f;

					emitBillboardQuad(vc, mat, camRot, bubble.pos, r, rot, ColorUtil.withAlpha(baseColor, alpha));
					emitBillboardQuad(vc, mat, camRot, bubble.pos, r * 0.62f, -rot * 0.5f, ColorUtil.withAlpha(coreColor, alpha * 0.90f));
					if (critAccent && bubble.crit()) {
						emitBillboardQuad(vc, mat, camRot, bubble.pos, r * 1.24f, -rot + 0.785f, ColorUtil.withAlpha(critColor, alpha * 0.78f));
					}
				}
			});
		} else if (!"Sparks".equals(shape)) {
			collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucentEmissive(mainTex), (pose, vc) -> {
				Matrix4f mat = pose.pose();
				for (Bubble bubble : BUBBLES) {
					float p = Math.min(1.0f, (now - bubble.startMs()) / (float) DURATION_MS);
					float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
					float alpha = (1.0f - p) * (1.0f - p * 0.2f);
					int col = ColorUtil.withAlpha(baseColor, alpha);
					float r = (0.28f + eased * 0.95f) * scale;

					emitBillboardQuad(vc, mat, camRot, bubble.pos, r, 0.0f, col);
					if (critAccent && bubble.crit()) {
						emitBillboardQuad(vc, mat, camRot, bubble.pos, r * 1.24f, 0.0f, ColorUtil.withAlpha(critColor, alpha * 0.85f));
					}
				}
			});
		} else {
			collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
				Matrix4f mat = pose.pose();
				for (Bubble bubble : BUBBLES) {
					float p = Math.min(1.0f, (now - bubble.startMs()) / (float) DURATION_MS);
					float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
					float alpha = 1.0f - p;
					boolean isCritBurst = bubble.crit() && critAccent;
					int primaryCol = ColorUtil.withAlpha(baseColor, alpha);
					int highlightCol = ColorUtil.withAlpha(critColor, alpha * 0.92f);
					float dist = (0.15f + eased * (isCritBurst ? 1.32f : 1.15f)) * scale;
					float orbR = ((isCritBurst ? 0.19f : 0.16f) * (1.0f - p * 0.6f)) * scale;

					for (int i = 0; i < 12; i++) {
						double yaw = (Math.PI * 2.0 * i) / 12.0;
						double pitch = ((i % 3) - 1) * 0.55;
						double dx = Math.cos(yaw) * Math.cos(pitch) * dist;
						double dy = (Math.sin(pitch) - p * 0.35) * dist;
						double dz = Math.sin(yaw) * Math.cos(pitch) * dist;
						int col = (isCritBurst && (i % 2 == 0)) ? highlightCol : primaryCol;
						emitBillboardQuad(vc, mat, camRot, bubble.pos.add(dx, dy, dz), orbR, 0.0f, col);
					}
				}
			});
		}

		matrices.popPose();
	}

	private static void emitBillboardQuad(com.mojang.blaze3d.vertex.VertexConsumer vc, Matrix4f mat,
		Quaternionf camRot, Vec3 center, float radius, float rollRad, int color) {
		Quaternionf q = rollRad != 0.0f ? new Quaternionf(camRot).rotateZ(rollRad) : camRot;
		Vector3f right = new Vector3f(1, 0, 0).rotate(q).mul(radius);
		Vector3f up = new Vector3f(0, 1, 0).rotate(q).mul(radius);
		Vector3f normal = new Vector3f(0, 0, 1).rotate(q);

		float cx = (float) center.x;
		float cy = (float) center.y;
		float cz = (float) center.z;

		vc.addVertex(mat, cx - right.x - up.x, cy - right.y - up.y, cz - right.z - up.z)
			.setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(normal.x, normal.y, normal.z);
		vc.addVertex(mat, cx + right.x - up.x, cy + right.y - up.y, cz + right.z - up.z)
			.setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(normal.x, normal.y, normal.z);
		vc.addVertex(mat, cx + right.x + up.x, cy + right.y + up.y, cz + right.z + up.z)
			.setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(normal.x, normal.y, normal.z);
		vc.addVertex(mat, cx - right.x + up.x, cy - right.y + up.y, cz - right.z + up.z)
			.setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(normal.x, normal.y, normal.z);
	}
}

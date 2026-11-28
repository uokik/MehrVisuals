package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.gui.render.ColorUtil;
import com.mehrvisuals.module.impl.VisualPresetModules;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;

public final class JumpCirclesRenderer {
	private record Circle(Vec3 pos, long startMs) {
	}

	private static final List<Circle> CIRCLES = new LinkedList<>();
	private static boolean wasOnGround = true;

	private JumpCirclesRenderer() {
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.JumpCirclesModule mod = MehrVisualsClient.getModuleManager().getJumpCirclesModule();
		if (!mod.isEnabled() || client.player == null || client.level == null) {
			CIRCLES.clear();
			wasOnGround = true;
			return;
		}
		LocalPlayer player = client.player;
		boolean onGround = player.onGround();
		if (wasOnGround && !onGround && player.getDeltaMovement().y > 0.05) {
			CIRCLES.add(new Circle(new Vec3(player.getX(), player.getY() + 0.03, player.getZ()), System.currentTimeMillis()));
		}
		wasOnGround = onGround;

		long maxAgeMs = Math.round(mod.duration.getValue() * 1000.0);
		long now = System.currentTimeMillis();
		Iterator<Circle> it = CIRCLES.iterator();
		while (it.hasNext()) {
			if (now - it.next().startMs() > maxAgeMs) {
				it.remove();
			}
		}
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.JumpCirclesModule mod = MehrVisualsClient.getModuleManager().getJumpCirclesModule();
		if (!mod.isEnabled() || CIRCLES.isEmpty()) {
			return;
		}
		VisualTextures.ensureLoaded();

		Minecraft mc = Minecraft.getInstance();
		Vec3 cam = mc.gameRenderer.mainCamera().position();
		PoseStack matrices = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();

		long now = System.currentTimeMillis();
		double durationMs = Math.max(150.0, mod.duration.getValue() * 1000.0);
		float maxRadius = mod.radius.getFloat();
		int baseColor = mod.color.getEffectiveColor();
		String style = mod.style.getValue();

		Identifier tex = switch (style) {
			case "Hexagon" -> VisualTextures.JUMP_HEX;
			case "Runes" -> VisualTextures.JUMP_RUNES;
			case "Star" -> VisualTextures.JUMP_STAR;
			default -> VisualTextures.JUMP_RIPPLE;
		};

		matrices.pushPose();
		matrices.translate(-cam.x, -cam.y, -cam.z);

		collector.submitCustomGeometry(matrices, RenderTypes.entityTranslucentEmissive(tex), (pose, vc) -> {
			Matrix4f mat = pose.pose();
			for (Circle circle : CIRCLES) {
				float p = (float) Math.min(1.0, (now - circle.startMs()) / durationMs);
				float eased = 1.0f - (float) Math.pow(1.0f - p, 3.0);
				float fade = (1.0f - p) * (1.0f - p * 0.25f);
				int col = ColorUtil.withAlpha(baseColor, fade);

				float r = 0.22f + eased * maxRadius;
				float rot = "Ripple".equals(style) ? 0.0f : p * 1.4f;
				float cos = (float) Math.cos(rot);
				float sin = (float) Math.sin(rot);

				float cx = (float) circle.pos.x;
				float cy = (float) circle.pos.y;
				float cz = (float) circle.pos.z;

				float[] lx = {-r, -r, r, r};
				float[] lz = {-r, r, r, -r};
				float[] u = {0, 0, 1, 1};
				float[] v = {0, 1, 1, 0};

				// Top face
				for (int i = 0; i < 4; i++) {
					float rx = lx[i] * cos - lz[i] * sin;
					float rz = lx[i] * sin + lz[i] * cos;
					vc.addVertex(mat, cx + rx, cy, cz + rz)
						.setColor(col).setUv(u[i], v[i]).setOverlay(OverlayTexture.NO_OVERLAY)
						.setLight(0x00F000F0).setNormal(0, 1, 0);
				}
				// Bottom face (visible from below)
				for (int i = 3; i >= 0; i--) {
					float rx = lx[i] * cos - lz[i] * sin;
					float rz = lx[i] * sin + lz[i] * cos;
					vc.addVertex(mat, cx + rx, cy, cz + rz)
						.setColor(col).setUv(u[i], v[i]).setOverlay(OverlayTexture.NO_OVERLAY)
						.setLight(0x00F000F0).setNormal(0, -1, 0);
				}
			}
		});

		matrices.popPose();
	}
}

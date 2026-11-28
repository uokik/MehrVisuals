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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class HitParticlesRenderer {
	private static final int MAX_PARTICLES = 450;
	private static final List<Particle> PARTICLES = new ArrayList<>();
	private static final Random RNG = new Random();
	private static long lastNanos = System.nanoTime();

	private static final class Particle {
		double x, y, z;
		double prevX, prevY, prevZ;
		double vx, vy, vz;
		float rot;
		float rotSpeed;
		float sizeMul;
		int typeIdx; // 0=Star, 1=Heart, 2=Snowflake, 3=Spark, 4=Orb
		int color;
		long spawnMs;
		long lifeMs;

		Particle(double x, double y, double z, double vx, double vy, double vz,
			float rot, float rotSpeed, float sizeMul, int typeIdx, int color, long spawnMs, long lifeMs) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.prevX = x;
			this.prevY = y;
			this.prevZ = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.rot = rot;
			this.rotSpeed = rotSpeed;
			this.sizeMul = sizeMul;
			this.typeIdx = typeIdx;
			this.color = color;
			this.spawnMs = spawnMs;
			this.lifeMs = lifeMs;
		}
	}

	private HitParticlesRenderer() {
	}

	public static void onAttack(Entity target, boolean isCrit) {
		VisualPresetModules.HitParticlesModule mod = MehrVisualsClient.getModuleManager().getHitParticlesModule();
		if (!mod.isEnabled() || target == null) {
			return;
		}
		int count = (int) Math.round(mod.count.getValue()) + (isCrit ? 6 : 0);
		double cx = target.getX();
		double cy = target.getY() + target.getBbHeight() * 0.56;
		double cz = target.getZ();

		int primary = mod.color.getEffectiveColor();
		int secondary = MehrVisualsClient.getModuleManager().getClickGuiModule().getSecondaryAccent();
		String shape = mod.shape.getValue();
		long now = System.currentTimeMillis();

		synchronized (PARTICLES) {
			for (int i = 0; i < count; i++) {
				if (PARTICLES.size() >= MAX_PARTICLES) {
					PARTICLES.remove(0);
				}
				double angle = RNG.nextDouble() * Math.PI * 2.0;
				double hSpeed = 0.06 + RNG.nextDouble() * 0.13;
				double vx = Math.cos(angle) * hSpeed;
				double vz = Math.sin(angle) * hSpeed;
				double vy = 0.06 + RNG.nextDouble() * 0.14;

				int typeIdx = switch (shape) {
					case "Stars" -> 0;
					case "Hearts" -> 1;
					case "Snow" -> 2;
					case "Orbs" -> 4;
					default -> RNG.nextInt(4); // Mixed: Star, Heart, Snowflake, Spark
				};

				int col = ColorUtil.lerpColor(primary, secondary, RNG.nextFloat() * 0.65f);
				if (isCrit && RNG.nextFloat() < 0.35f) {
					col = ColorUtil.lerpColor(col, 0xFFFFD166, 0.7f);
				}
				float rot = RNG.nextFloat() * (float) (Math.PI * 2.0);
				float rotSpeed = (RNG.nextFloat() - 0.5f) * 5.0f;
				float sizeMul = 0.75f + RNG.nextFloat() * 0.55f;
				long lifeMs = 950L + RNG.nextInt(550);

				PARTICLES.add(new Particle(cx, cy, cz, vx, vy, vz, rot, rotSpeed, sizeMul, typeIdx, col, now, lifeMs));
			}
		}
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.HitParticlesModule mod = MehrVisualsClient.getModuleManager().getHitParticlesModule();
		if (!mod.isEnabled() || client.level == null) {
			synchronized (PARTICLES) {
				PARTICLES.clear();
			}
			return;
		}
		long now = System.currentTimeMillis();
		synchronized (PARTICLES) {
			Iterator<Particle> it = PARTICLES.iterator();
			while (it.hasNext()) {
				Particle p = it.next();
				if (now - p.spawnMs >= p.lifeMs) {
					it.remove();
					continue;
				}
				p.prevX = p.x;
				p.prevY = p.y;
				p.prevZ = p.z;

				p.vy -= 0.0085;
				p.vx *= 0.94;
				p.vy *= 0.96;
				p.vz *= 0.94;

				double nx = p.x + p.vx;
				double ny = p.y + p.vy;
				double nz = p.z + p.vz;

				// Lightweight block bounce so custom particles bounce cleanly off terrain
				if (!client.level.getBlockState(BlockPos.containing(nx, p.y, p.z)).isAir()) {
					p.vx = -p.vx * 0.55;
					nx = p.x;
				}
				if (!client.level.getBlockState(BlockPos.containing(p.x, ny, p.z)).isAir()) {
					p.vy = -p.vy * 0.45;
					p.vx *= 0.85;
					p.vz *= 0.85;
					ny = p.y;
				}
				if (!client.level.getBlockState(BlockPos.containing(p.x, p.y, nz)).isAir()) {
					p.vz = -p.vz * 0.55;
					nz = p.z;
				}
				p.x = nx;
				p.y = ny;
				p.z = nz;
			}
		}
	}

	public static void render(LevelRenderContext context) {
		VisualPresetModules.HitParticlesModule mod = MehrVisualsClient.getModuleManager().getHitParticlesModule();
		if (!mod.isEnabled()) {
			return;
		}
		List<Particle> snapshot;
		synchronized (PARTICLES) {
			if (PARTICLES.isEmpty()) {
				return;
			}
			snapshot = new ArrayList<>(PARTICLES);
		}

		VisualTextures.ensureLoaded();
		long nanoNow = System.nanoTime();
		float dt = Math.min(0.05f, Math.max(0.001f, (nanoNow - lastNanos) / 1_000_000_000.0f));
		lastNanos = nanoNow;

		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 cam = camera.position();
		float ticks = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		float camYaw = camera.yRot();
		float camPitch = camera.xRot();
		float scaleBase = 0.14f * mod.size.getFloat();
		boolean bloom = mod.bloom.getValue();
		long now = System.currentTimeMillis();

		PoseStack matrix = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();

		// 1. Optional soft radial bloom behind every particle
		if (bloom) {
			collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
				Matrix4f mat = new Matrix4f();
				Quaternionf bill = new Quaternionf()
					.rotateY((float) Math.toRadians(-camYaw))
					.rotateX((float) Math.toRadians(camPitch));
				for (Particle p : snapshot) {
					float t = Math.min(1.0f, (now - p.spawnMs) / (float) p.lifeMs);
					float alpha = computeAlpha(t);
					if (alpha <= 0.01f) continue;
					double rx = p.prevX + (p.x - p.prevX) * ticks;
					double ry = p.prevY + (p.y - p.prevY) * ticks;
					double rz = p.prevZ + (p.z - p.prevZ) * ticks;
					float r = scaleBase * p.sizeMul * 2.1f * (0.4f + 0.6f * (1.0f - t));
					mat.set(pose.pose())
						.translate((float) (rx - cam.x), (float) (ry - cam.y), (float) (rz - cam.z))
						.rotate(bill);
					drawTexQuad(vc, mat, -r, -r, r, r, ColorUtil.withAlpha(p.color, 0.34f * alpha));
				}
			});
		}

		// 2. Render each custom particle texture batch
		Identifier[] texMap = {
			VisualTextures.PARTICLE_STAR,
			VisualTextures.PARTICLE_HEART,
			VisualTextures.PARTICLE_SNOWFLAKE,
			VisualTextures.PARTICLE_SPARK,
			VisualTextures.GLOW_ORB
		};

		for (int typeIdx = 0; typeIdx < texMap.length; typeIdx++) {
			final int targetType = typeIdx;
			boolean any = false;
			for (Particle p : snapshot) {
				if (p.typeIdx == targetType) {
					any = true;
					break;
				}
			}
			if (!any) continue;

			collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(texMap[targetType]), (pose, vc) -> {
				Matrix4f mat = new Matrix4f();
				for (Particle p : snapshot) {
					if (p.typeIdx != targetType) continue;
					p.rot += p.rotSpeed * dt;
					float t = Math.min(1.0f, (now - p.spawnMs) / (float) p.lifeMs);
					float alpha = computeAlpha(t);
					if (alpha <= 0.01f) continue;

					double rx = p.prevX + (p.x - p.prevX) * ticks;
					double ry = p.prevY + (p.y - p.prevY) * ticks;
					double rz = p.prevZ + (p.z - p.prevZ) * ticks;

					float appear = Math.min(1.0f, t / 0.12f);
					float r = scaleBase * p.sizeMul * appear * (0.45f + 0.55f * (1.0f - t));
					int col = ColorUtil.withAlpha(ColorUtil.lerpColor(p.color, 0xFFFFFFFF, 0.35f), 0.95f * alpha);

					Quaternionf bill = new Quaternionf()
						.rotateY((float) Math.toRadians(-camYaw))
						.rotateX((float) Math.toRadians(camPitch))
						.rotateZ(p.rot);

					mat.set(pose.pose())
						.translate((float) (rx - cam.x), (float) (ry - cam.y), (float) (rz - cam.z))
						.rotate(bill);
					drawTexQuad(vc, mat, -r, -r, r, r, col);
				}
			});
		}
	}

	private static float computeAlpha(float t) {
		if (t < 0.12f) {
			return t / 0.12f;
		}
		if (t > 0.65f) {
			return Math.max(0.0f, 1.0f - (t - 0.65f) / 0.35f);
		}
		return 1.0f;
	}

	private static void drawTexQuad(VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int color) {
		buf.addVertex(mat, x1, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y2, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x1, y2, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
	}
}

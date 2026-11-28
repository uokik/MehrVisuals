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
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class KillEffectRenderer {
	private static final long TRACK_TTL_MS = 6500L;
	private static final long TRIGGER_COOLDOWN_MS = 2500L;
	private static final int MAX_EFFECTS = 20;
	private static final Random RNG = new Random();

	private static final Map<Integer, TrackedTarget> TRACKED = new HashMap<>();
	private static final Map<Integer, Long> TRIGGERED = new HashMap<>();
	private static final List<KillEffectInstance> EFFECTS = new ArrayList<>();
	private static long lastFrameNanos = System.nanoTime();

	private static final class TrackedTarget {
		final LivingEntity entity;
		double x, y, z;
		float height;
		long lastHitMs;

		TrackedTarget(LivingEntity entity, long nowMs) {
			this.entity = entity;
			this.x = entity.getX();
			this.y = entity.getY();
			this.z = entity.getZ();
			this.height = Math.max(0.6f, entity.getBbHeight());
			this.lastHitMs = nowMs;
		}
	}

	private record SamplePoint(double x, double y, double z, float order, float radiusMul) {
	}

	private static final class Particle {
		double x, y, z;
		double vx, vy, vz;
		float size;
		float rot;
		float rotSpeed;
		int texType; // 0=STAR, 1=SPARK, 2=ORB
		int color;

		Particle(double x, double y, double z, double vx, double vy, double vz,
			float size, float rot, float rotSpeed, int texType, int color) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
			this.size = size;
			this.rot = rot;
			this.rotSpeed = rotSpeed;
			this.texType = texType;
			this.color = color;
		}
	}

	private static final class KillEffectInstance {
		final double x, y, z;
		final float height;
		final String style;
		final float scale;
		final int primaryColor;
		final int secondaryColor;
		final long startNanos;
		final double durationSec;
		final List<SamplePoint> boltPoints = new ArrayList<>();
		final List<Particle> particles = new ArrayList<>();

		KillEffectInstance(double x, double y, double z, float height, String style, float scale,
			int primaryColor, int secondaryColor, long nowNanos) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.height = height;
			this.style = style;
			this.scale = scale;
			this.primaryColor = primaryColor;
			this.secondaryColor = secondaryColor;
			this.startNanos = nowNanos;
			this.durationSec = switch (style) {
				case "SoulAscend" -> 2.10;
				case "Nova" -> 1.70;
				default -> 1.35;
			};

			if ("Lightning".equals(style)) {
				buildSampledBolt(x, y + 0.1, z, 9.0 * scale, 12, 1.0f, true);
				buildSampledBolt(x + (RNG.nextDouble() - 0.5) * 0.5 * scale, y + 0.1, z + (RNG.nextDouble() - 0.5) * 0.5 * scale, 7.2 * scale, 9, 0.55f, false);
				spawnBurst(x, y + height * 0.45, z, 28, scale);
			} else if ("Nova".equals(style)) {
				spawnBurst(x, y + height * 0.5, z, 36, scale);
			}
		}

		private void buildSampledBolt(double tx, double ty, double tz, double heightAbove, int segs, float radMul, boolean branch) {
			double curX = tx + (RNG.nextDouble() - 0.5) * 0.85 * scale;
			double curY = ty + heightAbove;
			double curZ = tz + (RNG.nextDouble() - 0.5) * 0.85 * scale;

			for (int i = 1; i <= segs; i++) {
				float p0 = (i - 1) / (float) segs;
				float p1 = i / (float) segs;
				double jitter = (1.0 - p1) * 0.55 * scale;
				double nextX = (i == segs) ? tx : tx + (RNG.nextDouble() - 0.5) * jitter;
				double nextY = ty + heightAbove * (1.0 - p1);
				double nextZ = (i == segs) ? tz : tz + (RNG.nextDouble() - 0.5) * jitter;

				addSampledLine(curX, curY, curZ, nextX, nextY, nextZ, p0, p1, radMul);

				if (branch && i > 2 && i < segs - 1 && RNG.nextFloat() < 0.45f) {
					double bx = nextX + (RNG.nextDouble() - 0.5) * 1.15 * scale;
					double by = nextY - (0.55 + RNG.nextDouble() * 0.55) * scale;
					double bz = nextZ + (RNG.nextDouble() - 0.5) * 1.15 * scale;
					addSampledLine(nextX, nextY, nextZ, bx, by, bz, p1, Math.min(1f, p1 + 0.1f), radMul * 0.52f);
				}

				curX = nextX;
				curY = nextY;
				curZ = nextZ;
			}
		}

		private void addSampledLine(double x1, double y1, double z1, double x2, double y2, double z2,
			float o0, float o1, float radMul) {
			double dist = Math.sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1) + (z2 - z1) * (z2 - z1));
			int steps = Math.max(2, Math.min(24, (int) Math.ceil(dist / 0.08)));
			for (int s = 0; s <= steps; s++) {
				double t = s / (double) steps;
				boltPoints.add(new SamplePoint(
					x1 + (x2 - x1) * t,
					y1 + (y2 - y1) * t,
					z1 + (z2 - z1) * t,
					(float) (o0 + (o1 - o0) * t),
					radMul
				));
			}
		}

		private void spawnBurst(double cx, double cy, double cz, int count, float s) {
			for (int i = 0; i < count; i++) {
				int col = (i % 3 == 0)
					? secondaryColor
					: ColorUtil.lerpColor(primaryColor, 0xFFFFFFFF, RNG.nextFloat() * 0.25f);
				double angle = RNG.nextDouble() * Math.PI * 2.0;
				double hSpeed = (1.6 + RNG.nextDouble() * 3.4) * s;
				double vx = Math.cos(angle) * hSpeed;
				double vz = Math.sin(angle) * hSpeed;
				double vy = (1.5 + RNG.nextDouble() * 3.8) * s;
				int tex = switch (i % 3) {
					case 0 -> 0;
					case 1 -> 1;
					default -> 2;
				};
				particles.add(new Particle(
					cx, cy, cz, vx, vy, vz,
					(0.11f + RNG.nextFloat() * 0.11f) * s,
					RNG.nextFloat() * 360f,
					(RNG.nextFloat() - 0.5f) * 320f,
					tex, col
				));
			}
		}
	}

	private KillEffectRenderer() {
	}

	public static void onAttack(LivingEntity target) {
		VisualPresetModules.KillEffectModule mod = MehrVisualsClient.getModuleManager().getKillEffectModule();
		if (!mod.isEnabled() || target == null) {
			return;
		}
		long now = System.currentTimeMillis();
		synchronized (TRACKED) {
			TRACKED.put(target.getId(), new TrackedTarget(target, now));
		}
	}

	public static void tick(Minecraft client) {
		if (client == null || client.level == null) {
			synchronized (TRACKED) {
				TRACKED.clear();
				TRIGGERED.clear();
			}
			synchronized (EFFECTS) {
				EFFECTS.clear();
			}
			return;
		}

		VisualPresetModules.KillEffectModule mod = MehrVisualsClient.getModuleManager().getKillEffectModule();
		long nowMs = System.currentTimeMillis();

		if (mod.isEnabled() && client.crosshairPickEntity instanceof LivingEntity living && living.isAlive()) {
			synchronized (TRACKED) {
				TRACKED.put(living.getId(), new TrackedTarget(living, nowMs));
			}
		}

		synchronized (TRACKED) {
			TRIGGERED.entrySet().removeIf(entry -> (nowMs - entry.getValue()) > TRIGGER_COOLDOWN_MS);

			Iterator<Map.Entry<Integer, TrackedTarget>> it = TRACKED.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<Integer, TrackedTarget> entry = it.next();
				TrackedTarget tracked = entry.getValue();
				LivingEntity entity = tracked.entity;

				if (!entity.isRemoved()) {
					tracked.x = entity.getX();
					tracked.y = entity.getY();
					tracked.z = entity.getZ();
					tracked.height = Math.max(0.6f, entity.getBbHeight());
				}

				boolean dead = entity.isDeadOrDying() || !entity.isAlive() || entity.isRemoved();
				if (dead) {
					if (mod.isEnabled() && !TRIGGERED.containsKey(entry.getKey())) {
						TRIGGERED.put(entry.getKey(), nowMs);
						spawnEffect(client, tracked.x, tracked.y, tracked.z, tracked.height, mod);
					}
					it.remove();
					continue;
				}

				if ((nowMs - tracked.lastHitMs) > TRACK_TTL_MS) {
					it.remove();
				}
			}
		}
	}

	private static void spawnEffect(Minecraft client, double x, double y, double z, float height,
		VisualPresetModules.KillEffectModule mod) {
		int primary = mod.color.getEffectiveColor();
		int secondary = MehrVisualsClient.getModuleManager().getClickGuiModule().getSecondaryAccent();
		String style = mod.style.getValue();
		float scale = mod.scale.getValue().floatValue();
		long nowNanos = System.nanoTime();

		synchronized (EFFECTS) {
			if (EFFECTS.size() >= MAX_EFFECTS) {
				EFFECTS.remove(0);
			}
			EFFECTS.add(new KillEffectInstance(x, y, z, height, style, scale, primary, secondary, nowNanos));
		}

		if (mod.sound.getValue() && client.player != null) {
			if ("Lightning".equals(style)) {
				client.player.playSound(SoundEvents.LIGHTNING_BOLT_IMPACT, 0.50f, 1.35f);
			} else {
				client.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.60f, 1.25f);
			}
		}
	}

	public static void render(LevelRenderContext context) {
		long nowNanos = System.nanoTime();
		double dt = Math.min(0.05, Math.max(0.0005, (nowNanos - lastFrameNanos) / 1_000_000_000.0));
		lastFrameNanos = nowNanos;

		VisualPresetModules.KillEffectModule mod = MehrVisualsClient.getModuleManager().getKillEffectModule();
		if (!mod.isEnabled()) {
			return;
		}

		List<KillEffectInstance> snapshot;
		synchronized (EFFECTS) {
			Iterator<KillEffectInstance> it = EFFECTS.iterator();
			while (it.hasNext()) {
				KillEffectInstance effect = it.next();
				double ageSec = (nowNanos - effect.startNanos) / 1_000_000_000.0;
				if (ageSec >= effect.durationSec) {
					it.remove();
					continue;
				}
				updateParticles(effect, dt);
			}
			if (EFFECTS.isEmpty()) {
				return;
			}
			snapshot = new ArrayList<>(EFFECTS);
		}

		VisualTextures.ensureLoaded();

		Minecraft mc = Minecraft.getInstance();
		Camera camera = mc.gameRenderer.mainCamera();
		Vec3 cam = camera.position();
		Quaternionf billboard = new Quaternionf()
			.rotateY((float) Math.toRadians(-camera.yRot()))
			.rotateX((float) Math.toRadians(camera.xRot()));

		PoseStack matrix = context.poseStack();
		SubmitNodeCollector collector = context.submitNodeCollector();

		for (KillEffectInstance effect : snapshot) {
			double ageSec = (nowNanos - effect.startNanos) / 1_000_000_000.0;
			float progress = Math.min(1f, Math.max(0f, (float) (ageSec / effect.durationSec)));
			float fade = smoothEnvelope(progress);

			renderGroundShockwaves(matrix, collector, cam, effect, progress, fade);
			renderCenterBloom(matrix, collector, cam, billboard, effect, progress);

			switch (effect.style) {
				case "Lightning" -> renderVolumetricLightning(matrix, collector, cam, billboard, effect, progress);
				case "Nova" -> renderVolumetricNova(matrix, collector, cam, billboard, effect, progress, fade);
				default -> renderSoulAscend(matrix, collector, cam, billboard, effect, progress, fade);
			}

			if (!effect.particles.isEmpty()) {
				renderBurstParticles(matrix, collector, camera, cam, billboard, effect, progress, fade);
			}
		}
	}

	private static void updateParticles(KillEffectInstance effect, double dt) {
		double hDrag = Math.pow(0.08, dt);
		double vDrag = Math.pow(0.22, dt);
		for (Particle p : effect.particles) {
			p.x += p.vx * dt;
			p.y += p.vy * dt;
			p.z += p.vz * dt;
			p.vx *= hDrag;
			p.vz *= hDrag;
			p.vy = p.vy * vDrag - 3.4 * dt;
			p.rot += (float) (p.rotSpeed * dt);
		}
	}

	private static float smoothEnvelope(float t) {
		float in = Math.min(1f, t / 0.10f);
		float out = 1f - Math.max(0f, (t - 0.15f) / 0.85f);
		return in * out * out;
	}

	private static void renderCenterBloom(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam, Quaternionf billboard,
		KillEffectInstance effect, float progress) {
		float flashT = Math.min(1f, progress / 0.36f);
		if (flashT >= 1f) {
			return;
		}
		float alpha = (float) Math.pow(1.0 - flashT, 2.0);
		float eased = 1f - (float) Math.pow(1.0 - flashT, 2.6);
		float r = (0.35f + eased * 1.45f) * effect.scale;
		double wy = effect.y + effect.height * 0.45;

		int outerCol = ColorUtil.withAlpha(effect.primaryColor, 0.70f * alpha);
		int coreCol = ColorUtil.withAlpha(0xFFFFFFFF, 0.85f * alpha);

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f(pose.pose())
				.translate((float) (effect.x - cam.x), (float) (wy - cam.y), (float) (effect.z - cam.z))
				.rotate(billboard);
			drawTexQuad(vc, mat, -r, -r, r, r, outerCol);
			drawTexQuad(vc, mat, -r * 0.48f, -r * 0.48f, r * 0.48f, r * 0.48f, coreCol);
		});
	}

	private static void renderGroundShockwaves(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam,
		KillEffectInstance effect, float progress, float fade) {
		Identifier tex = switch (effect.style) {
			case "Nova" -> VisualTextures.JUMP_HEX;
			case "SoulAscend" -> VisualTextures.JUMP_RUNES;
			default -> VisualTextures.JUMP_STAR;
		};

		float eased = 1f - (float) Math.pow(1.0 - progress, 3.0);
		float r1 = (0.28f + eased * 2.35f) * effect.scale;
		float rot1 = progress * 1.45f;
		int col1 = ColorUtil.withAlpha(effect.primaryColor, 0.88f * fade);

		matrix.pushPose();
		matrix.translate(-cam.x, -cam.y, -cam.z);
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(tex), (pose, vc) -> {
			Matrix4f mat = pose.pose();
			drawDoubleSidedGroundQuad(vc, mat, (float) effect.x, (float) (effect.y + 0.03), (float) effect.z, r1, rot1, col1);
		});

		float p2 = Math.max(0f, (progress - 0.10f) / 0.90f);
		if (p2 > 0f && p2 < 1f) {
			float eased2 = 1f - (float) Math.pow(1.0 - p2, 2.5);
			float r2 = (0.22f + eased2 * 1.90f) * effect.scale;
			float fade2 = (1f - p2) * (1f - p2);
			int col2 = ColorUtil.withAlpha(effect.secondaryColor, 0.65f * fade2);
			collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.JUMP_RIPPLE), (pose, vc) -> {
				Matrix4f mat = pose.pose();
				drawDoubleSidedGroundQuad(vc, mat, (float) effect.x, (float) (effect.y + 0.045), (float) effect.z, r2, -progress * 0.9f, col2);
			});
		}
		matrix.popPose();
	}

	private static void renderVolumetricLightning(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam, Quaternionf billboard,
		KillEffectInstance effect, float progress) {
		float head = Math.min(1f, progress / 0.06f);
		float boltFade = (float) Math.pow(Math.max(0.0, 1.0 - Math.min(1.0, progress * 1.45)), 1.6);
		if (boltFade <= 0.01f) {
			return;
		}
		float flicker = 0.88f + 0.12f * (float) Math.sin(progress * 42.0);
		float alpha = boltFade * flicker;
		int coreBase = ColorUtil.lerpColor(effect.primaryColor, 0xFFFFFFFF, 0.90f);

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			// Pass 1: colored outer plasma glow
			for (SamplePoint pt : effect.boltPoints) {
				if (pt.order > head) continue;
				float rOuter = 0.21f * pt.radiusMul * effect.scale * (0.45f + 0.55f * alpha);
				int col = ColorUtil.withAlpha(effect.primaryColor, 0.26f * alpha);
				mat.set(pose.pose())
					.translate((float) (pt.x - cam.x), (float) (pt.y - cam.y), (float) (pt.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rOuter, -rOuter, rOuter, rOuter, col);
			}
			// Pass 2: crisp white-hot core
			for (SamplePoint pt : effect.boltPoints) {
				if (pt.order > head) continue;
				float rCore = 0.075f * pt.radiusMul * effect.scale * (0.5f + 0.5f * alpha);
				int col = ColorUtil.withAlpha(coreBase, 0.86f * alpha);
				mat.set(pose.pose())
					.translate((float) (pt.x - cam.x), (float) (pt.y - cam.y), (float) (pt.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rCore, -rCore, rCore, rCore, col);
			}
		});
	}

	private static void renderVolumetricNova(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam, Quaternionf billboard,
		KillEffectInstance effect, float progress, float fade) {
		float grow = 1f - (float) Math.pow(1.0 - Math.min(1f, progress / 0.22f), 2.5);
		float pillarH = 6.2f * effect.scale * grow;
		float baseR = (0.34f + progress * 0.26f) * effect.scale;
		int coreBase = ColorUtil.lerpColor(effect.primaryColor, 0xFFFFFFFF, 0.88f);

		int beamSamples = 42;
		float ringRadius = (0.45f + (1f - (float) Math.pow(1.0 - progress, 2.6)) * 1.95f) * effect.scale;
		double ringY = effect.y + effect.height * 0.52 + progress * 0.65 * effect.scale;
		int ringSegs = Math.max(72, (int) Math.ceil((Math.PI * 2.0 * ringRadius) / 0.04));

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();

			// 1. Volumetric ascending light pillar (outer halo + core)
			for (int i = 0; i < beamSamples; i++) {
				float frac = i / (float) (beamSamples - 1);
				float yOff = frac * pillarH;
				float heightFade = (1f - frac) * (1f - frac * 0.35f);
				float rOuter = baseR * (1.0f + frac * 0.65f);
				int col = ColorUtil.withAlpha(effect.primaryColor, 0.26f * fade * heightFade);
				mat.set(pose.pose())
					.translate((float) (effect.x - cam.x), (float) (effect.y + yOff - cam.y), (float) (effect.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rOuter, -rOuter, rOuter, rOuter, col);
			}
			for (int i = 0; i < beamSamples; i++) {
				float frac = i / (float) (beamSamples - 1);
				float yOff = frac * pillarH * 0.92f;
				float heightFade = (1f - frac);
				float rCore = baseR * 0.46f * (1.0f - frac * 0.35f);
				int col = ColorUtil.withAlpha(coreBase, 0.72f * fade * heightFade);
				mat.set(pose.pose())
					.translate((float) (effect.x - cam.x), (float) (effect.y + yOff - cam.y), (float) (effect.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rCore, -rCore, rCore, rCore, col);
			}

			// 2. Smooth expanding 3D volumetric energy halo ring (TargetEsp style)
			float rRingOuter = 0.16f * effect.scale * (0.4f + 0.6f * fade);
			float rRingCore = 0.07f * effect.scale * (0.4f + 0.6f * fade);
			for (int i = 0; i < ringSegs; i++) {
				double a = (Math.PI * 2.0 * i) / ringSegs;
				double wx = effect.x + Math.cos(a) * ringRadius;
				double wz = effect.z + Math.sin(a) * ringRadius;
				double wy = ringY + Math.sin(a * 2.0 + progress * 6.0) * 0.18 * effect.scale;
				float wave = (float) (0.5 + 0.5 * Math.sin(a * 2.0 - progress * 8.0));
				int outerCol = ColorUtil.withAlpha(ColorUtil.lerpColor(effect.primaryColor, effect.secondaryColor, wave * 0.65f), 0.25f * fade);

				mat.set(pose.pose())
					.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -rRingOuter, -rRingOuter, rRingOuter, rRingOuter, outerCol);
				drawTexQuad(vc, mat, -rRingCore, -rRingCore, rRingCore, rRingCore, ColorUtil.withAlpha(coreBase, 0.72f * fade));
			}
		});
	}

	private static void renderSoulAscend(PoseStack matrix, SubmitNodeCollector collector, Vec3 cam, Quaternionf billboard,
		KillEffectInstance effect, float progress, float fade) {
		int soulCount = 5;
		int trailLen = 22;
		float ascendHeight = 4.2f * effect.scale;
		float baseRadius = (0.55f + (float) Math.sin(progress * Math.PI) * 0.35f) * effect.scale;
		int coreColor = ColorUtil.lerpColor(effect.primaryColor, 0xFFFFFFFF, 0.88f);

		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();

			// Pass 1: colored neon aura & trail
			for (int o = 0; o < soulCount; o++) {
				double phaseOffset = (Math.PI * 2.0 / soulCount) * o;
				for (int t = trailLen - 1; t >= 0; t--) {
					float sampleProg = Math.max(0f, progress - t * 0.011f);
					if (sampleProg <= 0f) continue;

					float frac = 1.0f - (float) t / trailLen;
					float smoothFrac = frac * frac;
					double easedY = 1.0 - Math.pow(1.0 - sampleProg, 1.45);
					double a = phaseOffset + sampleProg * 11.5;
					double r = baseRadius * (1.0 - sampleProg * 0.45);

					double wx = effect.x + Math.cos(a) * r;
					double wy = effect.y + 0.2 + easedY * ascendHeight + Math.sin(a * 2.0 + o) * 0.08 * effect.scale;
					double wz = effect.z + Math.sin(a) * r;

					int gradCol = ColorUtil.lerpColor(effect.secondaryColor, effect.primaryColor, frac);
					float rOuter = (0.065f + 0.145f * frac) * effect.scale;

					mat.set(pose.pose())
						.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
						.rotate(billboard);

					if (t == 0) {
						drawTexQuad(vc, mat, -rOuter * 1.85f, -rOuter * 1.85f, rOuter * 1.85f, rOuter * 1.85f,
							ColorUtil.withAlpha(gradCol, 0.26f * fade));
					}
					drawTexQuad(vc, mat, -rOuter, -rOuter, rOuter, rOuter,
						ColorUtil.withAlpha(gradCol, 0.46f * smoothFrac * fade));
				}
			}

			// Pass 2: bright white-hot core
			for (int o = 0; o < soulCount; o++) {
				double phaseOffset = (Math.PI * 2.0 / soulCount) * o;
				for (int t = trailLen - 1; t >= 0; t--) {
					float sampleProg = Math.max(0f, progress - t * 0.011f);
					if (sampleProg <= 0f) continue;

					float frac = 1.0f - (float) t / trailLen;
					float smoothFrac = frac * frac;
					double easedY = 1.0 - Math.pow(1.0 - sampleProg, 1.45);
					double a = phaseOffset + sampleProg * 11.5;
					double r = baseRadius * (1.0 - sampleProg * 0.45);

					double wx = effect.x + Math.cos(a) * r;
					double wy = effect.y + 0.2 + easedY * ascendHeight + Math.sin(a * 2.0 + o) * 0.08 * effect.scale;
					double wz = effect.z + Math.sin(a) * r;

					float rCore = (0.028f + 0.065f * frac) * effect.scale;
					mat.set(pose.pose())
						.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
						.rotate(billboard);
					drawTexQuad(vc, mat, -rCore, -rCore, rCore, rCore,
						ColorUtil.withAlpha(coreColor, 0.90f * smoothFrac * fade));
				}
			}
		});

		// Sparkling star head on each ascending soul
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.PARTICLE_STAR), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			for (int o = 0; o < soulCount; o++) {
				double phaseOffset = (Math.PI * 2.0 / soulCount) * o;
				double easedY = 1.0 - Math.pow(1.0 - progress, 1.45);
				double a = phaseOffset + progress * 11.5;
				double r = baseRadius * (1.0 - progress * 0.45);
				double wx = effect.x + Math.cos(a) * r;
				double wy = effect.y + 0.2 + easedY * ascendHeight + Math.sin(a * 2.0 + o) * 0.08 * effect.scale;
				double wz = effect.z + Math.sin(a) * r;
				float starR = 0.16f * effect.scale;
				Quaternionf headBill = new Quaternionf(billboard).rotateZ(progress * 6.0f + o);
				mat.set(pose.pose())
					.translate((float) (wx - cam.x), (float) (wy - cam.y), (float) (wz - cam.z))
					.rotate(headBill);
				drawTexQuad(vc, mat, -starR, -starR, starR, starR, ColorUtil.withAlpha(0xFFFFFFFF, 0.85f * fade));
			}
		});
	}

	private static void renderBurstParticles(PoseStack matrix, SubmitNodeCollector collector, Camera camera, Vec3 cam,
		Quaternionf billboard, KillEffectInstance effect, float progress, float fade) {
		float appear = Math.min(1f, progress / 0.08f);
		float camYaw = camera.yRot();
		float camPitch = camera.xRot();

		// 1. Soft under-glow aura on every burst particle
		collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(VisualTextures.GLOW_ORB), (pose, vc) -> {
			Matrix4f mat = new Matrix4f();
			for (Particle p : effect.particles) {
				float r = p.size * appear * (0.45f + 0.55f * (1f - progress)) * 2.1f;
				mat.set(pose.pose())
					.translate((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
					.rotate(billboard);
				drawTexQuad(vc, mat, -r, -r, r, r, ColorUtil.withAlpha(p.color, 0.34f * fade));
			}
		});

		// 2. Crisp particle shapes batched by texture
		Identifier[] texMap = {
			VisualTextures.PARTICLE_STAR,
			VisualTextures.PARTICLE_SPARK,
			VisualTextures.GLOW_ORB
		};
		for (int typeIdx = 0; typeIdx < texMap.length; typeIdx++) {
			final int targetType = typeIdx;
			boolean any = false;
			for (Particle p : effect.particles) {
				if (p.texType == targetType) {
					any = true;
					break;
				}
			}
			if (!any) continue;

			collector.submitCustomGeometry(matrix, RenderTypes.entityTranslucentEmissive(texMap[targetType]), (pose, vc) -> {
				Matrix4f mat = new Matrix4f();
				for (Particle p : effect.particles) {
					if (p.texType != targetType) continue;
					float r = p.size * appear * (0.45f + 0.55f * (1f - progress));
					int col = ColorUtil.withAlpha(ColorUtil.lerpColor(p.color, 0xFFFFFFFF, 0.35f), 0.94f * fade);
					Quaternionf bill = new Quaternionf()
						.rotateY((float) Math.toRadians(-camYaw))
						.rotateX((float) Math.toRadians(camPitch))
						.rotateZ((float) Math.toRadians(p.rot));
					mat.set(pose.pose())
						.translate((float) (p.x - cam.x), (float) (p.y - cam.y), (float) (p.z - cam.z))
						.rotate(bill);
					drawTexQuad(vc, mat, -r, -r, r, r, col);
				}
			});
		}
	}

	private static void drawDoubleSidedGroundQuad(VertexConsumer vc, Matrix4f mat,
		float cx, float cy, float cz, float r, float rot, int col) {
		float cos = (float) Math.cos(rot);
		float sin = (float) Math.sin(rot);
		float[] lx = {-r, -r, r, r};
		float[] lz = {-r, r, r, -r};
		float[] u = {0, 0, 1, 1};
		float[] v = {0, 1, 1, 0};

		for (int i = 0; i < 4; i++) {
			float rx = lx[i] * cos - lz[i] * sin;
			float rz = lx[i] * sin + lz[i] * cos;
			vc.addVertex(mat, cx + rx, cy, cz + rz)
				.setColor(col).setUv(u[i], v[i]).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(0x00F000F0).setNormal(0, 1, 0);
		}
		for (int i = 3; i >= 0; i--) {
			float rx = lx[i] * cos - lz[i] * sin;
			float rz = lx[i] * sin + lz[i] * cos;
			vc.addVertex(mat, cx + rx, cy, cz + rz)
				.setColor(col).setUv(u[i], v[i]).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(0x00F000F0).setNormal(0, -1, 0);
		}
	}

	private static void drawTexQuad(VertexConsumer buf, Matrix4f mat, float x1, float y1, float x2, float y2, int color) {
		buf.addVertex(mat, x1, y1, 0).setColor(color).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y1, 0).setColor(color).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x2, y2, 0).setColor(color).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
		buf.addVertex(mat, x1, y2, 0).setColor(color).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0x00F000F0).setNormal(0, 0, 1);
	}
}

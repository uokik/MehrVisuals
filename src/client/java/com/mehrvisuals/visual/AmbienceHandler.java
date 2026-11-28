package com.mehrvisuals.visual;

import com.mehrvisuals.MehrVisualsClient;
import com.mehrvisuals.module.impl.VisualPresetModules;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;

public final class AmbienceHandler {
	private AmbienceHandler() {
	}

	public static void tick(Minecraft client) {
		VisualPresetModules.AmbienceModule mod = MehrVisualsClient.getModuleManager().getAmbienceModule();
		if (!mod.isEnabled() || client.level == null || client.player == null) {
			return;
		}

		String weather = mod.weather.getValue();
		if (!"Off".equals(weather)) {
			ParticleOptions particle = switch (weather) {
				case "Snow" -> ParticleTypes.SNOWFLAKE;
				case "Neon Rain" -> ParticleTypes.ELECTRIC_SPARK;
				default -> ParticleTypes.CHERRY_LEAVES;
			};

			RandomSource rng = client.level.getRandom();
			double px = client.player.getX();
			double py = client.player.getY();
			double pz = client.player.getZ();

			int count = "Neon Rain".equals(weather) ? 6 : 3;
			for (int i = 0; i < count; i++) {
				double x = px + (rng.nextDouble() - 0.5) * 20.0;
				double y = py + 3.0 + rng.nextDouble() * 8.0;
				double z = pz + (rng.nextDouble() - 0.5) * 20.0;
				double vx = "Neon Rain".equals(weather) ? 0.0 : (rng.nextDouble() - 0.5) * 0.04;
				double vy = "Neon Rain".equals(weather) ? -0.45 : -0.04;
				double vz = "Neon Rain".equals(weather) ? 0.0 : (rng.nextDouble() - 0.5) * 0.04;
				client.level.addParticle(particle, x, y, z, vx, vy, vz);
			}
		}
	}
}

<div align="center">
  <img src="src/main/resources/assets/mehrvisuals/logo.svg" width="96" alt="MehrVisuals Logo">
  <h1>MehrVisuals</h1>
  <p>A client-side visual mod for <strong>Minecraft 26.3 (Fabric)</strong> with Liquid Glass HUDs, an interactive Dynamic Island, and 3D effects.</p>
</div>

---

## Features

### Liquid Glass HUD & Mergeable Widgets
- **Liquid Glass Panels:** Translucent blurred glass HUD widgets with customizable tint and smooth animations.
- **Snap & Merge HUDs:** Drag HUD widgets close to each other in the editor to snap and merge them into a single combined card.
- **Included HUDs:** `TargetHUD`, `ArmorHUD`, `PotionEffects`, `Compass`, `Biome`, `Coordinates`, and `Watermark`.

### Interactive Dynamic Island
- **Now Playing Music Player:** Automatically displays your current track, album cover, visualizer, and progress bar - with clickable **Play / Pause / Skip / Seek** controls directly in Minecraft (works on **Windows**, **Linux**, and **macOS** with no login or setup).
- **Screenshot Previews:** Shows a preview thumbnail whenever you take a screenshot.
- **Low Durability Warnings:** Alerts you when your armor or tools drop below your durability threshold.

### World, Player & Combat Visuals
- **Combat:** `TargetESP`, `HitBubbles`, `HitParticles`, `KillEffect` (Lightning, Nova, Soul Ascend).
- **Player & World:** `JumpCircles`, `Trails` (DashCubes & Ribbon), `Hat` (ChinaHat & Crown), `Ambience` (custom time, fog tint, sakura/snow/neon rain particles).

---

## Controls

| Action | Key / Mouse |
| --- | --- |
| Open ClickGUI & HUD Editor | `Right Shift` |
| Interact with Dynamic Island mid-game (hold or tap) | `N` |
| Move / Merge a HUD Widget | `Left Drag` outside the menu |
| Move a Whole Merged HUD Group Together | `Shift + Left Drag` or `Right Drag` |

All keybinds can also be customized in Minecraft's **Controls** menu.

---

## Installation

1. Install **Minecraft 26.3** with **Fabric Loader** (`>= 0.20.1`).
2. Download and install **Fabric API** (`0.167.0+26.3` or newer).
3. Drop the `mehrvisuals` `.jar` into your `.minecraft/mods` folder.
4. Launch the game and press **`Right Shift`** to customize everything.

---

<details>
<summary>Building from source (for developers)</summary>

Requires **Java 25+**:

```bash
./gradlew build
```

The compiled JAR is generated in `build/libs/`.

</details>

---

## License

[MIT License](LICENSE)

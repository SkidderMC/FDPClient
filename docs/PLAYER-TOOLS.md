# Crafting, recordings and visual tools

These settings are optional. Use a local test world when checking a new profile.

## Workbench

Open an empty 3×3 table with an empty cursor. Enable AutoCrafter and set Target to an item ID such as `minecraft:stick`. With Recursive enabled, a log can supply the missing planks. The planner checks materials and free space before clicking. It accepts shaped and shapeless vanilla recipes and resolvable Forge ore recipes. It leaves tagged items and container-return recipes alone.

CraftAll repeats batches. Turn it off for one final recipe. Delay applies between recipes. An occupied grid or cursor pauses work. Clear either manually after an interrupted operation. Recipes with ambiguous output, unsupported ingredients, more than 64 steps or more than 10 levels are skipped.

## Movement and clicks

- In MovementRecorder, choose a Profile and Record. Enable the module at the starting position and turn it off to save. Choose Replay at the same location and face the same direction. The module compares the dimension and a 3×3×3 neighborhood. It plays forward, strafe, jump, sneak, sprint and view angles through the input event. World changes stop playback. Differences in speed, collisions or other modules can change the final position.
- A movement take has a maximum of 12,000 frames. Files live in `FDPCLIENT/movement_recordings/inputs-<profile>.json`. Reusing a profile replaces that take. Old position-only files remain on disk.
- ClickRecorder still creates a chart. With SaveIntervals enabled, record at least two left clicks and disable the module to write `FDPCLIENT/click-patterns/<profile>.json`. In AutoClicker choose Recorded and set RecordedProfile to the same name. The recorded intervals replace the generated timing. A missing file uses Stabilized. Left and right playback have separate cursors.
- Click files contain a version and a sequence of milliseconds, for example `{"version":1,"intervalsMs":[140,172,155]}`. Use 1–4096 positive intervals of at most 10,000 ms each. The directory watcher reloads additions, replacements and deletions. During an invalid edit it retains the previous valid copy. Fix the file or remove it to clear the old entry.
- Use 1–48 letters from A to Z, digits, underscores or hyphens for a profile name. Avoid reserved device names. Both recorders default to `latest`.

## World markers

Enable BlockMarker and point at a block. Press M (configurable with MarkKey) to add or remove it. Each named profile supports up to 512 positions. The storage path under `FDPCLIENT/block-markers` separates servers or saves and dimensions. Use a distinct profile per map if a server rotates maps in one dimension.

BlockTraceESP follows the nearest marker in the selected profile or a selected block type. Choose Source and Radius. The line represents a bounded walking route with two blocks of clearance over solid ground and single-block steps. No route means the search did not reach the destination in the loaded area and budget. The module never steers the player.

## Rendering

- Select LiquidGlass in the Targets HUD element. The panel scales with the name, shows health and fades with the HUD.
- SkeletonESP displays adult player poses. Turn PlayersOnly off to include supported biped, enderman, villager and iron golem models.
- ChunkAnimator animates newly visible terrain sections. Select Rise or Fall, then adjust Distance and Duration. Renderers that replace the vanilla chunk transform may bypass this effect.
- Enable FXAA and MotionBlur separately or together. They share one OpenGL 2.0 pass before the HUD. Disable anaglyph mode. The history resets on resize, a long pause, or a world change. Shader initialization errors go to the log.
- GlStateDiffDebugger samples the render state around world overlays. Its tag shows a count. The client log gives the values that changed. A difference alone does not identify a faulty module.

## Verification

The standard Gradle check includes planner, input format, route, file watcher and registry tests. Set the environment variable `FDP_TEST_NATIVES` to the directory with the local LWJGL 2 native libraries to include the offscreen OpenGL test on a supported desktop.

## ViaVersion on Forge 1.8.9

Run `gradlew viaForgeMods` and place the two JARs from `build/viaforge/mods/` in the same Forge profile. This task checks the release SHA-256 of [ViaForge 4.3.2 for 1.8.9](https://github.com/ViaVersion/ViaForge/releases/tag/4.3.2). For an offline build, supply `-PviaForgeJar=/path/to/viaforge-mc189-4.3.2.jar`. Keep only one copy of ViaForge installed.

In Multiplayer the Via button changes the global target. Add, Edit and Direct Connect have a protocol picker. Reset clears that override and follows the global target. Save commits an edit to the server list. Cancel leaves the saved version alone. Direct Connect uses a temporary entry. ViaForge owns protocol translation and persistence. Without the companion mod the standard 1.8.9 client continues to work.

## ONNX models

Place a trusted `name.onnx` next to `name.json` in `FDPCLIENT/neural-models`. Choose it in AiAim → Models. The registry scans before settings load and watches both files while AiAim is active. RefreshModels forces a reload. None unloads the session. The client does not ship a trained model.

The model takes one float32 tensor named by the graph, shaped `[1,10,28]` or `[1,280]`. Dynamic axes are accepted. The first float32 output must give a yaw/pitch pair, using the last frame for sequence outputs. The JSON contains 28 ordered `features` and two `targets`. Each entry needs `name`, `method` (minmax, divide, clamp or identity), `lo` and `hi`. The order must match RotationFeatureExtractor. ShowStatus reports unusable models. Correct the files or select a different model to retry.

## LiquidGlass shader

In the Targets HUD element, choose LiquidGlass. Glass Shader samples the scene under the panel with a two-stage diagonal blur, a rounded outline and a soft shadow. Glass Blur controls the sample radius in screen pixels. Glass Tint, Glass Border and Glass Shadow control the colors and shadow strength. Switch off Glass Shader for a flat panel. FXAA and MotionBlur remain independent world effects.

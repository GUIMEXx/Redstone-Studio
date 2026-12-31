# Redstone Studio 0.9.19-pre.1 · 3D bus routing

**MIT license update.** The JAR attached to this pre-release replaces the original 0.9.19-pre.1 JAR. The version and behaviour are unchanged. All 433 compiled classes are identical. Only the license, notices and Fabric license metadata changed. Use the updated `SHA256SUMS.txt` to verify your download.

For the matching MIT sources, download **redstone-studio-0.9.19-pre.1-MIT-sources.zip** from the release assets. The original tag is unchanged. GitHub’s automatic “Source code” archives still contain the original revision and its previous license.

**Experimental pre-release for Minecraft Java 26.3.** Back up your world and try this build on a copy in single-player Creative. Multiplayer and migration from earlier builds still need testing.

## Try a route

Replace the previous mod JAR with **redstone-studio-0.9.19-pre.1.jar** in your profile’s `mods` folder. Use Java 25, Fabric Loader 0.20.1 and Fabric API 0.170.0+26.3. Keep only one copy of Redstone Studio installed.

Press **F7** and open the routing panel. With measurements enabled, use the wrench to mark A with a left click and B with a right click. Start with two bits in Auto. Check the preview and nearby connections before building, then power each input separately.

## What changed since 0.9.18

- The redesigned routing panel brings together automatic 3D routing, a preview and diagnostics you can copy. Compare routes by delay, distance, footprint, material cost or line arrangement, or choose a balanced route.
- Route **1 to 32 bits** side by side or in a vertical stack. Climb with glass steps, descend in a spiral or use regular and compact stairs. Pick wool, concrete, glass or terracotta and assign colours to individual bits.
- Use C to branch off a full bus or selected bits. Match internal repeater delays to the slowest bit, either across both outputs or separately. Check available input power and the needs of the downstream circuit when connecting existing lines.
- Larger jobs run in stages. Review progress, pause and resume construction, or undo changes. Check for conflicts if the world has changed since the preview.

## Known limits

Short pulses can stretch. Complex analogue circuits and ambiguous inputs need manual checks. A large route with a required waypoint can exhaust the search budget even when a straight bus of the same width works. The first calculation and large undo operations may cause a noticeable pause.

ROM addressing is still being qualified. Some graphical tests from ROUTE-08 failed and still need classification. Targeted routing checks do not establish that the full graphical suite passes.

If a route fails, please include the copied route details, expected behaviour and actual result in a [bug report](https://github.com/GUIMEXx/Redstone-Studio/issues). Remove private information first.

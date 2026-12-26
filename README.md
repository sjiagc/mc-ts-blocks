# TS Blocks

A NeoForge mod for Minecraft 26.3 (NeoForge 26.3.0.100) that adds two redstone blocks. Both are
registered in the `ts` namespace; the mod id is `ts_blocks`.

How to play with it: the [user manual](doc/user-manual.md). How it works inside: the
[design doc](doc/design.md).

## Switch block (`ts:switch_block`)

A silver block that is either active or inactive.

- **Inputs:** only buttons and levers attached to the block change its state. Other redstone is
  ignored. A button toggles it on each press. A lever holds it: on activates it, off deactivates it.
- **Front face:** when placed, the front faces you. An active block outputs a signal of 15 from its
  other five faces; the front outputs nothing.
- **Clusters:** switch blocks touching face to face form a cluster, and only one block in a cluster can
  be active. Activating one turns the others off.
- **Lever priority:** while any lever in a cluster is on, the active block is the lever-on block with
  the largest x, then the largest z, then the largest y. Buttons do nothing while a lever is on.
- **Look:** the side faces show a red slot and the front a red square frame, lit when active. The
  centre of the front is left plain so a button or lever fits there.

## Wire (`ts:wire`)

A redstone-like cable that links to at most two neighbours, so it makes lines and corners but never T
or + junctions.

- **Modes:** right-click toggles between straight mode (the default) and turning mode. A straight wire
  runs the way the player faced when placing it (north–south or east–west), links only at its two
  ends, and never changes direction because of its neighbours. A turning wire's links form a corner,
  picked automatically. Turning wires show a bigger knot.
- **Links:** other wires take priority over other blocks, and existing wire-to-wire links are never
  dropped for a new neighbour. The wire steps up and down blocks like redstone dust. It links to
  redstone components such as switch blocks, but not to vanilla redstone dust.
- **Signal:** no loss with distance. A connected run carries the strongest input any part of it
  receives, from 0 to 15, at any length, and goes dark as a whole when the input is removed.
- **Output:** it powers the block below it and the blocks it points into. A straight wire points
  both ways along its direction, linked or not.

## Crafting

- **Wire:** 1 redstone dust directly above 1 copper ingot makes 4 wires.
- **Switch block:** copper ingots in the corners, redstone dust on the edges, a gold ingot in the
  centre:

  ```
  C R C
  R G R
  C R C
  ```

Both recipes show up in the recipe book's TS tab (from ts-common). They use the recipe type
`ts:crafting_shaped`. Advancements in the TS advancement tab unlock them:

- **Wired Up** (`ts:wire`, under `ts:root`): get a copper ingot and redstone dust. Unlocks the
  wire recipe.
- **Flip the Switch** (`ts:switch_block`, under Wired Up): get a wire. Unlocks the switch
  block recipe.

Each gives 10 experience. In creative mode, both items
are also in the Redstone Blocks tab and the mod's own "TS Blocks" tab.

## Building and running

You need Java 25. Gradle is fetched by the wrapper.

The mod depends on ts-common (`ts_common`, version 1.0.0-26.3 or later). The build takes it from the shared
Maven folder `../mvn-repo`, so publish ts-common there first: run `./gradlew publish` in `../mc-ts-common`.
The folder is `mvn_repo` in `gradle.properties`. To use another one on your machine only, set `mvn_repo`
in `local.properties` (not in git), which overrides any key in `gradle.properties`.
The version used is `ts_mc_common_version` in `gradle.properties`.

| Command | What it does |
| --- | --- |
| `./gradlew build` | Builds the mod jar into `build/libs/`. |
| `./gradlew runClient` | Starts Minecraft with the mod loaded. |
| `./gradlew runServer` | Starts a dedicated server with the mod loaded. |
| `./gradlew runGameTestServer` | Runs the in-game tests headlessly, then exits. |
| `./gradlew runData` | Runs the data generators. |

## Project layout

- `src/main/java/ts/mc/blocks/`
  - `TsBlocks.java`: mod entry point and creative tab.
  - `TsContent.java`: registers the `ts` blocks and items.
  - `TsBlocksClient.java`: client-only setup (the wire's colour by power).
  - `block/SwitchBlock.java`, `block/WireBlock.java`: the two blocks.
  - `test/`: in-game tests, registered only in dev and game test runs.
- `src/main/resources/assets/ts/`: blockstates, models, textures and names for the `ts` content.
- `src/main/resources/data/`: recipes, the advancements that unlock them, loot tables, the pickaxe tag, and
  an empty structure the tests use.
- `src/main/resources/ts_blocks.png`: the icon in the mod list.
- `src/main/templates/META-INF/neoforge.mods.toml`: mod metadata, filled in from `gradle.properties`.
- `tools/gen_mod_icon.py`: builds the mod-list icon (see the design doc).

## License

All Rights Reserved (set by `mod_license` in `gradle.properties`). The build files come from the
NeoForge MDK, which is covered by `TEMPLATE_LICENSE.txt`.

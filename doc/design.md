# TS Blocks: design

This document describes how the TS Blocks mod works and why it is built the way it is. It is for
anyone changing the code. For what the mod does from a player's point of view, see the
[README](../README.md).

- **Platform:** Minecraft 26.3, NeoForge 26.3.0.100, Java 25, built with ModDevGradle.
- **Dependencies:** ts-common (`ts_common`), the shared TS library mod. It is a required dependency in
  `neoforge.mods.toml` and comes from the shared Maven folder `mvn_repo` (`../mvn-repo` by default; a
  git-ignored `local.properties` can override it, or any other key in `gradle.properties`).
  Both recipes use its recipe type `ts:crafting_shaped`, so they show in the recipe book's TS tab.
  ts-common has no shapeless TS type, so the wire recipe is shaped (redstone above copper).
  The advancements that unlock the recipes are in its TS advancement tab: `ts:wire` (parent
  `ts:root`, needs a copper ingot and redstone) unlocks the recipe `ts:wire`, and `ts:switch_block`
  (parent `ts:wire`, needs a wire) unlocks the recipe `ts:switch_block`. Like the content, they are in
  the `ts` namespace (advancement and recipe ids don't clash, as they are different registries). Each
  gives 10 experience.
- **Mod id:** `ts_blocks`. All game content is registered in the `ts` namespace instead
  (`ts:switch_block`, `ts:wire`), as requested. The two are kept apart on purpose; see
  [Namespaces](#namespaces).

## 1. Overview

The mod adds two redstone blocks:

| Block | Purpose |
| --- | --- |
| `ts:switch_block` | A switch set only by buttons and levers mounted on it. Touching switch blocks form a cluster in which only one can be active. Outputs a redstone signal from five faces. |
| `ts:wire` | A redstone-like wire with at most two links (lines and corners, never junctions). It carries its signal without loss across any length. |

Both blocks are server-side logic built on vanilla's redstone API (`getSignal`, `neighborChanged`,
neighbour updates). Neither has a block entity: all state lives in block state properties.

## 2. Code layout

| File | Responsibility |
| --- | --- |
| `TsBlocks.java` | Mod entry point. Registers content, the "TS Blocks" creative tab (`ts_blocks:main`), Redstone Blocks tab entries, and the game tests. |
| `TsContent.java` | Registers the `ts` blocks and their items, with block properties. |
| `TsBlocksClient.java` | Client only: the wire's colour by power (a `BlockTintSource`). |
| `block/SwitchBlock.java` | Switch block logic: inputs, clusters, output. |
| `block/WireBlock.java` | Wire logic: link choice, modes, network power, output. |
| `test/*Tests.java` | Game tests; see [Testing](#6-testing). |

Resources are under `src/main/resources`: `assets/ts/` (blockstates, models, textures, names) and
`data/` (recipes, the advancements that unlock them, loot tables, the pickaxe tag, the test structure).

The mod-list icon, `src/main/resources/ts_blocks.png` (`iconFile` in `neoforge.mods.toml`, with
`iconBlur=false`), is built by `tools/gen_mod_icon.py`, the same way Floating Base builds its icon. It puts
the switch block's front face (`switch_block_front.png`), scaled up 3 times, on a 48 × 48 canvas, adds
ts-common's TS icon at its own size as a badge in the top-right corner, and scales the result up 5 times
to 240 × 240. It reads the TS icon from ts-common's sources next to this project (`../mc-ts-common`), so
run `python tools/gen_mod_icon.py` again after either texture changes.

## 3. Switch block

### 3.1 State

| Property | Values | Meaning |
| --- | --- | --- |
| `facing` | 6 directions | The front face. Set to face the player on placement. |
| `active` | bool | Whether the switch is on. Drives the output, light level (9) and model. |
| `lever` | bool | Whether an attached lever was on at the last update. Used for edge detection. |
| `pressed` | bool | Whether an attached button was pressed at the last update. Used for edge detection. |

Block properties: strength 1.5, metal sound, mineable with a pickaxe, and **not a redstone
conductor**. That last point matters: a button strongly powers the block it is mounted on, and if the
switch were a conductor, every button press would leak a pulse into its neighbours.

### 3.2 Inputs

Only buttons and levers *attached to* the switch count. On every `neighborChanged`, the block looks at
its six neighbours and keeps those that are a `ButtonBlock` or `LeverBlock` whose support face is this
block (from the attachment's `face` and `facing`). All other redstone is ignored.

It then compares with the stored `lever` and `pressed` values to find edges:

- **Lever edge** (any attached lever on, compared with before): a lever change triggers a cluster
  update.
- **Button rising edge** (a press, not the release): toggles the switch, unless levers decide the
  cluster (see below).

The new `lever` and `pressed` values are written to the state first, because the cluster logic reads
them back from the world.

### 3.3 Clusters and lever priority

A cluster is the set of switch blocks connected face to face, found by a breadth-first search capped
at 4,096 blocks. The rule is that at most one block in a cluster is active:

1. **Levers win.** If any block in the cluster has `lever=true`, the active block is the lever-on block
   with the largest x, then the largest z, then the largest y (`LEVER_PRIORITY`). Every other block
   is turned off. Buttons are ignored while this applies.
2. **Otherwise buttons decide.** A press toggles the pressed block. If that turns it on, the rest of
   the cluster is turned off.
3. When the last lever in a cluster turns off, its block turns off, and the whole cluster is then off.

The rule is re-applied (`resolveCluster`) when a block is placed, since placing one can merge two
clusters, and when one is removed (`affectNeighborsAfterRemoval`), since removing one can split a
cluster or remove the winning lever block. When no lever decides, a merge keeps the first active block
found and turns the rest off.

### 3.4 Output

`getSignal` returns 15 when active, except towards the front. Vanilla passes `getSignal` a direction
pointing from the receiving block to the emitter, so the front neighbour queries with
`facing.getOpposite()`. `shouldRedstoneWireConnectTo` uses the same rule, so redstone dust and
`ts:wire` do not link to the front.

## 4. Wire

### 4.1 State

| Property | Values | Meaning |
| --- | --- | --- |
| `north`, `east`, `south`, `west` | `none`, `side`, `up` | The wire's real links (at most two). `up` means it climbs the side of the next block to a wire on top. |
| `power` | 0–15 | Signal strength, shared by the whole network. |
| `turning` | bool | Mode. `false` is straight (default), `true` is turning. Toggled by right-click. |
| `axis` | `x`, `z` | The straight wire's direction. Set once, from the placing player's horizontal facing (`getStateForPlacement`); default `z`. Kept, unused, in turning mode. Rotating a structure 90° swaps it. |

Unlike vanilla dust, the side properties store only real links, never the visual line of a straight
wire. Each wire therefore knows exactly how many links it has, which the two-link limit needs. Where
the wire *points* is derived (`pointsTo`): in straight mode, both sides along its axis, linked or
not; in turning mode, its links.

Block properties: no collision, breaks instantly, pops off when pushed by a piston, and needs a sturdy
top face (or a hopper) beneath it, like dust.

### 4.2 Link candidates

For each horizontal direction there is at most one candidate (`candidate`), checked in this order:

1. a wire on the same level;
2. a redstone component that dust would connect to (`shouldRedstoneWireConnectTo`), except vanilla
   dust;
3. a wire on top of the next block, if the block above this wire is not a conductor (stored as `up`
   when the next block's facing side is sturdy, so the climbing segment is drawn);
4. a wire one block down, if the next block is not a conductor.

Steps 3 and 4 copy vanilla dust's rules for stepping up and down.

### 4.3 Choosing links

`computeLinks` tries every set of directions the mode allows:

- **Straight:** any links on the two sides along its `axis`, and nothing else. A straight wire never
  links sideways, so its neighbours cannot change its direction.
- **Turning:** no links, any single link, or any corner (north–east, east–south, south–west,
  west–north).

A direction is only usable if its candidate *accepts* the link (`accepts`):

- other blocks always do;
- a wire does if it already links back, or if adding this link to its existing wire-to-wire links
  still fits its own mode (for a straight wire, if the link is along its axis). It may drop links to
  other blocks for a wire, but never another wire link.

In straight mode the two allowed sides never conflict, so the ranking below only matters for turning
wires (which corner to take) and for keeping links stable.

The usable sets are ranked by these criteria, most important first (`score`):

1. existing wire links kept (keeps established lines stable and prevents flip-flopping);
2. wire links (wires take priority over other blocks);
3. links to wires that already link back (so a link offered by a neighbour gets returned);
4. existing links to other blocks kept;
5. links in total;
6. north, east, south, west order, as the final tie-break. Every set has a unique value here, so there
   are never exact ties.

Links are only consistent between two wires when both point at each other. A wire can briefly hold a
one-sided link, but every state change notifies the neighbourhood, and the other side then either
returns the link or the first wire drops it on its next update. The rules above make that converge:
a wire only offers a link the other side has room for in its mode.

### 4.4 Modes and right-click

Right-click (`useWithoutItem`, needs build permission) flips `turning`, then relinks straight away
with the same ranking. `axis` does not change, so straightening a corner returns the wire to the
direction it was placed in: it keeps the link along its axis and drops the other. The dropped
neighbour notices on its next update.

The axis comes from the player's facing rather than from the neighbours, so a straight wire's
direction is fixed when it is placed and nothing around it can turn it. Turning wires still pick their
corner automatically.

### 4.5 Power: networks without loss

The wire does not lose strength with distance. Copying dust's "neighbour's power minus 1" rule
without the minus 1 would latch: two linked wires would keep each other powered after the source was
removed. So power is computed per **network** instead of per wire (`updateNetworkPower`):

1. Find the network: all wires reachable through mutual links (BFS, capped at 4,096 wires).
2. Its input is the strongest signal any member receives from a neighbouring *non-wire* block
   (`externalInput`). This reads each of a member's six neighbours with `level.getSignal`, skipping
   vanilla dust.
3. Set every member's `power` to that input, and notify the neighbourhood of each wire that changed.

While doing step 2, the block sets a `shouldSignal` flag to false, making every `ts:wire` report no
signal. This stops the network's own output from coming back as input, directly or through a block it
powers. Vanilla dust uses the same trick.

**When the network is recomputed (`refresh`):**

- **Placement, and changes from non-wire neighbours:** always.
- **Updates caused by another wire:** only if this wire's links changed. A wire never takes input from
  another wire, so a neighbour's power change cannot change this network's input. Skipping these keeps
  a long network from being recomputed once per member.

Removing a wire notifies its neighbours. Their links to it become invalid, so they relink and
recompute the remaining network or networks.

### 4.6 Output

- **Block below:** always powered by the wire's power.
- **Sides:** a side gets power only if the wire points that way (`pointsTo`). A straight wire powers
  both ends of its axis, even with no link there, so it can drive a lamp or piston straight ahead.
- **Block above:** never powered.
- **Strong power:** `getDirectSignal` matches `getSignal`, like dust, so a block the wire points into
  is powered and passes it on to components next to it.
- **Vanilla dust:** gets 0, and `shouldRedstoneWireConnectTo` returns false, so dust never links to
  the wire either.

### 4.7 Rendering

The model is a multipart blockstate made of a thin 2×1-pixel cable:

- **Centre:** `wire_center`, or a larger 4×4 knot (`wire_center_turn`) in turning mode, so the two
  modes can be told apart even with no links.
- **Sides:** a `wire_side` segment, rotated by direction. A straight wire always draws the two
  segments along its `axis`; a turning wire draws one per link.
- **Climbs:** `wire_up` on `up` sides.

Faces use `tintindex 0`. `TsBlocksClient` registers a `BlockTintSource` that maps `power` to vanilla's
dust colours (`RedstoneWireBlock.getColorForPower`). The block texture is near-white so the tint shows
true.

## 5. Decisions and trade-offs

### Namespaces

Content uses the `ts` namespace while the mod id stays `ts_blocks`. This was chosen over renaming the
mod id to `ts`. Content registers through `DeferredRegister`s created with `"ts"` in `TsContent`, and
its assets and data, advancements included, live under `assets/ts` and `data/ts`. The mod's own things
(creative tab and its language entry, test structure) stay under `ts_blocks`.

### No interaction with vanilla redstone dust

The wire neither links to dust nor gives it a signal, and it ignores dust as an input. If they fed
each other directly, dust would read the wire at full strength and the wire would read the dust back,
so the signal could get stuck on. Signals can still cross between them through a repeater or a block.
A loop that runs wire → block → dust → block → wire can still hold itself on, as the
`shouldSignal` trick only covers `ts:wire`. That case is rare and left as is.

### Signal strength stays within 0–15

An earlier version had the switch send 100 into the wire. It was reverted at the user's request.
Vanilla blocks assume a maximum of 15, and redstone dust would crash on a higher value, so anything
above 15 could only ever exist inside `ts:wire`.

### Switch input sources

The switch originally reacted to any redstone, which caused feedback through adjacent dust. It now
reacts only to attached buttons and levers, which removed the feedback problem. Earlier
workarounds, such as not outputting into dust, were dropped.

### Limits

Cluster and network searches stop at 4,096 blocks. Beyond that, blocks outside the searched part are
not updated. This is a safety cap, not a gameplay rule.

## 6. Testing

Behaviour is covered by NeoForge game tests, which run in a headless server:

```
./gradlew runGameTestServer
```

They register only in dev and game test runs (`GameTestHooks.isGametestEnabled()`), so they never
ship in a normal game. Each test builds its setup inside an empty 8×4×8 structure
(`data/tsblocks/structure/empty_8x4x8.nbt`) and checks block states tick by tick.

| Class | Covers |
| --- | --- |
| `SwitchBlockTests` | Other redstone ignored; button toggles; lever holds; one active per cluster; output on all faces but the front; lever priority by x, then z, then y; removal hands over to the next lever block. |
| `WireTests` | Full strength along a line and dark when removed; a closed loop turns off; no T junctions; right-click straight/turning modes, returning to the placed axis; wire beats a switch block for a turning wire's link; stepping up a block; driving a lamp from a switch; placement follows the player's facing; a straight wire links nothing beside it and powers the block at its open end. |
| `RecipeTests` | Both recipes load, craft the right item and count, and are in the TS recipe book tab. The wire recipe only works with redstone above copper. The two advancements have the right parents, are shown, and unlock the right recipes. |

Key tests have been checked against deliberately broken code, to make sure they fail when they
should: the two-link limit, the button behaviour, and wire-over-block priority.

Not covered by tests: rendering (models, textures, tint), which needs the game client
(`./gradlew runClient`).

## 7. Possible future work

- A test for very long wire networks, near the 4,096 cap.
- A sound or particles on right-clicking a wire to change mode.
- Data generators for models and recipes, instead of hand-written JSON.

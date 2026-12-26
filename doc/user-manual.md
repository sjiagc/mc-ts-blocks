# TS Blocks: user manual

TS Blocks adds two redstone blocks to Minecraft:

- the **Switch Block**, a switch you control with buttons and levers, where only one switch in a
  group can be on at a time;
- **Wire**, a redstone cable that runs in clean lines and corners and carries its signal any distance
  without getting weaker.

## Contents

1. [Installing](#1-installing)
2. [Getting the items](#2-getting-the-items)
3. [Switch Block](#3-switch-block)
4. [Wire](#4-wire)
5. [Using them together](#5-using-them-together)
6. [Troubleshooting](#6-troubleshooting)
7. [Quick reference](#7-quick-reference)

## 1. Installing

1. Install **NeoForge 26.3.0.100** or later for **Minecraft 26.3**.
2. Put the TS Blocks jar file (`ts-mc-blocks-1.0.0-26.3.jar`) and the ts-common jar file
   (`ts-mc-common-1.0.0-26.3.jar` or later) into your Minecraft `mods` folder. TS Blocks does not load without ts-common.
3. Start the game with the NeoForge profile. "TS Blocks" appears in the Mods list.

On a server, install both jars on the server and on every player's game.

## 2. Getting the items

### Crafting

**Wire:** 1 redstone dust directly above 1 copper ingot makes **4 wires**. The pair can go in any
column of the grid, but the redstone must be on top.

```
R
C
```

**Switch Block:** in a crafting table, place copper ingots (C), redstone dust (R) and a gold ingot
(G) like this. It makes **1 switch block**.

```
C R C
R G R
C R C
```

Both recipes are in your recipe book's **TS** tab (the gold "TS" icon), and in its search tab. You
learn them through advancements in the **TS** advancement tab:

1. **Wired Up:** have a copper ingot and redstone dust in your inventory. You learn the Wire recipe.
2. **Flip the Switch:** have a wire in your inventory. You learn the Switch Block recipe.

Each advancement also gives 10 experience.

### Creative mode

Both items are in the **Redstone Blocks** tab and in the mod's own **TS Blocks** tab. You can also use
commands:

```
/give @s ts:switch_block 16
/give @s ts:wire 64
```

## 3. Switch Block

A silver block that is either **on** or **off**. When it is on, it glows and sends out a redstone
signal.

### 3.1 Placing it

When you place a switch block, its **front** faces you. You can recognise the front by its red square
frame. The other five sides have a red slot.

- **On:** the frame and slots light up bright red, and the block gives off a little light.
- **Off:** they are dark red.

You need a pickaxe to break it quickly. It drops itself.

### 3.2 Turning it on and off

Only **buttons and levers mounted on the switch block itself** control it. You can mount them on any
face, including the front (the middle of the front frame is left plain for this).

| Mounted on the switch | What it does |
| --- | --- |
| **Button** | Each press flips the switch: off to on, or on to off. |
| **Lever** | Lever on turns the switch on. Lever off turns it off. |

Other redstone is ignored on purpose: a redstone block, powered dust or a button on a nearby block
does **not** change the switch. This keeps switches from triggering each other.

### 3.3 Its signal

An on switch powers the things around it, such as lamps, doors, pistons, repeaters, redstone dust and
Wire, at full strength (15), from **every side except the front**. The front never sends a signal, so
you can put things in front of it that should stay unpowered.

### 3.4 Groups: one switch on at a time

Switch blocks that touch each other side by side form a **group**. Only one switch in a group can be
on at a time, like the station buttons on an old radio.

- Turning one switch on turns all the others in its group off.
- Switches that only touch diagonally are not in the same group.
- Placing a switch that joins two groups makes them one group. If both groups had a switch on, only
  one stays on.

**Example: a three-way selector.** Place three switch blocks in a row, with a button on each and a
lamp behind each. Press any button and only that lamp lights. Press another and the light moves
there.

### 3.5 When levers disagree

In a group, **levers always beat buttons**. While any lever in the group is on:

- buttons in that group do nothing;
- if several levers are on, the switch that stays on is the one furthest **east** (largest x). If
  there's a tie, the one furthest **south** (largest z) wins, then the **highest** one (largest y).

Press **F3** to see block coordinates. The "Targeted Block" line shows the x, y and z of the block
you're looking at.

When you turn off the winning lever, or break its switch, the next lever-on switch in that order takes
over. When every lever in the group is off, all switches in the group are off, and buttons work
again.

## 4. Wire

A thin cable that carries redstone signals. It looks like a raised wire on the ground, dark red when
off and bright red when powered.

### 4.1 Placing it

Place it on top of a solid block, like redstone dust. It breaks instantly, drops itself, and pops off
if its supporting block is removed or a piston pushes it.

**A new wire runs the way you are facing.** Face north or south to lay a north–south wire, east or
west for an east–west one. The wire keeps that direction: nothing placed next to it later turns it.
To lay a line, face along it while you place each wire.

### 4.2 How it connects

Each wire connects to **at most two** neighbours, so Wire forms lines and corners, but never T or +
junctions. A wire placed beside the middle of a line stays separate.

Wire connects to:

- other Wire next to it, or one block up or down (it climbs the side of a block, like dust);
- redstone components such as Switch Blocks, levers, repeaters and redstone blocks.

A **straight** wire only connects at its two ends, the way it runs. Wires and components beside it
stay separate, even a wire pointing right at it.

**Other wires come first.** If a turning wire is connected to, say, a switch block and you place
another wire beside it where it can't keep both, it drops the switch and connects to the new wire. A
wire never drops a connection to another wire because something new was placed.

Wire does **not** connect to vanilla **redstone dust**. To pass a signal between them, put a repeater
or a solid block in between.

### 4.3 Straight and turning modes

Every wire has a mode:

| Mode | Connections allowed | How to spot it |
| --- | --- | --- |
| **Straight** (default) | Its two ends, along the direction you placed it: north–south or east–west. | Small knot in the middle, and a line along its direction. |
| **Turning** | A corner: two sides next to each other, such as north and east. Picked automatically from its neighbours. | Bigger knot in the middle. |

**Right-click a wire** to switch its mode. It reconnects straight away.

- Right-clicking with Wire in your hand also switches the mode. To place a new wire instead, **sneak**
  (hold Shift) while clicking.
- When you straighten a corner, the wire goes back to the direction you placed it in. It keeps the
  connection on that line and drops the other.

**Example: an L-shaped run.** Lay a straight line, then a second line going off at a right angle from
its end. The wire where they meet is straight, so it won't join them. Right-click it to make it a
turning wire, and the two lines connect.

A straight wire always points both ways along its direction, connected or not, and powers whatever is
at its ends. A turning wire only points where it's connected.

### 4.4 Its signal

- **No loss:** a connected run of Wire carries the full strength of its input over any length. It
  doesn't fade after 15 blocks like dust.
- **Strength:** the whole run takes the strongest input any part of it receives, from 0 to 15.
- **Turning off:** when you remove the input, the whole run turns off at once, even if it forms a
  closed loop.
- **What it powers:** the block underneath it and the things it points into, such as lamps, pistons,
  or a block with a repeater on the other side.

The brighter the red, the stronger the signal.

## 5. Using them together

Switch Blocks and Wire are made to work together:

- Lay Wire from any side of a switch block except the front. It carries the switch's signal to
  wherever you need it, with no repeaters needed along the way.
- Use a group of switches as a selector, and run one Wire from each switch to the machine it
  controls. Only one machine runs at a time.
- Use levers on a group when you want a fixed order of importance (by coordinates) instead of "last
  pressed wins".

## 6. Troubleshooting

| Problem | Why it happens and what to do |
| --- | --- |
| The switch doesn't react to redstone. | By design, only buttons and levers mounted on it work. Mount a button or lever on the switch. |
| A button on the switch does nothing. | A lever is on somewhere in the same group, and levers beat buttons. Turn all levers in the group off. |
| A switch turned off when I used another one. | They touch, so they're in the same group. Leave a gap, or a non-switch block, between switches that should be independent. |
| Nothing is powered in front of the switch. | The front never outputs. Use one of the other five sides. |
| A wire won't connect to its neighbour. | A straight wire only connects at its two ends, along the way it was placed. Either the neighbour is beside it, one of them already has two connections, or it doesn't fit the neighbour's mode. For a corner, right-click the wire to make it turning. |
| A wire runs the wrong way. | It runs the way you faced when you placed it. Break it and place it again facing along the line. |
| A turning wire dropped its connection to a block. | Another wire was placed where both couldn't fit, and wires come first. |
| A wire won't connect to redstone dust. | That's intended. Use a repeater or a solid block between them. |
| Right-clicking a wire changes its mode instead of placing one. | Sneak while clicking to place a wire. |
| A wire stays on after I removed the power. | This can happen only if the signal loops from Wire through a block into redstone dust and back through a block into the Wire. Break the loop. |

## 7. Quick reference

| | Switch Block | Wire |
| --- | --- | --- |
| **Recipe** | Copper corners, redstone edges, gold centre: 1 block | 1 redstone above 1 copper: 4 wires |
| **Controlled by** | Buttons (toggle) and levers (hold) mounted on it | Any redstone signal next to it |
| **Signal out** | 15 from every side but the front | Same as its input, 0–15, no loss |
| **Special rules** | One on per group; levers beat buttons; ties go to largest x, then z, then y | Straight wire runs the way you face when placing it; at most 2 connections; wires first; right-click for straight or turning mode |
| **Doesn't work with** | Redstone from anything else | Vanilla redstone dust |

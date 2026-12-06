# Birowo Client

A Fabric client for Minecraft 1.21.11, built as a feature-driven shell: the framework, the
interface, the configuration and the command line are in place, and every feature is written
against them.

## Layout

The sources are split into three layers, and the split is the rule the whole project follows.

```
com.birowo.client
├── BirowoClient.java      the entry point; it wires everything together and owns nothing else
│
├── core/                  pure Java, no Minecraft on the classpath
│   ├── command/           the commands of the client and the manager that dispatches them
│   ├── config/            the configuration file and the typed settings it stores
│   ├── event/             the event bus and the events that travel on it
│   ├── feature/           the Feature base class, its categories and the registry
│   ├── gui/               the state of the interface: theme, panels, layout, animations
│   ├── keybind/           the contract for a key binding; the game-backed one is in platform
│   └── util/              small, tested pieces of arithmetic
│
├── features/              the features themselves, one package per group
│   ├── combat/            TriggerBot, AimAssist, anchor/crystal/mace tools, JumpReset
│   ├── movement/          AutoSprint, FreeCam
│   ├── render/            ESP, debug overlays and local chunk experiments
│   └── misc/              AutoTool, Anti-Vanish, RelogMeta, SwingSpeed
│
└── platform/              everything that touches Minecraft
    ├── command/           the commands, wired into the Brigadier client command tree
    ├── keybind/           key bindings backed by the key bindings of the game
    ├── combat/            the movement assists used by combat features
    ├── mixin/             the mixins that reach into the game
    ├── render/            the render passes and the primitives that draw in the world
    ├── rotation/          the rotation the server is told about
    ├── screen/            the screens of the client, the interface among them
    └── world/             reading the world
```

A class in `core` never imports a Minecraft class. It reaches the game through a contract that
the `platform` layer implements, which is what makes the core testable: the tests in
`src/test/java` run without the game, and they cover the arithmetic, the event bus, the
configuration, the registry and the state of the interface.

The features in `features` are the one layer that is written against the game itself: a feature
that draws in the world or that reads the player has to speak to Minecraft. What it shares with
the rest of the client — the layers it draws with, the way it looks at the blocks around it —
comes from the `platform` layer.

## Writing a feature

A feature is a subclass of `Feature`. It declares what it is called, which category it is listed
under, and the settings it has:

```java
package com.birowo.client.features.combat;

import com.birowo.client.core.config.ConfigValues;
import com.birowo.client.core.feature.Feature;
import com.birowo.client.core.feature.FeatureCategory;

public final class ExampleFeature extends Feature {
	private final ConfigValue<Boolean> enabled = setting(ConfigValues.ofBoolean("enabled", true));

	public ExampleFeature() {
		super("example", "Example", "Does something useful.", FeatureCategory.COMBAT);
	}

	@Override
	public void onTick() {
		// runs once per tick, while the feature is enabled
	}
}
```

Registering it is one line in `BirowoClient`:

```java
featureRegistry.register(new ExampleFeature());
```

That is all. A registered feature is ticked by the registry, drawn in the interface under its
category, listed by `.birowo list`, switched with `.birowo toggle example`, and its settings are
written to the configuration file and restored when the client starts again.

## The interface

The interface is opened with the **R** key and is not a feature of its own: it is the window
through which the features are seen. Its fixed sidebar selects Combat, Render, Movement, Misc,
Client, all categories, and feature search. Clicking a category toggles its panel independently,
so multiple categories can be shown at once; the all button shows every category. Panels share a
responsive multi-column layout and can be dragged, collapsed, and scrolled. Panel positions,
collapsed state, and visible categories are saved when changed and restored when the GUI opens.
The reset control restores the default layout with every category visible. Click a feature row
to toggle it, right-click or use its three-dot control to open its settings drawer, and click a
setting to change it. Sliders, toggles, enum choices, text inputs, keybinds, block/player pickers,
and preset colour swatches use the
existing feature settings and keybind systems. Profiles and a generic macro editor are not
provided; AnchorMacro remains in Combat.

The interface uses near-black panels with a cyan accent over the visible world and its subtle
dark/blurred screen background. Panel and setting animations remain frame-time based. Panel
positions are kept in `birowo_gui.json`, apart from feature settings in `birowo.json`. Existing
panel coordinates are restored across openings and compatible older layout versions.

## The features

| Feature      | Category  | What it does                                                  |
| ------------ | --------- | ------------------------------------------------------------- |
| Client HUD   | Client    | shows FPS, coordinates, branded active-module list and toggle notifications |
| Player Radar | Client    | shows nearby players on a circular, configurable radar        |
| TriggerBot   | Combat    | attacks what the player is looking at                        |
| AimAssist    | Combat    | guides aim toward players or end crystals                    |
| AnchorMacro  | Combat    | places, charges and detonates anchors from a separate key    |
| AutoCrystal  | Combat    | places and breaks crystals at the crosshair                  |
| AutoHitCrystal | Combat  | runs an obsidian and crystal placement sequence              |
| AutoMace     | Combat    | selects an enchanted mace for falling attacks and shield stun-slams |
| SafeAnchor   | Combat    | covers dangerous respawn anchors using predicted damage      |
| Backtrack    | Combat    | briefly delays movement updates for a recently attacked target; configurable ESP colour and fill |
| KnockbackDelay | Combat  | delays incoming knockback when a player is under the crosshair |
| W Tap        | Combat    | releases forward movement with configurable chance and timing after player attacks |
| JumpReset    | Combat    | briefly presses jump when damage is received                |
| Criticals    | Combat    | applies the configured critical-hit timing                   |
| AutoSprint   | Movement  | sprints without the sprint key having to be held              |
| FreeCam      | Movement  | lets the camera leave the player                              |
| AutoTool     | Misc      | puts the right tool into the hand before a block is mined     |
| Anti-Vanish  | Misc      | warns about watched players within a configurable block distance when they appear spectator, invisible, or vanished |
| AntiTrap     | Misc      | filters selected trap-bait entities and sign screens         |
| FastEXP      | Misc      | throws experience bottles at a configured interval           |
| NameHider    | Misc      | replaces your name with a custom value; **Replace All** also changes every rendered occurrence |
| CrystalOptimizer | Misc | removes attacked crystals locally when not weakened          |
| RelogMeta    | Misc      | disconnects locally after falling below Y=-5 once above Y=63  |
| SwingSpeed   | Misc      | changes the local hand-swing animation                       |
| BlockESP     | Render    | shows the blocks that are worth looking for                   |
| PlayerESP    | Render    | shows the other players of the server                         |
| Ambiance     | Render    | tints world fog with a configurable colour and intensity      |
| ItemModel    | Render    | adjusts first-person item position, rotation and scale, with a configurable silhouette-only outline |
| Target       | Render    | marks the entity under the crosshair with a Ghost or rotating Square effect |
| Totem Animation | Render | adjusts the speed of the floating totem pop-up animation |
| Tracer       | Render    | draws a line to the target the player is looking at           |
| LightDebug   | Render    | shows block-light levels in nearby loaded chunks              |
| AmethystBypass | Render   | marks amethyst-geode evidence in loaded chunks                  |
| AmethystChunkFinder | Render | spreads amethyst-bud scores across nearby chunks                |
| Chunkfinder | Render | scores amethyst-light and unusual-growth signals and merges nearby suspicious chunks |
| PlayerActivityDebug | Render | summarizes underground farm, block, item-drop and sound activity |
| SpawnerNotifier | Render | marks underground spawners with a red beam and compact mob/location tag |

Every one of them is switched on and off in the interface, listed by `.birowo list` and
switched with `.birowo toggle <name>`. Their settings are written to `birowo.json` and restored
when the client starts again.

The experimental chunk-analysis features above also work in multiplayer. They inspect only
chunks already loaded by the client and do not request chunks or read live world data from
background threads. `PlayerActivityDebug` is limited to the Overworld and keeps a bounded snapshot
cache. Its results are client-side heuristics, not proof of player activity.

`AmethystChunkFinder` exposes
`spread_radius`, `sensitivity`, `numbers` and `auto_adjust`; it draws score labels over marked
chunks. The Client HUD shows FPS, player coordinates, enabled modules and module-toggle notifications.
Its module list uses bold, high-contrast text; settings control the list, position, font size,
logo size, text colour, background opacity, spacing, shadow and entry animation. Client HUD settings also
control the active-module edge glow in the Click GUI and its colour. BlockESP rescans loaded
chunks after the block selection changes, and its tracer follows each block's colour unless a
custom tracer colour is set. The ender chest default is purple. The Player Radar draws player
skin heads on a circular, top-down map with adjustable position, size, range, orientation and
marker colour. Scores are spread to neighbouring chunk coordinates even before those chunks
load, so walking into a newly loaded chunk does not make existing evidence disappear while its
own scan is pending.
`AmethystBypass` exposes **Bypass** and **Light** scan modes and an optional tracer.
`Chunkfinder` exposes per-signal toggles for amethyst, kelp, bamboo, berries, vines and dripstone,
plus `sensitivity`, `scan_speed`, `smart_mode`, `merge_radius`, `render_y`, `fill_opacity`,
`outline`, `outline_opacity`, `centroid_marker`, `tracer` and a temporary HUD notification (`toast`).
Sensitivity sets the weighted-score threshold in steps of five. It uses block-light
updates already received by the client to look for light-level-5 cells near amethyst, and checks
loaded chunks for tall or mature growth patterns. Signal scores are capped to prevent one pattern
from flooding the results. Nearby flagged chunks can be merged into a smaller number of zones.
It does not request chunks or inspect unloaded server data.
`PlayerActivityDebug` only runs in the Overworld and uses `usage` to trade scan coverage for lower
CPU/memory use. It combines underground block/farm changes, new item drops and positional sounds,
then shows at most three ranked activity chunks after suppressing weak scores. It ignores common
non-mechanical sounds such as chest openings, colors markers by activity score, and labels them as
recent activity rather than confirmed suspicious chunks. Sound observations come from positional
sounds normally delivered to the client. The results are local heuristics, not proof of player presence.
Both features operate on full chunks already loaded by the normal client connection; they do not
request chunks or bypass server-side restrictions, and findings are limited by the server's view
distance and data visibility.
`SpawnerNotifier` scans only loaded chunks for underground spawner block entities, identifies the
configured mob type when that data is available, and draws a red beam from the spawner up to the
sky. Its compact tag displays the mob name, coordinates and distance. Its optional `tracer` draws a
line from the camera, and `notification` controls the detection message. Like the other chunk tools,
it cannot detect chunks the server has not sent to the client.

Right-click a feature to open its settings. The **Keybind** row at the bottom starts key capture;
press a keyboard key or mouse button to bind it, **Escape** cancels capture, and **Backspace**
clears the binding. The same bindings can also be changed in Minecraft's **Options → Controls**
under **Birowo Keys**. Feature bindings are unassigned by default except FreeCam (**V**); the
Click GUI stays on **R**.

KnockbackDelay uses `chance`, `air_delay`, `ground_delay` and `water_check`. Both delay settings
accept values from 0 to 5000 ms (up to five seconds). It only begins on a
self-velocity packet when a living player is within six blocks under the crosshair and the chance
roll succeeds. Air delay is used before three consecutive grounded ticks; ground delay is used
afterward. When activated, the velocity packet and following incoming Play packets are held and
replayed in order after the selected delay. The bounded queue is released immediately if it fills,
the connection changes, or the player enters fluid while `water_check` is enabled.

The module list is headed by **BIROWO CLIENT** and animates rows in and out with a short slide,
fade and scale. Bind **Move the Birowo HUD** under **Options → Controls** to open the HUD layout
editor. Its target list lets you move each Client HUD element (logo, module list, status, and
notifications) independently, as well as other HUD overlays such as Player Radar. Movement eases
smoothly and positions are saved in the client configuration. Category panels have a capped width
so long feature names do not make the interface oversized; labels are trimmed when necessary. The
settings panel can be dragged by its header, and its position is saved with the other interface
panels.

The TriggerBot uses the attack of the game itself, which is a private method of the client and
is reached through a mixin. That way the cooldown of the attack, the charge a weapon needs and
the way a sweep is made are the ones of the game, and the server sees an attack that is no
different from any other. The attack waits for the weapon to be charged: the setting `charge`
says how much of the charge is needed before the attack is made, a hundred being a weapon that
is fully charged and therefore one that deals its full damage.

WTap is listed under Combat. After a qualifying player attack, it briefly releases forward input
while the player is sprinting and physically holding W. `chance` controls how often a tap is
scheduled; `reaction_min` and `reaction_max` set its delay, and `hold_min` and `hold_max` set how
long forward input is released. It does not delay the attack or alter server-side knockback.

Target marks the entity under the crosshair. `mode` selects the orbiting Ghost or rotating
billboard Square effect; `colour`, `line_width`, `animation_speed`, and `through_walls` configure
its appearance. The marker smoothly follows the target and fades in and out on acquisition.
Totem Animation's `speed` setting advances the floating totem timer by that many extra ticks for
each renderer tick, making the pop-up animation progress faster; zero leaves vanilla timing.

JumpReset watches for a new damage indication on the local player and briefly supplies a jump
input. `jump_window_ms` controls the duration, and `ground_only` prevents triggering while
airborne. The server still determines the resulting movement and knockback.

SwingSpeed changes only the local hand-swing animation. `duration` is measured in ticks; values
below one are clamped to one to keep the animation valid. `smooth_mining` prevents repeated local
animation restarts while the client is actively breaking a block. Neither setting changes attack
timing or sends additional packets.

RelogMeta disconnects the local client with the reason `relog` after the player has been at or
above Y=63 and then falls below Y=-5. It does not reconnect automatically.

Click Anti-Vanish's player list setting to open the server player picker. Search by name, click
players to select or deselect them, then choose **Save** to apply the list; **Clear** removes the
current selections and **Escape** cancels without saving. Previously saved names stay in the list
even when those players are offline. The `max_distance` slider ranges from **Off** to 256 blocks
(64 by default); **Off** removes the distance limit. Spectators are detected from loaded player
entities or their server player-list game mode; invisibility is detected on loaded entities. Each
newly detected player gets a queued alert: their skin head, including the outer hat layer, spirals
from the top of the screen to the bottom with the Elder Guardian curse sound, followed by a red
“<name> WATCHING YOU” message, then the yellow
“Goodluck Birowo User” sign-off. Alert phases never overlap, and simultaneous detections play
one at a time. Alert text is shown at up to three times its previous size, with screen-width
clamping. The tracker remains visible over the alert dimming, shows **WATCHING YOU** while
detected, changes to **GONE** after three seconds without a detection, and keeps gone entries for
about fifteen seconds. The `detect_spectators` and `detect_invisible` settings control those checks.
This cannot detect players or state that the server never sends to the client.

The Tracer can be drawn in two ways. On the screen it starts in the middle of the screen, at the
crosshair, and ends at the target; the line is always the same width and is never hidden by what
is in front of it. In the world it starts at the eye of the player and ends at the middle of the
target; it is a part of the world, so it grows thinner as it goes further away and it can be
hidden by what stands in front of it. The place of the target on the screen is the one the game
itself computes, with the very matrix it draws the world with.

### The players

The PlayerESP marks every other player with a box, which may be filled, so that a player who is
behind a wall is still to be seen. A line may be drawn to a player as well; it points at the head
of the player, which is the part worth aiming at, and the setting `tracer_target` says whether it
points at the head, at the middle of the body or at the feet.

A player who is behind the camera has no place on the screen, so the line to such a player is
drawn to the edge of the screen in the direction the player lies in. The line is therefore never
lost: it always says where the player is.

### The free camera

The camera can be let go of the player with the **V** key, and put back with the same key. While it
is free it can be anywhere and it can look anywhere: the mouse turns it and the keys of the
movement move it, the space bar lifts it and the sneak key lowers it. The setting `speed` says how
fast it travels, and the **wheel of the mouse** changes it while the camera is free; the wheel
belongs to the camera then, and the game does not hear of it.

The camera travels with the time that has passed since the last frame, so that it covers the same
distance whether the game runs at sixty frames a second or at two hundred. Holding the sprint key
makes it travel twice as fast.

While the camera is free the game is looked at the way it always was: the view does not bob and
the field of view does not change with the speed. Both are put back the way they were when the
camera is returned to the player.

The player is left alone while the camera is free. It keeps its place and its direction, the keys
of the movement are thrown away before they reach it, and the movement packets carry the same
position and the same rotation as they did before — the server sees a player that stands still and
does not even look around. A player that was sneaking keeps sneaking, so that it does not fall off
a ledge while the camera is somewhere else; the setting `stay_sneaking` says whether it does.

The camera is not written to the configuration file, so it is never free by accident when the game
is opened.

### Choosing the blocks

The BlockESP does not look for a fixed group of blocks: the blocks are chosen by the player.
The setting `blocks` opens a picker of its own, in which every block of the game can be found
and chosen:

- the field at the top searches by the name of the block and by its identifier, so that
  `diamond` finds both the diamond ore and the diamond block;
- the groups at the bottom fill the list with the ores, with everything that is worth carrying
  away or with the blocks that are rare;
- the button `Looked at` adds the block the player is looking at, which is the quickest way to
  build a list;
- a block that is chosen is marked with a bar of its own colour and with the colour itself, and a
  block that is clicked again is taken away;
- the button `Reset` puts the list of blocks that are worth looking for back.

Every block has a colour of its own, so that the blocks of one list can be told apart at a
glance. A chest is orange, a diamond ore is the colour of a diamond, and the shulker boxes
keep the colours they are named after. Clicking a block with the **right** button opens the way
that block is shown: a bar for the hue, a bar for the saturation, a bar for the brightness and
the sixteen colours of the dyes of the game.

That screen holds more than the colour. The block may be drawn by its edges, by its faces, by both
or as a filled box, and a line may be drawn from the middle of the screen to it, in a colour of its
own. Every block may be shown in its own way; a block that is not given one follows the setting
`shape` and the setting `tracer` of the feature.

The BlockESP draws every block in the colour it was given. Blocks of the same kind that touch each
other are drawn as one shape: the edges and the faces that are hidden inside the group are left
out, so that a vein of ore looks like one lump instead of a heap of boxes. A line is drawn to the
middle of such a group rather than to every block of it, so that a whole vein does not fill the
screen with lines.
The tracer points to the group's average position, like Meteor's BlockESP. Its default colour is
Meteor's turquoise (`#00FFC8`, alpha 125); a per-block tracer colour overrides it.

A block that lies behind the player does not vanish when the player looks away from it. What is
behind the camera cannot be drawn, because the game cuts it away, so such a block is turned about
the camera until it lies in front of it: it is shown where it would be seen from if the player
turned round and looked at it. The turning grows as the block goes further behind, so a block at
the side of the player is still where it is and nothing jumps when the player turns. The blocks
that are behind are drawn a little more weakly, so that they may be told apart from the blocks
that are really in front. The setting `behind_camera` says whether they are shown at all.

The overlay keeps up with the world: when a block is broken or placed, the chunk it lies in is
looked through again, so the block disappears at once and a new one appears at once.

The feature writes in the log how many blocks it is looking for, which is the first thing to look
at when nothing is shown.

The list is kept in the configuration file as the identifiers of the blocks, their colours and the
way they are shown:

```json
[ { "id": "minecraft:chest", "colour": "#F9801D", "shape": "LINES", "tracer": true } ]
```

A list that was written before the blocks had colours of their own is an array of plain
identifiers, and is still read; every block in it is given the colour it has by default.

## The opening animation

When the game opens, the client plays the logo over the title screen: the blue slash burns from
one end to the other, the letter appears out of it, and the name is typed out letter by letter.
The logo holds for a moment and then fades away, leaving the title screen as it was. Pressing
**Escape** skips it.

The same logo is shown when the player joins a server. It is drawn on the HUD rather than as a
screen of its own, so that the player can play while it is on screen: it fades in over the
world, holds for a moment and fades away again.

The animation is split in two, like everything else here. `core/gui/IntroTimeline` and
`core/gui/JoinLogoTimeline` hold the timing and turn a number of seconds into a frame; they are
pure Java and are covered by the tests. `platform/screen/IntroScreen` and
`platform/screen/JoinLogoOverlay` are the stages: they draw the three layers of the logo and ask
the timeline what should be on screen. The layers themselves live in
`assets/birowo/textures/gui/`: `logo_mark.png` for the letter, `logo_slash.png` for the slash and
`logo_word.png` for the name.

## Commands

| Command              | What it does                                  |
| -------------------- | --------------------------------------------- |
| `.birowo`            | lists the commands                            |
| `.birowo list`       | lists every feature and whether it is enabled  |
| `.birowo toggle <f>` | switches a feature on or off                   |

## Building

The build uses the Gradle wrapper and needs a Java 21 toolchain, which the toolchain resolver in
`settings.gradle` provisions on its own.

```bash
./gradlew build      # compiles and runs the tests
./gradlew test       # runs the tests only
./gradlew runClient  # starts the game with the client
```

## Configuration

| File          | What it holds                                        |
| ------------- | ---------------------------------------------------- |
| `birowo.json` | the state and the settings of every feature           |
| `birowo_gui.json` | the positions of the panels of the interface       |

Both files are written to the config directory of the game. A key the current build does not know
about is kept verbatim, so a file written by another version never costs the user their settings,
and a file that cannot be parsed is backed up rather than thrown away.

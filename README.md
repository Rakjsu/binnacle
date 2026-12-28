# Binnacle

**A light map mod for NeoForge 1.21.1: minimap, world map, waypoints and, on servers, land protection.**

[Download](https://github.com/Rakjsu/binnacle/releases/latest) · [Report a bug](https://github.com/Rakjsu/binnacle/issues) · [Discord](https://discord.gg/yPHehdCnrg)

![The brass minimap in the corner of the screen](docs/minimap.png)

## What it does

- **Minimap.** Round, in brass, with coordinates and biome. Pick the zoom, the size and the corner, and whether it turns with you.
- **World map.** Press `M`. Everything you explored stays there, with relief, from single blocks to whole regions.
- **Waypoints.** Press `B` where you stand, or right-click the map. They show on the maps and in the world. Your last death is marked for you.
- **Creatures and players.** Only the ones you could see yourself. Nothing underground, invisible or sneaking is revealed.

![The world map with creatures around the player](docs/map.png)

## Land, when the server has it too

Open the map, choose **Land** and paint chunks to protect them. Strangers cannot break, place, open, hurt animals or push things in from outside. Friends you add can. You can also keep some chunks loaded, so machines go on working while you are far away.

By default each player gets 64 protected chunks and 9 loaded ones, and those stay loaded only while the owner is online. The server can change all of it. If FTB Chunks is installed, this part turns itself off.

![Protected land on the map](docs/land.png)

Admins have `/binnacle land info`, `clear`, `limit` and `bypass`.

**Known gaps:** a stranger can still press a wooden button with an arrow, lure an animal with food, or pull items out of a chest with a hopper minecart under it. A mod that changes blocks without telling the game who did it is not stopped either.

## How light it is

The same flight over new terrain, in the same world, on the same computer. Average of three runs, with Binnacle 0.1.0.

| | JourneyMap 6.0.10 | FTB Chunks 2101.1.24 | Binnacle |
|---|---|---|---|
| Background CPU per second, flying | about 530 ms | about 115 ms | **3.1 ms** |
| Background CPU per second, standing still | about 300 ms | about 40 ms | **3.6 ms** |
| Map files on disk | 13.8 MB | 0.42 MB | **0.32 MB** |

These numbers come from one computer, and yours will differ. The other two mods also do things Binnacle does not, such as JourneyMap's cave maps.

It was tested with Sodium, with Iris and a shader, and in a modpack of more than 200 mods.

## Install

1. Install NeoForge 21.1.268 or newer for Minecraft 1.21.1.
2. Put the jar from [Releases](https://github.com/Rakjsu/binnacle/releases/latest) in your `mods` folder.

On your computer alone, you get the maps and can join any server. On the server alone, land is protected but players see no map. Protecting land from the map needs it on both.

If another mod already uses `B`, the waypoint key starts as `N` or `Insert`. Every key can be changed in the game's controls.

<details>
<summary><b>For mod authors</b></summary>

If your mod moves or builds things on its own, ask before changing a block on the server:

```java
if (ModList.get().isLoaded("binnacle") && !BinnacleLand.mayChange(level, pos, playerId)) return;
```

`mayMove(level, from, to)` tells whether something may cross from one place to another, and `ownerOf(level, pos)` says whose land it is. Keep these calls in a class that only loads when Binnacle is present.

</details>

<details>
<summary><b>Build from source</b></summary>

Java 21.

```
./gradlew build
```

The jar goes to `neoforge/build/libs`. The rules in `core` are plain Java and have their own tests: `./gradlew :core:test`.

</details>

---

All rights reserved: play with it and read the code, but please do not copy or re-upload it. See [LICENSE.md](LICENSE.md). Changes are listed in [CHANGELOG.md](CHANGELOG.md).

Not affiliated with Mojang, Microsoft or the authors of the mods named here. Binnacle contains none of their code.

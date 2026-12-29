<p align="center"><img src="docs/page/banner.png" width="880" alt="Binnacle: your world on a brass dial. Light map mod for NeoForge 1.21.1"></p>

<p align="center">
<a href="https://github.com/Rakjsu/binnacle/releases/latest"><img src="docs/page/btn-download.png" width="210" alt="Download"></a>
<a href="https://www.curseforge.com/minecraft/mc-mods/binnacle"><img src="docs/page/btn-curseforge.png" width="210" alt="CurseForge"></a>
<a href="https://github.com/Rakjsu/binnacle/issues"><img src="docs/page/btn-bugs.png" width="210" alt="Report a bug"></a>
<a href="https://discord.gg/yPHehdCnrg"><img src="docs/page/btn-discord.png" width="210" alt="Discord"></a>
</p>

<p align="center"><b>Minimap, world map, waypoints and, on servers, land protection. Made to weigh almost nothing.</b></p>

<img src="docs/page/head-minimap.png" width="880" alt="A dial in the corner">
<img src="docs/page/minimap.png" width="880" alt="The minimap at three zoom levels: close, normal and far">

Round, in brass, with coordinates and biome. Press `Z` to change the zoom. Choose the size, the corner and whether it turns with you.

Creatures and players show up too, but **only the ones you could see yourself**. Nothing underground, invisible or sneaking is revealed.

<img src="docs/page/head-map.png" width="880" alt="Everything you explored">
<img src="docs/page/map.png" width="880" alt="The world map around the player, with creatures">

Press `M`. The map keeps every place you have been, with relief, from single blocks to whole regions. Other dimensions have their own: click the name at the top left to look at any you visited, wherever you are. It also works from the keyboard: arrows, `+` and `-`, `Page Up` and `Page Down` for the list, `Enter`, and `Home` to go back to you.

<img src="docs/page/nether.png" width="880" alt="The Nether on the world map">

<img src="docs/page/head-caves.png" width="880" alt="Caves, floor by floor">
<img src="docs/page/caves.png" width="880" alt="A cave on the world map, with the ruler of heights at the right">

Go underground and the minimap switches to the cave around you. On the world map, press **Caves** and slide the ruler to light up each floor.

It is **not an x-ray**: only floors you could walk to from where you stand show up. Closed caves stay hidden, and ores are not marked. Servers can forbid it.

<img src="docs/page/head-waypoints.png" width="880" alt="Waypoints that wait for you">
<img src="docs/page/waypoints.png" width="880" alt="Two waypoints seen in the world, one with its name and distance">

Press `B` where you stand, or right-click the map. They show on the minimap, on the world map and in the world itself. The place of your last death is marked for you. `Shift` + `B` lists the waypoints of every dimension: filter, hide, edit or open the map right there.

<img src="docs/page/share.png" width="880" alt="Places other players sent, waiting on the world map, each with Keep and Refuse">

On a server with Binnacle, press **Send...** on a waypoint to share it with someone online. They choose whether to keep it. Only that player gets it, and your own position is never sent. You can turn receiving off, and servers can forbid it.

<img src="docs/page/head-land.png" width="880" alt="Land that stays yours">
<img src="docs/page/land.png" width="880" alt="Protected land on the map: yours in gold, a friend's in green">

When the server has Binnacle too, choose **Land** on the map and paint chunks to protect them.

| Strangers cannot | You can |
|---|---|
| Break, place or pour | Add friends, who can do all of it |
| Open chests, machines and doors, or press buttons and plates | Leave doors, buttons and plates open to everyone |
| Hurt, lure or carry off animals and villagers | Keep some chunks loaded, so machines go on working while you are far away |
| Push, burn or blow things up from outside | |
| Plug a cable, pipe or machine into yours across the border | |

Each player gets 64 protected chunks and 9 loaded ones, and those stay loaded only while the owner is online. The server can change all of it. Admins have `/binnacle land info`, `clear`, `limit` and `bypass`. If FTB Chunks is installed, this part turns itself off.

<img src="docs/page/head-light.png" width="880" alt="Light on your computer">
<img src="docs/page/light.png" width="880" alt="Background CPU each second while flying: JourneyMap 530 ms, FTB Chunks 115 ms, Binnacle 3.1 ms. Map files: 13.8, 0.42 and 0.32 MB">

Measured with Binnacle 0.1.0, JourneyMap 6.0.10 and FTB Chunks 2101.1.24. It was also tested with Sodium, with Iris and a shader, and in a modpack of more than 200 mods.

<img src="docs/page/head-honest.png" width="880" alt="What to expect">

- **The numbers come from one computer.** Yours will differ.
- **Land protection has known gaps.** A tree on the border can still grow its leaves over your land, and a Nether portal can still open there from the other side. A mod that changes blocks without telling the game who did it is not stopped either. A cable that was already outside when you connected yours to it stays connected.
- **Not tested yet:** a server with many players online.

<img src="docs/page/head-install.png" width="880" alt="Install">

1. Install NeoForge 21.1.268 or newer for Minecraft 1.21.1.
2. Put the jar from [Releases](https://github.com/Rakjsu/binnacle/releases/latest) in your `mods` folder.

On your computer alone, you get the maps and can join any server. On the server alone, land is protected but players see no map. Protecting land from the map needs it on both. To send a waypoint, the server and both players need it.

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

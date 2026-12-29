# Changelog

## 0.6.0

- **See other dimensions on the world map.** Click the name at the top left, or its arrows, to look at any dimension you visited or marked. Between the overworld and the Nether it opens at the matching place. Right-click there to make a waypoint from afar. **Back to me** returns.
- **All your waypoints on one screen.** Press `Shift` with the waypoint key (`Shift` + `B`) to list the waypoints of every dimension: filter, hide, edit, send, or open the map right there.
- Both lists scroll, for modpacks with dozens of dimensions.
- Clicking a received place in another dimension now shows that dimension.

## 0.5.1

- Names on the world map no longer cover one another. From far away only the ones that fit are written; point at a waypoint, in the list or on the map, to see its name.
- The world map works without a mouse: arrows move it, `+` and `-` zoom, `Page Up` and `Page Down` walk through the list, `Enter` opens a waypoint or keeps a received place, `Delete` refuses a received place, and `Home` goes back to you. In caves, `Ctrl` with the up and down arrows changes the height.
- Received places show who sent them and where they are on separate lines, so neither is cut short.

## 0.5.0

**Send a waypoint to another player.**

- Open a waypoint, press **Send...** and pick someone online. Friends on your land come first. The place of your last death can be sent too.
- They see a small notice by the minimap, and choose **Keep** or **Refuse** on the world map. A place that was kept is theirs: changing yours does not touch it.
- Only the player you picked gets it, and your own position is never sent. The server passes it on and saves nothing.
- At most 3 places from the same person can wait for an answer. Receiving can be turned off, players hidden in Social Interactions are ignored, and servers can forbid it all with `allow_sharing`.
- The server and both players need this version. It also works when FTB Chunks turns land protection off.

## 0.4.0

**Cave maps.**

- Underground, the minimap switches to the cave around you on its own, and back when you leave. A house or a treetop does not count.
- The world map has a **Caves** button and a ruler of heights. Drag it, or use `Ctrl` and the wheel, to light up each floor. One spot can keep several.
- It is not an x-ray: only floors you could walk to from where you stand show up, up to 40 blocks away. Closed caves, barriers and fences stop it, and ores are not marked.
- Works in the Nether too. Turn it off in the settings or with a key of your choice; servers can forbid it with `allow_caves`.

## 0.3.2

- A stranger can no longer place a cable, pipe, hopper or machine just outside your land so that it touches one of yours. Joined that way, a storage network or a chest could be emptied from the other side of the border.
- The waypoint key starts as `Insert` when both `B` and `N` belong to other mods, now also with Heartgrove.

## 0.3.1

Land protection, tighter. A stranger can no longer:

- take items from a chest with a hopper minecart rolled in from outside;
- press buttons, targets, pressure plates or tripwires with arrows, thrown items or feet, unless the owner left the doors open to everyone;
- lure animals away with food, or carry them off in a boat or minecart;
- place lily pads on someone's water.

Also new: an icon in the mod list. An old notice no longer comes back as "Done" in red.

## 0.3.0

First public release, for NeoForge 1.21.1.

- Round brass minimap with coordinates and biome. Four zoom levels, three sizes, any corner, fixed or rotating.
- World map that keeps what you explored, with five zoom levels and terrain relief.
- Waypoints with names and colors, shown on the maps and in the world. The place of your last death is marked for you.
- Creatures and players on the map, only the ones you could see yourself.
- With the mod on the server: land protection by chunk, a friends list and chunks that stay loaded.
- Texts in English, Brazilian Portuguese, Spanish, Russian and Simplified Chinese.

**Antique Atlas: Caverns** adds hand-drawn cave maps to [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), drawn in the same dark-brown ink on parchment as the atlas itself.

![Cycling through Caves at Y, All caves, Shallow caves, Deep caves and Surface](https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/screenshots/cycle.gif)

## What is Antique Atlas: Caverns?

Antique Atlas 4 maps the surface of each dimension. Caverns adds cave layers to the same book: the parchment stays the background, and caves are outlined in dark-brown ink with patterns for stone, deepslate, water, lava, lush caves, dripstone and deep dark. Only chunks you have explored on the surface map are drawn, and no server plugin is needed.

Cave maps are pre-baked in the background while you play, so opening the atlas or moving to another cave level is instant.

## How do I use it?

Open the Antique Atlas (default `M`), then click the cave bookmark on the right or press `C` to cycle the modes. Each mode has its own bookmark icon. `C` can be rebound under **Controls → Antique Atlas: Caverns**.

| **Caves at Y** | **All caves** |
| :---: | :---: |
| ![Caves at Y -31 with a ±8 range](https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/screenshots/caves-at-y.png) | ![All caves every depth](https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/screenshots/all-caves.png) |
| Follows your feet Y automatically. The badge shows your Y and the ± range (`±8` by default); caves near your level are drawn in full ink and farther levels fade out. When your Y changes to another bucket, the map crossfades to the new slice. | Shows every scanned cave in your explored chunks at once as a single map. |

| **Shallow caves · Y 1–61** | **Deep caves · Y -63–0** |
| :---: | :---: |
| ![Shallow caves](https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/screenshots/shallow-caves.png) | ![Deep caves](https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/screenshots/deep-caves.png) |
| Overview band of caves between Y 1 and 61. | Overview band of caves between Y -63 and 0. |

Waypoints, player pins, zooming, panning and the book frame keep working in cave modes. Cave layers work in the Overworld; in dimensions that are not supported, the cave bookmark is hidden completely.

When you are on the surface, **Caves at Y** is mostly blank parchment with sparse rock flecks. Dig or fly down into a cave and the ink layout appears at your level.

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |

Antique Atlas 4 itself is a Fabric mod, so Caverns is **Fabric-only** too. On NeoForge and Forge, install [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api) and use the Fabric jar, exactly as you would for Antique Atlas 4. The Connector route has not been separately tested yet.

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge).

## Credits and license

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for rendering Surveyor layers into dynamic region textures

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

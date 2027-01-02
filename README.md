<h1 align="center">
  <img src=".github/logo.png" alt="Antique Atlas 4: Caverns" width="720">
</h1>

<div align="center">

[![modrinth](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/modrinth_vector.svg)](https://modrinth.com/mod/antique-atlas-caverns)
[![curseforge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/curseforge_vector.svg)](https://www.curseforge.com/minecraft/mc-mods/antique-atlas-caverns)
[![github](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg)](https://github.com/xhyrom/antique-atlas-caverns)

![fabric](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg)
![neoforge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg)

[![ko-fi](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/donate/kofi-singular-alt_vector.svg)](https://ko-fi.com/xhyrom)

</div>

**Antique Atlas: Caverns** adds hand-drawn cave maps to [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), drawn in the same dark-brown ink on parchment as the atlas itself.

## What is Antique Atlas: Caverns?

Antique Atlas 4 maps the surface of each dimension. Caverns adds cave layers to the same book: the parchment stays the background, and caves are outlined in dark-brown ink with patterns for stone, deepslate, water, lava, lush caves, dripstone and deep dark. Only chunks you have explored on the surface map are drawn, and no server plugin is needed.

<p align="center">
  <img src=".github/screenshots/cycle.gif" alt="Cycling through Caves at Y, All caves, Shallow caves, Deep caves and Surface" width="720">
</p>

Cave maps are pre-baked in the background while you play, so opening the atlas or moving to another cave level is instant.

## How do I use it?

Open the Antique Atlas (default `M`), then click the cave bookmark on the right or press `C` to cycle the modes. Each mode has its own bookmark icon. `C` can be rebound under **Controls → Antique Atlas: Caverns**.

| **Caves at Y** | **All caves** |
| :---: | :---: |
| ![Caves at Y -31 with a ±8 range](.github/screenshots/caves-at-y.png) | ![All caves every depth](.github/screenshots/all-caves.png) |
| Follows your feet Y automatically. The badge shows your Y and the ± range (`±8` by default); caves near your level are drawn in full ink and farther levels fade out. When your Y changes to another bucket, the map crossfades to the new slice. | Shows every scanned cave in your explored chunks at once as a single map. |

| **Shallow caves · Y 1–61** | **Deep caves · Y -63–0** |
| :---: | :---: |
| ![Shallow caves](.github/screenshots/shallow-caves.png) | ![Deep caves](.github/screenshots/deep-caves.png) |
| Overview band of caves between Y 1 and 61. | Overview band of caves between Y -63 and 0. |

Waypoints, player pins, zooming, panning and the book frame keep working in cave modes. Cave layers work in the Overworld; in dimensions that are not supported, the cave bookmark is hidden completely. Cave layers render in the atlas book screen; the handheld atlas keeps showing the surface map.

When you are on the surface, **Caves at Y** is mostly blank parchment with sparse rock flecks. Dig or fly down into a cave and the ink layout appears at your level.

## With Antique Atlas: Glimpse

If [Antique Atlas: Glimpse](https://github.com/xhyrom/antique-atlas-glimpse) is installed, its minimap HUD switches to **Caves at Y** automatically while you are under a solid roof underground, with a `Caves at Y <y>` badge, and returns to the surface map when you are back outside. This works whichever layer the book is showing. Turn it off with `autoCaves = false` in Glimpse's config. The roof check follows Xaero's automatic cave mode: a 3x3 solid roof area, sky-light rejection outdoors, and a 1 second switch delay. `hudRoofRadius` (0 = 1x1, 1 = 3x3, 2 = 5x5) and `hudCaveToggleDelayMs` adjust this in Caverns' config.

<p align="center">
  <img src=".github/screenshots/hud-caves.png" alt="Glimpse HUD showing Caves at Y -31 underground" width="300">
</p>

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |
| 1.20.1 | planned | planned | planned |

Antique Atlas 4 itself is a Fabric mod, so Caverns is **Fabric-only** too. On NeoForge and Forge, install [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api) and use the Fabric jar, exactly as you would for Antique Atlas 4. The Connector route has not been separately tested yet.

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge). Optional: [Antique Atlas: Glimpse](https://github.com/xhyrom/antique-atlas-glimpse) for the HUD cave layer.

## Licensing + Credit

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**. Please match these licenses for add-ons or resource packs that adapt this project, as the Antique Atlas ecosystem requests.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors — the map frontend, book UI and ink-on-parchment art style this add-on matches.
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors — the terrain layer backend and summary bands.
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for rendering Surveyor layers into dynamic region textures.

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

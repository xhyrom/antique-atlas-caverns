<h1 align="center">
  <img src=".github/logo.png" alt="Antique Atlas 4: Caverns" width="720">
</h1>

<div align="center">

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

Open the Antique Atlas (default `M`) and click the cave bookmark on the right, or press `C` to cycle the modes. Each mode has its own bookmark icon.

| Caves at Y | All caves |
| --- | --- |
| ![Caves at Y -31 with a ±8 range](.github/screenshots/caves-at-y.png) | ![All caves every depth](.github/screenshots/all-caves.png) |
| **Shallow caves · Y 1–61** | **Deep caves · Y -63–0** |
| ![Shallow caves](.github/screenshots/shallow-caves.png) | ![Deep caves](.github/screenshots/deep-caves.png) |

- **Caves at Y** follows your feet Y automatically. The badge shows your Y and the ± range (`±8` by default); caves near your level are drawn in full ink and farther levels fade out. When your Y changes to another bucket, the map crossfades to the new slice.
- **All caves** shows every scanned cave in your explored chunks at once. **Shallow** and **Deep** are overview bands for those Y ranges.
- `C` can be rebound under **Controls → Antique Atlas: Caverns**.
- Cave layers are available in the Overworld by default; other dimensions can be enabled in the config. In dimensions that are not enabled, the cave bookmark is hidden completely.
- Waypoints, player pins, zooming, panning and the book frame keep working in cave modes.

When you are on the surface, **Caves at Y** is mostly blank parchment with sparse rock flecks. Dig or fly down into a cave and the ink layout appears at your level.

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |
| 1.20.1 | planned | planned | planned |

Antique Atlas 4 itself is a Fabric mod, so Caverns is **Fabric-only** too. On NeoForge and Forge, install [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api) and use the Fabric jar, exactly as you would for Antique Atlas 4. The Connector route has not been separately tested yet.

Download the jar matching your Minecraft version:

- **Fabric / Quilt:** `antique_atlas_caverns-<version>+<minecraft>.jar` (for example `antique_atlas_caverns-0.6.0+1.21.1.jar`)

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge).

## Configuration

Caverns is configured from `config/antique-atlas-caverns.toml`:

- `dimensions` — dimensions where cave layers are available. Default: `["minecraft:overworld"]`.
- `caveChunkTickLimit` — maximum cave chunks baked per client tick while the atlas is open (1–1000). Default: `64`.
- `playerYRange` — how many blocks above and below your feet Y are included in **Caves at Y** (0–24). Default: `8`. `0` shows only the exact slice; farther levels are drawn in lighter ink.

### Current limitations

- **Caves at Y** and **All caves** only have data for chunks the client has loaded and scanned (at least once). Chunks explored in an earlier session without Caverns installed, or never loaded on this client, stay blank parchment in those modes until visited; Shallow/Deep bands can still show Surveyor's summary data for them.
- **All caves** is a 2D projection: each column shows the material/depth pattern of its tallest scanned cave span, so vertically stacked caves merge into one footprint.
- **Caves at Y** snapshots use 4-block Y buckets (`floorDiv(feetY, 4) * 4 + 2` as the slice centre, so the map is within 2 blocks of your exact feet Y while the badge shows your real Y). The cache holds up to 5 ready buckets in memory for the session (capped at 24 region textures, so very large explored maps keep fewer). If you teleport far before pre-baking catches up, the previous complete bucket stays visible until the new one is ready.
- The scanner ignores open-sky runs and runs whose ceiling is within 2 blocks of the column's world-surface heightmap, so tree canopies, surface ice and open ravines do not masquerade as caves. In **Caves at Y** each column shows the nearest cave floor whose standable feet level is within `playerYRange` blocks of your feet Y (full ink within 1 block, fading to about 55% at 24 blocks); 1-block gaps and open sky are ignored.
- Opening the atlas rescans the 3×3 chunks around you, so freshly dug shafts near you appear; edits far from you are picked up when that chunk is reloaded or you open the atlas near them.
- Shallow/Deep bands come from Surveyor's existing summary bands: Shallow caves Y 1–61, Deep caves Y -63–0; higher caves below the surface are not stored separately. In the shallow band, surface ocean/lake water is drawn as rock; deep cave water gets the wave pattern.
- The Nether and End are not enabled by default. Surface structure overlay tiles and markers are hidden in cave modes; waypoints and player pins stay visible.
- Fabric only. Use Connector + FFAPI for NeoForge/Forge; no native Forge/NeoForge jar is published.

## Building

```bash
./gradlew test     # core policy + codec tests
./gradlew build    # builds build/libs/antique_atlas_caverns-<version>+1.21.1.jar
./gradlew runClient
```

## Licensing + Credit

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**. Please match these licenses for add-ons or resource packs that adapt this project, as the Antique Atlas ecosystem requests.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors — the map frontend, book UI and ink-on-parchment art style this add-on matches.
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors — the terrain layer backend and summary bands.
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for rendering Surveyor layers into dynamic region textures.

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

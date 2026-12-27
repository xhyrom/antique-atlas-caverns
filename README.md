<h1 align="center">
  <img src=".github/logo.png" alt="Antique Atlas: Caverns thumbnail" width="420">
</h1>

<div align="center">

[![github](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg)](https://github.com/xhyrom/antique-atlas-caverns)

![fabric](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg)
![neoforge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg)

[![ko-fi](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/donate/kofi-singular-alt_vector.svg)](https://ko-fi.com/xhyrom)

</div>

**Antique Atlas: Caverns** adds a dark, hand-readable cave map to [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), with shallow and deep depth bands.

## What is Antique Atlas: Caverns?

Antique Atlas 4 maps the surface of each dimension. Caverns adds cave layers rendered at **block resolution** from the terrain layers Surveyor already records: real tunnels, chambers, water and lava pools appear as dark rock with warm tan shallow passages or blue-grey deep passages. Only chunks you have explored are drawn, so the cave map has the same footprint as your surface map. No new exploration data, network protocol or server plugin is needed.

## How do I use it?

Open the Antique Atlas as usual (default `M`).

- Click the **cave-view bookmark** on the right side of the atlas, or press `C` while the atlas is open, to cycle **Surface → Shallow caves (Y 1–61) → Deep caves (Y -63–0) → Surface**.
- A label in the map corner shows the active layer and its Y range. The button is selected whenever a cave layer is active.
- `C` is a normal key binding under **Controls → Antique Atlas: Caverns**, so you can rebind it.
- The selected layer lasts for the current game session and resets to Surface when you disconnect. Cave layers are available in the Overworld by default; other dimensions can be added in the config.
- Antique Atlas waypoints, player pins, zooming, panning and the book frame keep working in cave modes.

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |
| 1.20.1 | planned | planned | planned |

Antique Atlas 4 itself is a Fabric mod, so Caverns is **Fabric-only** too. On NeoForge and Forge, install [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api) and use the Fabric jar, exactly as you would for Antique Atlas 4. The Connector route has not been separately tested yet.

Download the jar matching your Minecraft version:

- **Fabric / Quilt:** `antique_atlas_caverns-<version>+<minecraft>.jar` (for example `antique_atlas_caverns-0.2.0+1.21.1.jar`)

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge).

## Architecture

Caverns is a single Fabric Loom project. Shared, Minecraft-free policy code lives in `core/`; the rest adapts it to Antique Atlas 4, Surveyor and Minecraft 1.21.1.

- **`core/`** — cave layer descriptors (`Band(1, 61)`, `Band(-63, 0)`), the Surface/Shallow/Deep mode cycle, the FIFO bake queue, the single-screen UI binding and the tick policy. Pure Java 17 with JUnit tests.
- **`CaveAtlasData` / `CavernsAtlas`** — session state, explored-chunk tracking (the same chunks Antique Atlas has surface tiles for), per-layer bake queues and the `END_CLIENT_TICK` driver that only bakes while an `AtlasScreen` is open.
- **`CaveMapRenderer`** — bakes Surveyor's per-column floor data into lazy 512×512 dynamic region textures (1 pixel per block) with the dark cavern palette (rock, shallow tan, deep blue-grey, water, lava, lush, dripstone, deep dark) and draws them scaled inside the map frame.
- **`CaveOverlay`** — the bookmark button, the active-layer badge and the region-texture draw call (with alpha blending restored around it).
- **`mixin/`** — two small client mixins: `WorldAtlasDataMixin` swaps tiles to empty/clouds in cave modes, seeds explored chunks from `biomeTiles`, forwards terrain updates on the client thread and extends loading state; `AtlasScreenMixin` handles the `C` key.

```text
atlas screen
    │
    ▼
CaveOverlay + mixins ──► CavernsAtlas / CaveAtlasData ──► core/ (layers, cycle, queue, tick policy)
                              │
                              ▼
                        CaveMapRenderer ──► Surveyor per-column layers (Y 1–61, Y -63–0)
                              │
                              ▼
                 512×512 dynamic region textures drawn in the AA book map
```

### Building

```bash
./gradlew test     # core policy tests
./gradlew build    # builds build/libs/antique_atlas_caverns-<version>+1.21.1.jar
./gradlew runClient
```

## Configuration

Caverns is configured from `config/antique-atlas-caverns.toml`:

- `dimensions` — dimensions where cave layers are available. Default: `["minecraft:overworld"]`.
- `caveChunkTickLimit` — maximum cave chunks baked per client tick while the atlas is open (1–1000). Default: `64`.

### Current limitations

- Layers come from Surveyor's existing summary bands: **Shallow caves Y 1–61** and **Deep caves Y -63–0**. Caves above Y 61 below the surface are not stored separately, and a true per-Y or automatic depth-following view needs a denser data source (planned later).
- Only explored chunks are drawn; unexplored areas stay paper/clouds.
- In the shallow band, water on a column is surface ocean/lake water above the sea floor, so it is drawn as rock; only deep cave water and aquifers show blue. Lava shows orange in both bands.
- The Nether and End are not enabled by default. Surface structure overlay tiles and markers are hidden in cave modes; waypoints and player pins stay visible.
- Fabric only. Use Connector + FFAPI for NeoForge/Forge; no native Forge/NeoForge jar is published.

## Licensing + Credit

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**. Please match these licenses for add-ons or resource packs that adapt this project, as the Antique Atlas ecosystem requests.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors — the map frontend and book UI this add-on extends.
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors — the terrain layer backend.
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for rendering Surveyor layers into dynamic region textures.

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

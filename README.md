<h1 align="center">
  <img src=".github/logo.png" alt="Antique Atlas: Caverns thumbnail" width="420">
</h1>

<div align="center">

[![github](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg)](https://github.com/xhyrom/antique-atlas-caverns)

![fabric](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg)
![neoforge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg)

[![ko-fi](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/donate/kofi-singular-alt_vector.svg)](https://ko-fi.com/xhyrom)

</div>

**Antique Atlas: Caverns** adds hand-drawn cave maps to [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), drawn in the same dark-brown ink on parchment as the atlas itself, with an automatic cave slice at your exact Y level.

## What is Antique Atlas: Caverns?

Antique Atlas 4 maps the surface of each dimension. Caverns adds cave layers drawn like the rest of the atlas: the bare book parchment stays the background, caves are outlined in dark-brown ink with hand-drawn stippling/hatching for stone, deepslate, water, lava, lush caves, dripstone and deep dark.

- **Caves at Y** follows your feet Y automatically and shows a small vertical window around that level (±8 blocks by default, like Xaero's cave view): the nearest cave level is drawn in full ink and levels slightly above/below fade into lighter ink, so a single slice does not break into disconnected fragments. Recent Y views are cached, and moving vertically waits for you to settle before rebuilding while keeping the previous complete map on screen.
- **All caves (every depth)** projects every scanned cave span in the explored area into one ink map, so you can see the whole cave network at once.
- **Shallow caves (Y 1–61)** and **Deep caves (Y -63–0)** remain as ink-drawn overview layers built from Surveyor's existing summary layers.
- Only chunks you have explored on the Antique Atlas surface map are drawn, so the cave map has the same footprint as your book. No server plugin or network protocol is needed.

## How do I use it?

Open the Antique Atlas as usual (default `M`).

- Click the **cave-view bookmark** on the right side of the atlas, or press `C` while the atlas is open, to cycle **Surface → Caves at Y → All caves → Shallow caves (Y 1–61) → Deep caves (Y -63–0) → Surface**.
- The first cave mode is **Caves at Y <your feet Y>** (badge e.g. `Caves at Y 27 · ±8`); it updates as you move vertically. **All caves** (badge `All caves · every depth`) shows every scanned cave at once. Shallow and Deep show their Y ranges in the badge. The bookmark is selected whenever a cave layer is active.
- `C` is a normal key binding under **Controls → Antique Atlas: Caverns**, so you can rebind it.
- The selected layer lasts for the current game session and resets to Surface when you disconnect. Cave layers are available in the Overworld by default; other dimensions can be added in the config.
- Antique Atlas waypoints, player pins, zooming, panning and the book frame keep working in cave modes.

When you are on the surface, **Caves at Y** is mostly blank parchment with sparse rock flecks (there is no cave at your Y). Fly or dig down into a cave and the ink cave layout appears at your level.

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |
| 1.20.1 | planned | planned | planned |

Antique Atlas 4 itself is a Fabric mod, so Caverns is **Fabric-only** too. On NeoForge and Forge, install [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api) and use the Fabric jar, exactly as you would for Antique Atlas 4. The Connector route has not been separately tested yet.

Download the jar matching your Minecraft version:

- **Fabric / Quilt:** `antique_atlas_caverns-<version>+<minecraft>.jar` (for example `antique_atlas_caverns-0.4.0+1.21.1.jar`)

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge).

## Architecture

Caverns is a single Fabric Loom project. Shared, Minecraft-free policy and data code lives in `core/`; the rest adapts it to Antique Atlas 4, Surveyor and Minecraft 1.21.1.

- **`core/`** — cave layer descriptors (`PlayerY`, `Band(1, 61)`, `Band(-63, 0)`), the four-mode cycle, the FIFO bake queue, the single-screen UI binding, the tick policy, and the slice profile + binary codec (`ChunkSliceProfile`, `CaveSliceCodec`). Pure Java 17 with JUnit tests.
- **`CaveProfileScanner` / `CaveSliceStore`** — client-side exact-Y capture. Loaded chunks are scanned on the client thread into compact vertical cave profiles (open floor/ceiling spans with floor block, biome and fluid), queued with a small per-tick budget, and saved as gzipped region files under `data/antique-atlas-caverns/<world>/<dimension>/` so the exact-Y view survives relogs. No server component; works on normal servers for chunks the client loads.
- **`CaveAtlasData` / `CavernsAtlas`** — session state, explored-chunk tracking (the same chunks Antique Atlas has surface tiles for), per-layer/per-Y bake queues, neighbour rebakes for continuous ink outlines, the player-Y snapshot cache (up to 3 ready Y views, capped by region-texture count), a 6-tick vertical-movement debounce that keeps the current complete map visible while the next Y bakes, and the `END_CLIENT_TICK` driver that bakes only while an `AtlasScreen` is open.
- **`CaveMapRenderer`** — bakes explored chunks into lazy 512×512 dynamic region textures (1 pixel per block) using Antique Atlas ink (#330000) on a transparent background. Solid rock is mostly transparent parchment with sparse flecks; cave cells get a 1px ink outline, shaded inner ring and material-specific patterns (stipple, crosshatch, water waves, lava bubbles, moss, stalagmite ticks). Cells outside the explored set stay transparent.
- **`CaveOverlay`** — the bookmark button, the active-layer badge and the region-texture draw call (with alpha blending restored around it).
- **`mixin/`** — two small client mixins: `WorldAtlasDataMixin` swaps tiles to empty/clouds in cave modes, seeds explored chunks from `biomeTiles`, forwards terrain updates on the client thread and extends loading state; `AtlasScreenMixin` handles the `C` key.

```text
atlas screen
    │
    ▼
CaveOverlay + mixins ──► CavernsAtlas / CaveAtlasData ──► core/ (layers, cycle, queue, tick policy)
                              │
              ┌───────────────┴────────────────┐
              ▼                                ▼
    CaveProfileScanner / CaveSliceStore   Surveyor summary layers
    (client exact-Y profiles on disk)     (Shallow / Deep overview bands)
              │                                │
              └───────────────┬────────────────┘
                              ▼
                  CaveMapRenderer: AA4 ink pixels in 512×512 region textures
```

### Building

```bash
./gradlew test     # core policy + codec tests
./gradlew build    # builds build/libs/antique_atlas_caverns-<version>+1.21.1.jar
./gradlew runClient
```

## Configuration

Caverns is configured from `config/antique-atlas-caverns.toml`:

- `dimensions` — dimensions where cave layers are available. Default: `["minecraft:overworld"]`.
- `caveChunkTickLimit` — maximum cave chunks baked per client tick while the atlas is open (1–1000). Default: `64`.
- `playerYRange` — how many blocks above and below your feet Y are included in **Caves at Y** (0–24). Default: `8`. `0` shows only the exact slice; farther levels are drawn in lighter ink.

### Current limitations

- **Caves at Y** and **All caves** only have data for chunks the client has loaded and scanned (at least once). Chunks explored in an earlier session without Caverns installed, or never loaded on this client, stay blank parchment in those modes until visited; Shallow/Deep bands can still show Surveyor's summary data for them.
- **All caves** is a 2D projection: each column shows the material/depth pattern of its tallest scanned cave span, so vertically stacked caves merge into one footprint.
- The Y snapshot cache lives in memory for the session (it is rebuilt once per session when you open the atlas); moving vertically with the atlas open keeps the previous complete Y map visible until you settle for 6 ticks (~0.3 s) and the new Y finishes baking. Cached Y levels (including the ones you just came from) switch instantly.
- The scanner ignores open-sky runs and runs whose ceiling is within 2 blocks of the column's world-surface heightmap, so tree canopies, surface ice and open ravines do not masquerade as caves. In **Caves at Y** each column shows the nearest cave floor whose standable feet level is within `playerYRange` blocks of your feet Y (full ink within 1 block, fading to about 55% at 24 blocks); 1-block gaps and open sky are ignored.
- Opening the atlas rescans the 3×3 chunks around you, so freshly dug shafts near you appear; edits far from you are picked up when that chunk is reloaded or you open the atlas near them.
- Player-Y mode is only shown when the viewed atlas dimension is your current dimension; tabbing to another dimension via the atlas shows that dimension's surface normally.
- Shallow/Deep bands come from Surveyor's existing summary bands: Shallow caves Y 1–61, Deep caves Y -63–0; higher caves below the surface are not stored separately. In the shallow band, surface ocean/lake water is drawn as rock; deep cave water gets the wave pattern.
- The Nether and End are not enabled by default. Surface structure overlay tiles and markers are hidden in cave modes; waypoints and player pins stay visible.
- Fabric only. Use Connector + FFAPI for NeoForge/Forge; no native Forge/NeoForge jar is published.

## Licensing + Credit

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**. Please match these licenses for add-ons or resource packs that adapt this project, as the Antique Atlas ecosystem requests.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors — the map frontend, book UI and ink-on-parchment art style this add-on matches.
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors — the terrain layer backend and summary bands.
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for rendering Surveyor layers into dynamic region textures.

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

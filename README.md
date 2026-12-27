<h1 align="center">
  <img src=".github/logo.png" alt="Antique Atlas: Caverns thumbnail" width="420">
</h1>

<div align="center">

[![github](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg)](https://github.com/xhyrom/antique-atlas-caverns)

![fabric](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/fabric_vector.svg)
![neoforge](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/supported/neoforge_vector.svg)

[![ko-fi](https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/donate/kofi-singular-alt_vector.svg)](https://ko-fi.com/xhyrom)

</div>

**Antique Atlas: Caverns** adds a hand-drawn cave view to [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), toggled right from the atlas screen.

## What is Antique Atlas: Caverns?

Antique Atlas 4 maps the surface of each dimension. Caverns adds a **Cave view** that shows the cave floor beneath the surface using the lower terrain layers Surveyor already records, so it works on maps you have already explored, including shared Surveyor maps, without new exploration data or a server plugin.

Cave tiles use Antique Atlas 4's own tile pipeline: dripstone and lush caves keep their cave tiles, ordinary stone floors use Caverns' stone or deepslate tiles, and explored chunks without enough cave floor render as solid rock. All of it can be overridden by Antique Atlas resource packs.

## How do I use it?

Open the Antique Atlas as usual (default `M`).

- Click the **cave-view bookmark** on the right side of the atlas, or press `C` while the atlas is open.
- The button lights up and a **Caves** badge appears in the map corner while Cave view is on. Click the button or press `C` again to return to the surface.
- `C` is a normal key binding under **Controls → Antique Atlas: Caverns**, so you can rebind it.
- The toggle lasts for the current game session and resets to Surface when you disconnect. It is available in the Overworld by default; other dimensions can be added in the config.

## Supported versions

| Minecraft | Fabric | Quilt | NeoForge / Forge |
| --- | :---: | :---: | :---: |
| 1.21.1 | ✅ | ✅ | via Connector |
| 1.20.1 | planned | planned | planned |

Antique Atlas 4 is a Fabric mod that runs on NeoForge and Forge through [Connector](https://modrinth.com/mod/connector) and [Forgified Fabric API](https://modrinth.com/mod/forgified-fabric-api); Caverns follows the same path. The Connector route has not been separately tested yet.

Download the jar matching your Minecraft version:

- **Fabric / Quilt:** `antique_atlas_caverns_fabric-<version>+<minecraft>.jar`

Required mods: [Antique Atlas 4](https://modrinth.com/mod/antique-atlas-4), [Surveyor](https://modrinth.com/mod/surveyor), [Fabric API](https://modrinth.com/mod/fabric-api) (plus Connector and FFAPI on NeoForge/Forge).

## Architecture

Caverns builds one jar for each Minecraft version, while all targets share the same cave-view policy code.

### Shared library

Code that does not depend on a Minecraft version lives in `libs/`:

- **`core`** — cave layer descriptors (`BelowSurface`, and `Band` ready for depth bands), the surface/cave mode cycle, the 32-column coverage rule, and stone/deepslate provider routing. Pure Java 17 with JUnit tests.

### Version adapters

Each Minecraft version has a shared adapter in `versions/<minecraft>/shared/` that connects the shared library to that version's Antique Atlas 4, Surveyor and Minecraft APIs: cave tile baking, the session cache, the atlas overlay button/badge, and the small client mixin layer. The module under `versions/<minecraft>/fabric/` only adds the loader entrypoint and metadata.

```text
atlas screen
    │
    ▼
CaveOverlay + mixins ──► versions/<minecraft>/shared ──► libs/core (layers, coverage, routing)
                              │
                              ├──► Antique Atlas 4 (WorldAtlasData tiles, tile providers, overlay)
                              └──► Surveyor (terrain floor layers, toSingleLayerBelow)
    │
    ▼
versions/<minecraft>/fabric (entrypoint, fabric.mod.json)
```

Targets, dependency versions and mappings are listed in `gradle/targets.json`. Adding a new target means adding an entry there, a `versions/<minecraft>/shared/` adapter and a loader module; the cave layer, coverage and provider policy only need to be implemented once in `libs/core/`.

### Building

```bash
./gradlew test     # core policy tests
./gradlew build    # builds every target jar
./gradlew :targets:1.21.1-fabric:runClient
```

The built jar is placed in `versions/1.21.1/fabric/build/libs/`.

## Configuration

Caverns is configured from `config/antique-atlas-caverns.toml`:

- `dimensions` — dimensions where Cave view is available. Default: `["minecraft:overworld"]`.
- `caveChunkTickLimit` — maximum cave chunks baked per client tick (1–1000). Default: `64`.

### Current limitations

- Phase 1 shows one cave level: the first floor beneath the surface floor, using Surveyor's existing layers. Selectable depth bands are planned next, followed by deeper per-Y/automatic cave view.
- A chunk needs cave floor in at least 32 of its 256 columns (1/8) to show a cave tile; otherwise it shows solid rock. The threshold is a tunable constant.
- The Nether and End are not enabled by default; add their dimension IDs to `dimensions` to experiment. Surface structure overlay tiles are hidden in Cave view; waypoints and player pins stay visible.

## Licensing + Credit

Code is licensed under **LGPL-3.0-or-later**; original textures and visual assets are licensed under **CC BY-NC-SA 4.0**. Please match these licenses for add-ons or resource packs that adapt this project, as the Antique Atlas ecosystem requests.

- [Antique Atlas 4](https://github.com/sisby-folk/antique-atlas) by Hunternif, tyra314, Sisby folk and contributors — the map frontend and tile art style this add-on extends.
- [Surveyor](https://github.com/sisby-folk/surveyor) by Sisby folk and contributors — the terrain layer backend.
- [Hoofprint](https://github.com/HestiMae/hoofprint) — prior art for showing the floor below the surface from Surveyor's layers.

Caverns is an unofficial add-on and is not affiliated with the Antique Atlas or Surveyor maintainers.

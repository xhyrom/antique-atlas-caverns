# Changelog

## 0.1.2

- Reworked automatic cave detection to follow Xaero's roof scan: sky-light rejection, client-side surface heightmap bounds, feet+1 upward scan, solid-roof predicate, configurable 3x3 roof and 1 second toggle delay
- Fixed the HUD cave layer activating with stale or empty snapshots; it now switches once the center ring is baked, fills the viewport progressively, keeps the previous slice during transitions, and prefetches neighbor Y buckets
- Made cave profile scanning demand-driven and time-sliced, with center-first area ordering and per-tile dirty region uploads
- Bounded region texture memory across layers, initialized full region textures on creation, and cached band chunks and renderer scratch state
- Coalesced durable region cache writes, bounded loaded region caches, and retried corrupt cache files
- Trimmed per-tile atlas override overhead, coalesced terrain update handling, and cached cave overlay state


## 0.1.1

- Moved cave region cache reads and writes to a background IO thread so the client thread never stalls on gzip disk IO
- Scoped **Caves at Y** baking and neighbor pre-baking to the visible atlas or HUD area, and stopped background pre-baking when neither the cave atlas nor the underground HUD is active
- Changed cave region texture uploads to upload only dirty sub-rectangles instead of full 512×512 textures
- Reduced chunk scanning work by stopping at the surface heightmap, skipping unsupported dimensions, and waiting for async region cache loads before rescanning
- Sped up underground HUD detection with a motion-blocking heightmap fast path and throttled rechecks, and added viewport-culled HUD cave rendering (`CavernsHud.renderInBounds`)
- Cached block and biome identifier lookups during cave baking and lowered the default `caveChunkTickLimit` from `64` to `16` for smoother frame pacing

## 0.1.0

- Added hand-drawn cave maps to Antique Atlas 4, matching the book's parchment and dark-brown ink style
- Added **Caves at Y** with an automatic vertical window around the player's feet Y, 4-block background pre-baking, per-dimension snapshots and crossfades between Y levels
- Added **All caves**, **Shallow caves (Y 1–61)** and **Deep caves (Y -63–0)** overview layers
- Added mode-specific bookmark icons and cycling with the cave bookmark or the configurable `C` key
- Added client-side cave scanning and gzip persistence, so no server plugin or networking is required
- Added dimension-aware cave view with the bookmark hidden in unsupported dimensions
- Added the new pixel-art banner, atlas-book mod icon and in-game screenshots

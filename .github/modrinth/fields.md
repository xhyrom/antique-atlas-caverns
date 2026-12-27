# Modrinth project fields

- **Title:** Antique Atlas: Caverns
- **URL slug:** `antique-atlas-caverns`
- **Summary:** Hand-drawn cave maps for Antique Atlas 4. Explore caves at your exact Y level in the same ink-on-parchment atlas book — no server plugin needed.
- **Project type:** Mod
- **Categories:** `adventure`, `utility`
- **Environment:** Client only (no server install needed)
- **License:** LGPL-3.0-or-later (code); original textures and visual assets are CC BY-NC-SA 4.0, noted in the description
- **Loaders:** Fabric, Quilt
- **Minecraft versions:** 1.21.1
- **Icon:** `.github/icon-512.png`
- **Description:** copy `README.md` and replace the relative `.github/...` image paths with `https://raw.githubusercontent.com/xhyrom/antique-atlas-caverns/develop/.github/...` URLs, or upload the gallery images and use those
- **Changelog:** `CHANGELOG.md` (top section for 0.1.0)
- **Required dependencies:** `antique-atlas-4`, `surveyor`, `fabric-api`
- **Optional dependencies:** none
- **Links:** GitHub `https://github.com/xhyrom/antique-atlas-caverns`, issues `https://github.com/xhyrom/antique-atlas-caverns/issues`, Ko-fi `https://ko-fi.com/xhyrom`
- **CurseForge:** `https://www.curseforge.com/minecraft/mc-mods/antique-atlas-caverns`

## Gallery upload order

| File | Title | Description |
| --- | --- | --- |
| `.github/screenshots/cycle.gif` | Cycle through the cave modes | Caves at Y, All caves, Shallow caves, Deep caves and Surface |
| `.github/screenshots/caves-at-y.png` | Caves at Y | Caves at your feet Y with a ±8 block window; farther levels fade out |
| `.github/screenshots/all-caves.png` | All caves | Every scanned cave in explored chunks projected into one map |
| `.github/screenshots/shallow-caves.png` | Shallow caves | Overview band for Y 1–61 |
| `.github/screenshots/deep-caves.png` | Deep caves | Overview band for Y -63–0 |

## Version fields for 0.1.0

- **Version number:** `0.1.0+1.21.1`
- **Version name:** `Antique Atlas: Caverns 0.1.0+1.21.1`
- **Release channel:** Release (stable)
- **Loaders:** Fabric, Quilt
- **Minecraft versions:** 1.21.1
- **Dependencies:** required — Antique Atlas 4, Surveyor, Fabric API

## Publishing credentials

The Gradle `publishMods` plugin reads credentials from Gradle properties (`~/.gradle/gradle.properties`) or environment variables:

- `modrinth.token` / `MODRINTH_TOKEN` — Modrinth personal access token with `project:write` permission
- `modrinth.projectId` / `MODRINTH_PROJECT_ID` — the ID of the Modrinth project after it is created
- `curseforge.token` / `CURSEFORGE_TOKEN` — CurseForge API token
- `curseforge.projectId` / `CURSEFORGE_PROJECT_ID` — the numeric project ID after the CurseForge project is created
- `github.token` / `GITHUB_TOKEN` / `GH_TOKEN` — GitHub token with contents write access for the GitHub release

Then run:

```bash
./gradlew test build publishMods
```

`publishMods` publishes the remapped jar to Modrinth and CurseForge and creates a GitHub release tagged `v0.1.0`.

> If you paste the README description with `raw.githubusercontent.com` image URLs, the repository must be public, or upload the gallery images separately and use their Modrinth CDN URLs instead.

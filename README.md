# Eclipse (source code)

Source for Eclipse, a client-side Fabric mod for T5 Svens.

## Requirements

- JDK 25
- Internet connection for the first build

## Build

1. Unzip and open a terminal in the `eclipse` folder.
2. Run the build:
   - Windows: `gradlew.bat build`
   - macOS / Linux: `./gradlew build`
3. Find the mod jar in `build/libs/` (not the one ending in `-sources`).

## Install

Put the jar and Fabric API in your `mods` folder. You need Minecraft 26.2 with Fabric Loader 0.19.3 or newer.

## Project layout

| Path | Contents |
| --- | --- |
| `src/main/java/dev/eclipse/core/` | Pure Java: navigation, analysis and learning |
| `src/main/java/dev/eclipse/mc/` | Minecraft code: hunting, movement, camera, menu |
| `src/main/resources/` | Mod metadata and language file |
| `src/test/` | Core self-test |

## Tests

`./build-core.sh` builds and tests the core without Minecraft (needs JDK 21 or newer).

## License

MIT

# Farm & Charm x Little Joys Compatibility

Server-side compatibility addon for Minecraft 1.20.1 / Forge 47.4.29.

## Required mods

- Little Joys 20.1.21 (1.20.1 Forge)
- [Let's Do] Farm & Charm 1.0.14 (1.20.1 Forge)

## Supported crops

Drop Rush recipes are supplied for all seven Farm & Charm crop blocks:

- Barley (mature age 4)
- Corn (mature age 4)
- Lettuce (mature age 3; preserves Farm & Charm's big/giant loot table variants)
- Oat (mature age 5)
- Onion (mature age 4; preserves big/giant loot table variants)
- Strawberry (mature age 5)
- Tomato (mature age 4; both tomato head and body blocks)

Ordinary block-break harvesting uses Little Joys' existing BreakBlockEvent flow and its configured base chance, event duration, and Drop Rush behavior.

Farm & Charm strawberries and tomatoes can also be harvested by right-clicking. This addon detects those ripe interactions on the logical server and invokes Little Joys' existing Drop Rush roll method before Farm & Charm resets the crop age. It does not replace the crop interaction or alter Farm & Charm's actual harvest drops.

The addon is marked server-only (`IGNORE_SERVER_VERSION`); clients do not need this addon installed.

## Build

Requires Java 17 and Gradle 8.8:

```bash
gradle --no-daemon build
```

Output: `build/libs/FarmCharmLittleJoysCompat-1.0.0.jar`

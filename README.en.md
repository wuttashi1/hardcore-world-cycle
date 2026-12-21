![Hardcore World Cycle • WUTSHY](cover.svg)

[Русский](README.md) · **English**

# Hardcore World Cycle

**Fabric 26.2 · Java 25 · Development build**

The entire team shares one pool of lives. When the last life is lost, the server saves the run, verifies a backup and moves the players into a new world. Each run has its own seed and linked Overworld, Nether and End.

[Download 0.4.1-dev](https://github.com/wuttashi1/hardcore-world-cycle/releases/download/v0.4.1-dev/hardcore-world-cycle-0.4.1-dev.jar) · [Checksums](SHA256SUMS.txt) · [Manual test plan](docs/MANUAL-ACCEPTANCE.md)

## Joining a run

An existing player names a totem after a new player and triggers it by surviving lethal damage. The new player joins the whitelist as a protected guest. A verified player then uses a second totem on the guest to admit them to hardcore play.

## Setup

1. Use a dedicated test server with Fabric Loader 0.20.1 or later and Fabric API for Minecraft 26.2. Keep an external backup of all worlds and player data.
2. Stop the server and install a single HWC JAR in `mods`. Remove other world reset mods first.
3. Start the server. An operator can grant the initial admission with `/hwc admission verify <name>`.
4. For optional Discord updates, install Discord Integration Fabric 3.2.0 and set your own channel IDs, server address and Modrinth share link. The [examples](docs) use placeholders. Version 0.4.1 can update the welcome message when the modpack link changes.

## How recovery works

A failed backup stops the transition before the previous dimensions close. Restoring a run covers its dimensions, player progression and standard time and weather. Shared server data and third-party mod state may need separate recovery.

## Build

Place [Discord Integration](https://github.com/ErdbeerbaerLP/DiscordIntegration) in `libs/dcintegration-fabric-MC26.2-3.2.0.jar` for compilation and run `./gradlew build` with JDK 25. The Discord bridge is optional at runtime.

The build passed **33 automated tests**. Verify the complete cycle with players before using a persistent world.

Inspired by [Server Reset On Any Player Death](https://github.com/adotishere/ServerResetOnAnyPlayerDeath). HWC is independently implemented.

---

[WUTSHY · IT portfolio](https://wutshy.vercel.app/connect#hardcore-world-cycle) · [GitHub](https://github.com/wuttashi1)

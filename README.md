# ReplayCraft 3.2.0 for PowerNukkitX

**Maintainer:** [chriz-3656](https://github.com/chriz-3656)  
**Email:** chrizmonsaji@proton.me  
**Discord:** https://discord.gg/GNStfvvdwP  
**Repository:** https://github.com/chriz-3656/ReplayCraft


A native Java port of the ReplayCraft v3.2.0 Bedrock add-on for **PowerNukkitX 3.0.8**.

> ReplayCraft is GPLv3 software by **DarkBlock Gaming** and **Pete9xi**, with the native PowerNukkitX port maintained by **chriz-3656**. This repository contains a native PNX implementation and is not a Bedrock add-on package.

## Community and Support

- GitHub: https://github.com/chriz-3656
- ReplayCraft project: https://github.com/chriz-3656/ReplayCraft
- Discord: https://discord.gg/GNStfvvdwP
- Email: chrizmonsaji@proton.me

## Status

The core plugin compiles successfully with Java 21 and targets PNX plugin API `3.0.0`.

Included:

- Native PNX replay recording and playback
- Replay session state machine
- Player position, rotation, action, equipment, block, damage, item-use, and ambient timelines
- JSON persistence under `plugins/ReplayCraft/data/players/<uuid>.json`
- Replay, preview, settings, timeline, and camera forms
- ReplaySteve/ReplayAlex custom entities
- In-world replay stick controls
- PNX commands and non-colon aliases
- Active-session and database inspection UIs
- Camera position and rotation points
- Spectator/camera flight helpers
- Save, load, delete, reset, and wipe workflows

## Requirements

- PowerNukkitX `3.0.8` or compatible PNX `3.0.x`
- Plugin API `3.0.0`
- Java 21
- Maven 3.9.9 or newer for source builds

## Installation

1. Build `target/ReplayCraft-3.2.0.jar` or download a release artifact.
2. Copy the jar to the PNX server's `plugins/` directory.
3. Start or restart the server.
4. Join the server and run `/rccontrols` or `/rc:controls`.

## Build

Set Java 21 and Maven on `PATH`, then run:

```powershell
$env:JAVA_HOME="C:\path\to\jdk-21"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"
mvn -DskipTests clean package
```

The output is:

```text
target/ReplayCraft-3.2.0.jar
```

The Maven build uses the installed PNX server jar and Bedrock protocol codec for exact local API compatibility. A normal release build can instead resolve PNX dependencies through Maven repositories when available.

## Commands

Both colon and non-colon forms are registered where listed.

| Colon command | Alias | Purpose |
|---|---|---|
| `/rc:controls` | `/rccontrols` | Give Replay/Cinematic sticks |
| `/rc:skin` | `/rcskin` | Open skin setup |
| `/rc:add <true|false>` | `/rcadd` | Add camera point |
| `/rc:pause` | `/rcpause` | Pause recording |
| `/rc:resume` | `/rcresume` | Resume recording |
| `/rc:playbackhud <true|false> [0|1]` | `/rcplaybackhud` | Configure playback HUD |
| `/rc:load <seconds>` | `/rcload` | Load a replay frame |
| `/rc:fly` | `/rcfly` | Enable camera flight |
| `/rc:entityrecording <true|false>` | `/rcentityrecording` | Entity recording setting |
| `/rc:multiplayerrecording <true|false>` | `/rcmultiplayerrecording` | Multiplayer recording setting |
| `/rc:newrecording` | `/rcnewrecording` | Start a new session/build |
| `/rc:previewrecording` | `/rcpreviewrecording` | Preview saved recording |
| `/rc:stopplayback` | `/rcstopplayback` | Stop preview/playback |
| `/rc:save` | `/rcsave` | Save recording |
| `/rc:sessions` | `/rcsessions` | Open session manager (admin) |
| `/rc:environment <day> <weather>` | `/rcenvironment` | Configure world cycles (admin) |
| `/rc:database` | `/rcdatabase` | Open database UI (admin) |
| `/rc:playcustomanimation <prop> <value>` | `/rcplaycustomanimation` | Replay animation debug command (admin) |
| `/rc:listdatabase [id]` | `/rclistdatabase` | Print database entries (admin) |
| `/rc:printsessiondata` | `/rcprintsessiondata` | Print live session data (admin) |
| `/rc:dbdelete <db> <key>` | `/rcdbdelete` | Delete a database entry (admin) |
| `/rc:wipealldatabases` | `/rcwipealldatabases` | Confirmed global wipe (admin) |

## Persistence

Each player's data is stored in:

```text
plugins/ReplayCraft/data/players/<player-uuid>.json
```

Saved builds use keys named `rcData<build name>`. The JSON store replaces Bedrock dynamic-property chunking and keeps settings, skin selections, sessions, and player timelines together.

## PNX API Differences / Known Gaps

The following Bedrock-only concepts have no direct native PNX equivalent and are documented rather than silently mimicking behavior:

- Full Bedrock cinematic toolkit (`cinematic/`): not yet ported.
- Fine-grained Bedrock entity properties such as `rc:*` are not native PNX entity properties.
- `rc:playcustomanimation` can find/spawn a playback entity but cannot apply Bedrock property values through PNX.
- Exact Bedrock 33-type easing curves and camera spline behavior are approximated.
- Ambient entity component cloning is not fully equivalent to Bedrock component copying.
- Bedrock HUD hiding is not a native PNX packet-level implementation.
- Item start/use/charge timing is approximated through PNX projectile, bow, and consume events.
- Hardcore world detection is unavailable in PNX, so `/rc:fly` uses camera/spectator handling rather than the Bedrock hardcore branch.
- Colon command labels depend on PNX command map normalization; non-colon aliases are included as fallback.

## Project Layout

```text
src/main/java/org/replaycraft
├── core/          Recording and world utility helpers
├── engine/        Replay state and playback engine
├── entity/        Replay Steve/Alex entities
├── listener/      PNX event subscriptions
├── model/         Session and recording models
├── persistence/   JSON storage
├── session/       Session lifecycle and database conversion
├── ui/            PNX form menus
└── commands/      Command registration and executors
```

## License

ReplayCraft is licensed under the GNU General Public License v3.0. See `LICENSE`.

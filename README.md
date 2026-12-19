# OpenSMPS-Deck

OpenSMPS-Deck is an open-source music studio for the Sega Mega Drive
(Genesis). You can write a tune, make the instruments and play it back
through **OpenSMPS**, OpenGGF’s implementation of the SMPS sound driver.

How do you write a chord on a sound chip that plays one note per channel?
You give each note a channel of its own. You can see where this starts to
get interesting once you’ve added the bass, drums and a tune!

![Lantern walk in Studio, with two linked melody clips, a bass line and a PSG reply](docs/user-guide/images/lantern-walk.png)

## Play your first song

You’ll need **JDK 25**, **Apache Maven**, **Git** and a desktop with sound.
Run these commands in a terminal.

```sh
git clone https://github.com/raiscan/open-smps-deck.git
cd open-smps-deck
mvn -B -pl studio -am package -DskipTests
java -jar studio/target/opensmpsdeck-studio-0.1.0-SNAPSHOT.jar
```

Press **▶** beside **Lantern walk** on the Start page. Click the song’s
title when you want to edit it. Studio makes you a copy. All six examples
are included in the JAR and you can play and edit them without a ROM,
a recording or an AI tool.

Try changing the third note of the tune. You’ll hear what you did in bar 1
and again in bar 5. The two clips play the same sequence. The
[quick start](docs/user-guide/01-quick-start.md) shows you where to click.

## What can I do with it?

- [Write a part](docs/user-guide/02-tutorial-first-song.md) in the piano
  roll, arrange it on the timeline and [link whole sections](docs/user-guide/08-chains-and-phrases.md).
- Design [YM2612 FM voices](docs/user-guide/04-fm-voice-editor.md),
  [SN76489 PSG envelopes](docs/user-guide/05-psg-envelopes.md) and
  [DAC drums](docs/user-guide/06-dac-samples.md). Keep sounds you like
  in a [local catalogue](docs/user-guide/recipes.md#your-own-instrument-catalogue).
- [Export](docs/user-guide/09-playback-and-export.md) WAV, MP3, VGM, raw S3K
  SMPS, packages, OpenGGF mods and disassembly kits. With your own compatible
  ROM you can [try a song in game](docs/user-guide/14-test-in-game.md).
- [Bring in music](docs/user-guide/10-importing.md) from a Sonic 3 & Knuckles
  cartridge image, a local recording or a Suno download.

## Documentation

The [user guide](docs/user-guide/00-index.md) includes a
[tour of the window](docs/user-guide/03-interface-overview.md),
[shortcuts](docs/user-guide/11-keyboard-reference.md) and a
[glossary](docs/user-guide/13-glossary.md).

- [Studio guide](docs/user-guide/studio.md) covers groups, native commands,
  assets, S3&K import, reconstruction review, live refresh and export.
- [Headless CLI guide](headless/README.md) covers commands and examples for
  reconstruction, validation, compilation and export.
- [External-agent guide](docs/user-guide/agents.md) covers installing the
  skill, connecting MCP and reviewing proposed edits.
- [Mega Drive visualiser](tools/visualiser/README.md) renders 1080p and 4K
  movies with isolated channel scopes and a scrolling score or captured screen.
- [Project format](project-core/README.md) describes the `.smps.json` file
  that Studio, the CLI and agents share.
- [S3K support matrix](docs/architecture/s3k-support.md) records what the
  importer and driver cover.
- The [pinned OpenGGF audio module](openggf-audio/README.md) supplies the
  driver and chip emulators for playback.

## Music from audio, with agents

Agents work directly on project files. Studio automatically refreshes an open
project after a valid external edit when there are no unsaved local changes.
The CLI can validate, compile and render the same project without opening
Studio.

Build an S3K baseline from a local mix with
[stem separation and audio-only reconstruction](headless/README.md#external-stem-separation).
[Suno MIDI and stem downloads](headless/README.md#import-a-suno-download)
are another input. Review the build in Studio or through the CLI before
exporting.

Staged reconstruction can recover fast scale passages and same-pitch
retriggers from mapped stems. Read the ordered pitches and timing with
`reconstruct describe` and check the allocated lane in `report.json`.
See [reconstruction stages](docs/architecture/reconstruction-stages.md#stem-backed-fast-figures)
for evidence and frame placement.

The previous tracker is preserved at the `legacy-final` Git tag.

## Play your music on a Mega Drive

Open an S3K song in Studio and choose **Export… → Mega Drive jukebox ROM
(.gen)**. Load the result in an emulator or on a flash cart. The OpenSMPS
Z80 player and scrolling note display are included, so you can try it
without a game ROM. You can also [put a few songs on one cartridge](headless/README.md#build-a-jukebox-rom).

## License

OpenSMPS-Deck is licensed under the [GNU General Public License v3.0](LICENSE).

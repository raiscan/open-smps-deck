# 14. Test in game

Want a cartridge with just your music on it? [Skip to the jukebox](#build-a-jukebox-rom).
You won't need a game ROM.

Hear your song through the retail Sonic 1, Sonic 2, or Sonic 3 & Knuckles sound driver. Test in
game replaces the title-screen music in a copy of your clean cartridge image.
Start the patched image in a Mega Drive / Genesis emulator or on a flash cart
and wait for the title screen. With Studio's default settings, the title plays
your song and stays on screen instead of starting the idle demo. Start still
enters the game.

## Select a clean ROM

Use a raw, deinterleaved dump from your own cartridge. The ROM library checks
the full image against these revisions.

| Game | Retail revision | Size (bytes) | CRC32 | Test in game |
| --- | --- | ---: | --- | --- |
| `s1` | Sonic 1 World REV01 | 524,288 | `AFE05EEE` | Available |
| `s2` | Sonic 2 World REV01 | 1,048,576 | `7B905383` | Available |
| `s3k` | Sonic 3 & Knuckles (locked-on) | 4,194,304 | `63522553` | Available |

In Studio, open **ROM settings…** and choose **Browse…** next to the game.
The toolbar and Export dialog open the same settings. Package and kit exports
use the same library for their project driver. Test in game uses the
registered clean ROM for the game you select.
**OK** means the dump verified. **Changed on disk** means the saved path is
unreadable or no longer matches the expected revision. Browse again to
select a clean file. **Clear** forgets the path and leaves the file on disk.

With the headless JAR, set `deck_jar` to its path and run:

```sh
java -jar "$deck_jar" rom set s3k "/path/to/locked-on.gen"
java -jar "$deck_jar" rom list
```

Use `rom clear s3k` to remove the setting. `rom-patch --rom PATH` overrides
the saved path for one export.

## Export a ROM, a BPS patch, or both

1. In Studio, choose **Export…**, select the game next to **Test in game…**,
   and click the button once the ROM verifies. Sonic 1 and Sonic 2 take editable
   arrangements. Native S3K projects target S3K.
2. Choose a destination for **Patched ROM**, **BPS patch**, or both.
3. Leave **Skip title demo** on for uninterrupted title-screen listening.
   In Sonic 2 and S3K, **Loop song** is off by default. It requires every channel to reach a
   finite stop on the same tick and rejects unsupported loop or tempo control.
   Sonic 2 leaves unused, immediately stopped channels out of the loop.
4. Review the confirmation and export. The summary shows the music slot,
   compiled size, output paths, and any drum, envelope, or tempo adjustments.

A patched `.gen` image contains copyrighted cartridge data. **Personal use
only. Do not redistribute.** A `.bps` patch is the shareable form. Material
derived from stock assets remains subject to the original rights. The recipient
uses **Apply Patch**, selects the BPS and the same clean ROM revision, and saves
to a new `.gen` file. [Floating IPS](https://github.com/Alcaro/Flips)

From the CLI, use an editable project, a legacy S3K package, or an S1 or S2 portable package.

```sh
java -jar "$deck_jar" rom-patch song.smps.json --out song.s3k.gen --bps song.s3k.bps --no-demo
java -jar "$deck_jar" rom-patch song.smps.json --driver s1 --out song.s1.gen --no-demo
java -jar "$deck_jar" rom-patch song.smps.json --driver s2 --out song.s2.gen --no-demo
java -jar "$deck_jar" rom-patch song.s2.smps.zip --bps song.s2.bps --no-demo
```

The CLI skips the demo only when you pass `--no-demo`. The default title slot
is `0x25` for S3K, `0x8A` for S1, and `0x99` for S2. To test another music
slot from the title screen, pass `--slot ID --title-music`. Existing output files require `--force`.
[CLI and MCP options](../../headless/README.md#test-an-arrangement-in-game)

## Fit the cartridge

- The compiled song has a 32 KB (32,768 byte) limit. S3K uses about 26 KB
  of free fragments in its largest bank. S1 expands the ROM to 1 MiB. S2 expands the ROM to 2 MiB and
  uses a full dedicated music bank. Shorten the song, trim layering, or
  reuse repeated bytecode if it exceeds the available space.
- S3K encodes custom drums as 4-bit DPCM at their original rates and reports
  signal-to-noise ratios when available. S2 maps drums to the closest retail
  sample and rate, which can sound different from the pinned-driver preview.
- S1 installs up to two distinct custom DAC samples at `$84` and `$85`
  when their 4-bit DPCM fits the combined 1,030-byte Z80 budget. Otherwise
  it maps the samples to stock kick, snare, or timpani and reports distances.
  It relocates the PSG envelope table when the song needs new contours and
  reports any normal tempo approximation. Cartridge playback retains retail
  speed-shoes tempo behavior.
- S2 and S3K can approximate PSG volume envelopes with stock contours when
  their space fills. S2 can fit a single new envelope of up to 40 bytes, including
  its hold terminator, or several shorter ones. S2 supports only native
  four-argument modulation commands. S3K custom modulation envelopes require
  an exact stock match.

## Boot the result

- In an emulator, open the patched `.gen` as a regular Mega Drive / Genesis
  game and start from a cold boot. A save state can bypass the startup code
  that installs your song. [Genesis Plus GX documentation](https://docs.libretro.com/library/genesis_plus_gx/)
- On hardware, copy the patched `.gen` to the flash cart's SD card, then
  select it from the cart menu and boot. Follow your cart's instructions
  for compatible SD cards and file systems. [Mega EverDrive Core manual](https://krikzz.com/pub/support/mega-everdrive/core-series/mega-ed-core-manual.pdf)

The project verifies playback in emulators only. Users perform real-hardware
testing on their own equipment.

## Build a jukebox ROM

Open an S3K song in Studio. Choose **Export… → Mega Drive jukebox ROM
(.gen)**, then **Choose output…**. Pick a new filename and load the
result in a Mega Drive emulator. The song starts as soon as you turn
the console on. You'll hear your latest edits even if you haven't saved
the project yet.

For a menu with several songs, build the [headless JAR](../../headless/README.md)
and try two of the examples from the repository root.

```sh
deck_jar=headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar
java -jar "$deck_jar" rom-jukebox songs.gen examples/lantern-walk.smps.json \
  examples/dac-percussion.smps.json --autoplay none
```

Load `songs.gen` in an emulator or put it on a flash cart. Press A to
start the first tune and watch the notes scroll past the playhead. Press
Down to hear the next one. A or C starts it again, Left fades it out,
B stops and Start returns to the list. Leave off `--autoplay none` to
start the first song as soon as the console boots.

The default player is OpenSMPS, our Z80 music driver. Your projects need
to include the sounds they use. Check the music and samples before you
share a build. If you'd like to hear the same songs on the original S&K
driver, add `--driver s3k` to use the locked-on ROM in your library.
That build contains game data and is for personal use only. See the
[headless guide](../../headless/README.md#build-a-jukebox-rom) for the
driver options, sample limits and loops.

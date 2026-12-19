# The OpenSMPS jukebox

[Build a cartridge](../../headless/README.md#build-a-jukebox-rom) with
Studio's **Mega Drive jukebox ROM (.gen)**, `export --format jukebox`
or MCP `project_export` with `format: "jukebox"`. These pass a single
project to the OpenSMPS builder. The file list options below belong to
`rom-jukebox` and MCP `rom_jukebox`. The 68000 runs the menu and draws the
score. The Z80 reads the music and writes to the YM2612 and SN76489.
Disconnect the display and the music carries on playing.

## Which driver?

`Jukebox.Options` makes this decision once for the whole list. With no
driver, game ROM or music slot specified, the export uses OpenSMPS. An
explicit `opensmps` rejects a game ROM or slot. Any of `s3k`, a ROM
path or an explicit slot chooses the [original S&K driver](s3k-jukebox.md).
Existing Java callers supplying `S3kJukebox.Options` keep that behaviour.
The two paths share the project reader, note recorder and file writer.
There is no automatic retry on the other driver. A wrong instrument or
bad pointer needs fixing before you can judge how it sounds.

The standalone path never loads a game image. On an overwrite it checks
the destination against the configured ROM paths to protect those files.
`rom-patch` and Studio's **Test in game** still need the appropriate game.

## From project to music bank

1. `RomPatchInput.loadS3k` compiles editable projects, reads native projects
   or loads S3K packages. Portable packages need an embedded bank and all
   their assets. Stock references have to be materialised first.
2. `OpenSmpsBank` gives an editable song the same numbered bindings a
   native song has. `NativeBankAnalysis.inspectForOpenSmps` walks each
   reachable instruction with its return stack, loop counters and transpose.
   This catches missing voices, branches into operands, wrong-channel
   commands and out-of-range pitches, including in shared phrases.
3. Put the header at offset zero. Copy the reachable bytes in source order,
   leaving room for a phrase that originally preceded the header. Remap the
   track pointers and `F6`, `F7` and `F8` targets using their actual operand
   locations. A 32 KiB import can have several unrelated songs in the gaps.
   Those bytes stay out of the image.
4. A voice table can be local or point into a global bank. Honour the
   starting index of a biased global pointer, copy just the selected 25-byte
   patches in index order, and renumber the `EF` operands. The resulting
   song has no external voice dependency. Walk the new bank again to check
   every pointer and account for every byte.
5. For an explicit `--loop`, prove that the active channels have equal
   durations and a suitable final stop. Turn those stops into jumps and
   move the affected pointers. If an inactive lane shared a rewritten stop
   it gets its own `F2`. Check the result again. Existing loops play without
   this option.
6. `OpenSmpsJukebox` writes the asset directories, sample pages, menu and
   scores. It pads to a power of two, fills in the ROM end and recalculates
   the Mega Drive checksum. The report gives the sizes and SHA-256 hashes.

The accepted subset is shared with Deck preview. For example, Deck limits
nested calls to two and loop counters to indices 0–2, even though the Z80
has extra space for both. The exporter allows up to 48 commands between
timed events, counting jumps and returns. PSG noise uses PSG3. FM1–5 and
the DAC can play together. The DAC uses FM6 and a new hit cuts off the
previous sample. Supported bytecode can still be too busy for one frame.

## Cartridge layout

| File offsets (hex) | Contents |
| --- | --- |
| `000000–00FFFF` | Standalone 68000 front end, vectors and header |
| `010000–017FFF` | `OSDJ` v3 manifest, up to 99 entries, then mailbox writes |
| `018000–019FFF` | Complete 8 KiB Z80 image |
| `01A000–01FFFF` | Software notice and padding |
| `020000` onwards | One 32 KiB music bank per song, sample banks, scores and padding |

A manifest entry is 48 bytes. Its 32-byte title is followed by a play
command, a pointer and count for the initial RAM writes, and a score
pointer. The manifest is big-endian. On this path colliding titles gain
numbered suffixes, keeping local folder names off the menu.

The host writes nine bytes at `1FF2h` in Z80 RAM. They are the music bank
number, song address `8000h` and three directory addresses in order of PSG
volume, modulation and DAC. Each address is a little-endian word. A zero
directory address means there is no table. **Track and branch pointers
are offsets into the song. Directory pointers are addresses in the
`8000h–FFFFh` window.**

An envelope directory uses one word per ID from 1. A DAC record uses six
bytes per note from `81h` for bank, address, byte count and rate. The sample
allocator sorts by descending length, breaking ties by unsigned byte value,
then takes the first bank with enough space. Equal unsigned PCM bytes share
a location even when two hits have different rates. Each sample must fit
in a single 32 KiB bank. Music, assets and scores together must fit in
4 MiB. Reduce the song list if the score would overflow.

## Timing and display

`JukeboxScore` runs the pinned Java sequencer offline. The front end uses
the resulting notes for the display only. It counts music updates from the
play command, including two updates every fifth PAL frame. The maximum
display is 36,000 updates or 32,000 events. The report warns when a score
hits a limit. Native jumps in the music can play indefinitely.

The standalone Z80 reads ahead while the sample bank is selected. It can
then serve the DAC between music operations and adjust its wait to stay
close to the requested sample clock. When both updates in a PAL frame
call for a drum, r5 can play the first attack while it sets up the second
chord. In the one-tick chord test, all 120 FM attacks, 24 noise restarts
and 24 drum starts landed in their intended frames. With moving PSG
parts, changing operator attack rates and the fastest snare all together,
the busiest frame had just 242 Z80 clocks to spare in the CPU test. Slower
cartridge reads pushed three starts late in that variation. A new hit
can still cut the previous drum short.

See the pinned [measurements and limits](https://github.com/raiscan/OpenSMPS-Jukebox/blob/f5fbf2c54b6f54d3e9522a1b3710767106416aa6/standalone/tests/RESULTS.md)
and [host protocol](https://github.com/raiscan/OpenSMPS-Jukebox/blob/f5fbf2c54b6f54d3e9522a1b3710767106416aa6/standalone/spec/host.md).
You can run the [`--play-rom` check](https://github.com/raiscan/OpenSMPS-Jukebox/blob/f5fbf2c54b6f54d3e9522a1b3710767106416aa6/standalone/tests/README.md)
on a Deck-built cartridge.

## Verify or refresh the pin

The [lock file](../../upstream/opensmps-jukebox.lock.json) identifies the
source commit and hashes of the two programs and software notice. A normal
Java build packages the resources and needs neither Python nor an assembler.
The exporter checks the resource hashes before writing a cartridge.

To reproduce them, use a trusted checkout of OpenSMPS-Jukebox at the locked
revision and the assembler tools documented there. Run from the Deck root.

```sh
python3 tools/verify_jukebox.py /path/to/OpenSMPS-Jukebox
```

To take a newer revision, test it upstream first. Run the same command
with `--update` against the clean new checkout, then run it again without
that flag. Review the lock file, bundled binaries and licence together.
Rebuild Deck and test the resulting ROM. The upstream software licence
covers the player. Music, patches and samples supplied by the user have
their own provenance.

# S3K jukebox ROM

`rom-jukebox --driver s3k` builds a 4 MiB image that boots to a song list and
plays songs on the retail S&K Z80 driver. It exists for fast hardware tests,
and it plays the same driver code and tables as the [in-game patch](s3k-rom-patch.md).

The image contains the player's retail driver and sound banks. **Personal use
only. Do not redistribute.** Supplying `--rom` or `--slot` selects this mode
too. Without those options the [OpenSMPS player](opensmps-jukebox.md) is
the default, even when there's a game ROM in the library.

## Sources

- **Front end.** Original 68k code in
  [raiscan/OpenSMPS-Jukebox](https://github.com/raiscan/OpenSMPS-Jukebox),
  built with `lua buildJukebox.lua`. It contains no retail code or data.
  OpenSMPS-Deck ships the built binary as a resource and checks it against
  the SHA-256 in [`upstream/s3k-jukebox.lock.json`](../../upstream/s3k-jukebox.lock.json).
- **Retail data.** The verified locked-on ROM supplies the decompressed driver
  image (`S3kRevision.driverRam`, the bytes `SndDrvInit` loads) and the
  sound banks.

## Layout

| ROM range | Contents |
| --- | --- |
| `000000–00FFFF` | Front end |
| `010000–017FFF` | Manifest: titles, music ID and Z80 RAM write list per song |
| `018000–019FFF` | Driver image, Z80 RAM `0000–1FFF` |
| `0E0000–0FFFFF` | Banks `1C–1F`: SK music, DAC bank 1, SFX and SEGA PCM |
| `2C8000–2DFFFF` | Banks `59–5B`: S3 music |
| `2E8000–2F7FFF` | Banks `5D–5E`: S3 DAC banks |
| everything else from `01A000` | Songs, per-song DAC banks, then note view scores |

Every retail sound bank stays at its retail address. The driver's bank and
pointer tables then resolve exactly as in the game, and so do stock DAC
samples, SFX and global voices.

## Songs

`S3kSongBuild` is shared with the in-game patch. It runs the same layout,
loop rewrite, global-voice check, DAC and PSG envelope mapping, and song
placement, and it returns the Z80 RAM writes that install the song in its
music ID slot. The patch writes them through its driver-init stub, and the
jukebox stores them in the manifest.

Each S3K DAC bank starts with a note pointer table that the driver reads
through the bank window. The in-game patch must use spare space in bank
`5B`. The jukebox gives each song with its own samples an empty 32 KB bank
and points the song's free DAC notes at it. Songs never compete for DAC notes
or space. Each song must still fit in one 32 KB bank.

## Playback

For each play, the front end does the following:

1. Request the Z80 bus and copy the driver image to Z80 RAM.
2. Set `zPalFlag` on a 50 Hz console, as `SndDrvInit` does.
3. Apply the song's writes, reset the Z80 and release the bus. The driver's
   `zInitAudioDriver` silences every channel.
4. Eight frames later, write the music ID to `zMusicNumber`, as `Play_Music` does.

B reloads the driver with no song.

## Note view

While a song plays, the front end scrolls the song's notes past a playhead,
Mario Paint style. FM, PSG and noise channels each have their own icon and
colour, notes sit on a grand staff with sharp signs, held notes trail a line,
and drums share a lane below the staff. A legend names each channel's
current note.

`JukeboxScore` builds each song's score with the pinned sequencer, one driver
update at a time, so every event carries the driver update that starts it.
The view scrolls a whole number of pixels, 1 to 4, every driver update, so
every frame moves the same distance and the scroll never judders. Each note
sits at its exact update, with no quantising. The exporter picks the slowest
speed that spreads the median gap between the song's onsets across 12
pixels; an icon is 8 wide. Scores go into free space
after every song is placed, so they never take a bank a song needs. A song
whose score does not fit plays without a note view, with a warning.

The front end needs no Z80 bus access during playback. VInt counts driver
updates as the driver does, including the PAL double update, starting when
the front end writes the music ID. An emulator check placed each drum onset
one frame after the matching update, so the view draws one update ahead to
match what you hear. The score covers the first pass of the song; with
`--loop` the view goes blank after the first pass.

Songs with the same project name gain the nearest folder that tells them
apart, as in `ouse - neon`.

The front end's
[README](https://github.com/raiscan/OpenSMPS-Jukebox/blob/main/Jukebox/README.md)
documents the manifest format.

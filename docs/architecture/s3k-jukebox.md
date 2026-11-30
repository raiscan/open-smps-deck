# S3K jukebox ROM

`rom-jukebox` builds a standalone 4 MiB image that boots to a song list and
plays songs on the retail S&K Z80 driver. It exists for fast hardware tests,
and it plays the same driver code and tables as the [in-game patch](s3k-rom-patch.md).

The image contains the player's retail driver and sound banks. **Personal use
only. Do not redistribute.**

## Sources

- **Front end.** Original 68k code in the `jukebox` branch of the
  [skdisasm fork](https://github.com/raiscan/skdisasm/tree/jukebox/Jukebox),
  built with `lua buildJukebox.lua`. It contains no retail code or data.
  OpenSMPSDeck ships the built binary as a resource and checks it against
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
| everything else from `01A000` | Songs and per-song DAC banks |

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

B reloads the driver with no song. The fork's
[README](https://github.com/raiscan/skdisasm/blob/jukebox/Jukebox/README.md)
documents the manifest format.

# Playback and export

If you’ve got to the point where you want someone else to hear your
song, you’ve got a few options. The easiest is to send them a WAV. They
won’t need Studio, an emulator or a Mega Drive.

## Save a listening copy

1. Open **Start → DAC percussion**. Click **Play** and let it get to the
   end of the first bar.
2. Click **Stop**, then **Export…** and choose **WAV audio**.
3. Leave **Master to −14 LUFS** ticked and **Separate channel stems**
   unticked. Click **Choose output…** and pick a new filename.

Open the file in your usual music player. You’ll hear the whole song,
including anything you had muted. Solo, mute and the bit you were
looping on the ruler are for listening while you work.

WAV and MP3 export use `ffmpeg`. If Studio can’t find it, check it’s on
your `PATH` and restart Studio. The [command line example
below](#a-wav-without-ffmpeg) can also write an unmastered WAV on its own.

## Listening in Studio

For an arrangement, **Play** starts at the playhead. Click the ruler to
move it, or right-click the timeline and choose **Play from here**. Drag
along the ruler with **Shift** held down to loop a phrase. **Space**
starts and stops playback when you’re working on the timeline.

Click **S** on FM1 and then FM3. You can now hear the tune and the bass
together. **M** silences a lane, even if you’ve also soloed it. The DAC
uses the output of FM6, so the other five FM channels are available
while the drums are playing.

The desktop player uses OpenSMPS, OpenGGF’s implementation of the sound
driver. When you edit an arrangement, Studio stops playback so you can
hear the change next time you play. A reconstruction can keep playing
while its replacement is being built. See [listening during a
rebuild](studio.md#listen-and-export).

If the tune’s too quick or slow, go to **Song settings…** and change
the native tempo. Changing **Ticks per beat** moves the grid lines. The
notes you’ve already written are still the same number of ticks long.
See [project types and timing](12-smps-modes.md) for the different
drivers.

## Which format do I want?

Studio offers the formats supported by the open project.

| I want to… | Choose | What you get |
| --- | --- | --- |
| Listen or edit the recording | **WAV audio** | 48 kHz stereo 16-bit PCM |
| Send a smaller listening copy | **MP3 audio** | Stereo MP3, using `libmp3lame` in `ffmpeg` |
| Play it in a VGM player | **VGM 1.71** | A log of writes to the YM2612 and SN76489 with a loop point where detected |
| Put a self-contained FM and PSG track into an S3&K driver | **Raw S3K SMPS** | A `.bin` track with local FM voices |
| Keep the track, envelopes and drum samples together | **SMPS package** | A `.smps.zip` with the native S3&K bank, asset bindings and project source |
| Refer to stock instruments in someone’s own cartridge image | **Portable SMPS package** | A `.smps.zip` with references for eligible stock assets |
| Replace a song in OpenGGF | **OpenGGF mod** | A `.jar` for the selected music IDs, entered as decimal numbers separated by commas |
| Build it into a disassembly | **Disassembly kit** | SMPS2ASM source for the corresponding `s1disasm`, `s2disasm` or `skdisasm` build |

Try **Raw S3K SMPS** on *Lantern walk*, then on *DAC percussion*. The
second one will refuse to export that way. The driver needs to know
where to find those samples and envelopes, and the track on its own
can’t supply them. Choose **SMPS package** for that one.

For an edited retail bank you can choose **Store changes as a retail song
patch** on a portable export. This stores the differences against the
matching ROM and leaves out the project source. Keep your original
`.smps.json` for editing. **Candescence** uses the S3&K driver rules
but has no retail target for a mod or disassembly kit.

## Send someone just the bit you’re working on

Choose WAV or MP3 and tick **Limit to a span**. Try **Start (seconds)**
`2`, **End (seconds)** `6` and **Fade out (seconds)** `1`. That gives
you four seconds, with a fade over the last one. The times are measured
from the start of the project and rounded to playback frames.

Open **Evening clock** for an example with a native loop. **Native loop
count** lets you record between 1 and 99 passes of a detected loop,
within the ten-minute playback limit.

## Keep the backing parts in the background

If you’ve just spent an hour getting a quiet echo to sit behind the
lead, you probably don’t want to turn them both up to the same level
when you export them.

- For a **listening copy**, leave **Master to −14 LUFS** on. The
  exporter measures the whole span after any fade, removes DC and
  applies a fixed gain. Peak limiting keeps it below −1 dBTP. A
  particularly loud transient can leave the result below the loudness
  target.
- For **individual channels** you’re going to mix together, choose
  **WAV audio → Separate channel stems** and turn **Master to −14 LUFS**
  off. Otherwise each file gets mastered independently. You’ll get a new
  folder with FM1 to FM5, PSG1 to PSG3, Noise and DAC. **Bundle stems in
  a ZIP** puts the ten files into one archive.

## From the command line

Build the [headless JAR](../../headless/README.md) first. Run these from
the repository root in a POSIX shell. Use a fresh output name if you’ve
already run an example.

```sh
CLI=headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar
mkdir -p work
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-percussion.wav --format wav --json
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-excerpt.mp3 \
  --format mp3 --start 2 --end 6 --fade 1 --json
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-stems \
  --format wav --stems --loudness off --json
```

The JSON report includes `inputLufs`, `outputLufs`, `gainDb` and
`maxLimiterReductionDb` for mastered audio. Here’s how to get the VGM,
the package with its drums and two passes of *Evening clock*.

```sh
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-percussion.vgm --format vgm
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-percussion.smps.zip --format package
java -jar "$CLI" export examples/native-evening-clock.smps.json work/evening-2loops.wav \
  --format wav --loops 2 --json
```

For a quick listen to just PSG1, this starts two seconds into the song.
*Fireflies* comes in another two seconds later.

```sh
java -jar "$CLI" render-project examples/voices-and-envelopes.smps.json work/psg-solo.wav \
  --solo PSG1 --start 2 --end 8 --loudness -14 --json
```

You can try these three exports with the self-contained *Lantern walk*
project and no ROM.

```sh
java -jar "$CLI" export examples/lantern-walk.smps.json work/lantern-walk.bin --format smps
java -jar "$CLI" export examples/lantern-walk.smps.json work/lantern-portable.smps.zip --format portable
java -jar "$CLI" export examples/lantern-walk.smps.json work/lantern-disasm.zip --format disasm
```

### A WAV without ffmpeg

`render-project` defaults to 120 frames, or two seconds. Ask for 1,700
frames to hear the whole of this example with a little space at the end.
The raw WAV needs no external encoder.

```sh
java -jar "$CLI" render-project examples/lantern-walk.smps.json work/lantern-raw.wav --frames 1700
```

See the [CLI export reference](../../headless/README.md#export-project-output)
for the remaining options.

## Test in game

To try the song through the original driver, add your own verified image
under **ROM settings…** and choose **Export… → Test in game…**. You can
write a patched image for your own use or a BPS patch to apply to the
matching revision. Check what’s in the patch before distributing it.

For a self-contained package that doesn’t use stock assets, clear **Use
ROM for stock assets** where offered. **Use another ROM for this export…**
selects an image for one export without changing the saved library.

[Testing in game](14-test-in-game.md) covers ROM revisions, free space,
replacement slots and the differences between the three games.

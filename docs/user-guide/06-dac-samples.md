# DAC samples

Open **Start → DAC percussion**. Click **S** on the **DAC** lane and
play the first couple of bars. There are only two recordings in the
kit, *Soft kick* and *Brush snare*.

Double-click *Walking drums*. The piano roll’s been replaced by **DAC
hits**. Each row is a sample. The little diamonds tell the driver when
to start playing it. You can give the editor a hundred different drum
patterns, but the Mega Drive still only has the one DAC.

## What happens when two hits overlap?

The first snare is at tick 12. In the **DAC hits** toolbar type `13`
into **Tick**, choose *Soft kick* under **Sample** and click **Add hit**.
Play the bar. Now undo it with **Ctrl+Z** or **Cmd+Z** and listen again.

At this tempo there’s about 67 ms between the two hits. The snare lasts
about 150 ms, so you’ve just chopped off over half of it. It’s quite
useful if you want to stop a cymbal dead. It’s a bit of a pain if you
want a kick and a snare on the same beat.

The **DAC** (digital-to-analogue converter) takes over the output of
FM6 while it’s in use. FM1 to FM5 carry on playing. If you need both
drums at once, you can mix them into one sample before importing it,
or try making one of the sounds with [PSG noise](05-psg-envelopes.md).
Putting two hits on different rows still gives you one DAC.

## Add a tom without recording one

1. Click **Voices & assets → DAC samples**. Select *Soft kick* and click
   **Duplicate**. This gives you the same recording with a separate rate.
2. Call the copy `High tom`. Change **Rate (hex)** from `0C` to `08` and
   click **Apply sample**. Watch the speed under the waveform.
3. Double-click *Walking drums* again. Set **Tick** to `42`, select
   *High tom* and click **Add hit**.
4. Listen just after the second snare. The tick 42 hit’s in all eight
   bars because the sequence is 48 ticks long and the clip repeats it.
   The original kick is still at ticks 0, 24 and 33.

Now try [adding a lower tom as well](recipes.md#get-three-drums-out-of-one).

## Why does a smaller number play faster?

This number tells the S3&K driver how long to wait between samples.
It’s in hex. If you halve the delay byte you won’t quite double the
pitch, as the Z80’s got other work to do between those waits. And
there’s one particularly entertaining exception. `00` makes the counter
go all the way round, so it’s the slowest of the lot.

| Rate in hex | Approximate playback rate | Example |
| --- | ---: | --- |
| `01` | 24,104.7 Hz | Fastest |
| `08` | 14,945.9 Hz | Our high tom |
| `0C` | 12,279.7 Hz | Both original drums |
| `0E` | 11,274.2 Hz | The same kick in *Evening clock* |
| `14` | 9,050.7 Hz | Lower tom |
| `00` | 1,033.5 Hz | Slowest |

Slowing a recording down makes it lower *and* longer. Check the next
hit in the pattern before you decide you’ve lost the end of a sample.
Transposing the notes in a song won’t retune the drums.

## Writing a drum part from scratch

Click **+ New sequence**, give it a name, choose **DAC** for **Channel
type** and click **OK**. Drag it onto the DAC lane or use **+ Place on
timeline**. Drag the clip’s right edge to repeat or trim the pattern.

- Double-click a sample row to add a hit on the grid. It snaps to a
  quarter of a beat, with a minimum of one tick.
- Click a diamond to see its **Tick** and **Sample**. Change either and
  use **Apply hit** to move that hit. **Add hit** places another one.
- **Delete hit** removes the selected trigger. **Delete** and
  **Backspace** work with the grid focused.
- **Edit sample…** takes you to the recording. Changing it affects every
  hit that uses it. Check the linked hit count under the waveform.

## Importing your own drums

In **Voices & assets → DAC samples** click **Import WAV / PCM…**.

| File | What Studio expects |
| --- | --- |
| WAV | Uncompressed 8-bit or 16-bit PCM, mono or stereo, up to 16 MiB. Studio mixes stereo to mono, converts to unsigned 8-bit PCM and resamples to a nearby native rate. |
| Raw PCM (`.pcm` or `.bin`) | Unsigned 8-bit mono data without a header. Studio starts at rate `0C`. |

Use **Replace audio…** if you want to keep the existing hits. Check the
waveform and rate, then click **Apply sample**. **Reload sample** puts
an unapplied draft back the way it was. **Delete unused** becomes
available once nothing points at the sample.

The project limits are 95 samples, 65,535 PCM bytes per sample and
512 KiB of decoded PCM in total. A particular cartridge can have much
less space. Trim silence before importing and [check the ROM
export](14-test-in-game.md) early if that’s where you want to play it.
If a drum’s too quiet in the mix, check the level of the recording and
the volume of the other parts.

## Drum sources in headless reconstruction

Sonic 1 and Sonic 2 reconstructions use the game's stock drum kit by
default. Register your clean ROM with `rom set s1 PATH` or `rom set s2 PATH`.
Studio plays each selected drum at its cartridge rate. Portable packages
use stock references, which are resolved from a local ROM.

Use `reconstruct run … --drum-kit custom --drum-source MODE --stem 2=drums.wav`
to fit custom PCM against an isolated drum stem. S3K already defaults to
catalogue PCM, so it can omit `--drum-kit custom`. Test in game reports
approximations when a custom sample needs DPCM quantisation or a stock
substitute. Replace `2` with the MIDI percussion part ID.
The stem and mix must share a source clock. With steady tempo enabled, the
matcher stretches the drum reference with the mix's alignment and measures
the hits on the project clock.

- `catalogue` is the default. It compares several hits per MIDI drum class
  using spectral bands, onset and decay envelopes, noisiness, and low drum
  pitch when measurable. It searches nearby native DAC rates for each sound
  and favours close alternatives for classes that would share the same sample.
  Known kick and snare families provide a preference when another drum is
  audible in the probe. When a mixed reference has insufficient isolated
  hits, the report records use of the legacy source-clock vote.
- `sliced` extracts a one-shot from the best isolated hit on the supplied stem.
  It trims the tail and converts the sample to unsigned 8-bit PCM at the selected
  driver's DAC rate. It uses the catalogue when a class has no usable stem excerpt.
- `auto` uses a slice when the catalogue fit is weak and a stem slice is
  available. The report records the chosen source, catalogue distance,
  compared hits, and alternative samples per class.

Each choice plays through the single DAC lane. Simultaneous-hit and
tail-protection limits apply to both stock and custom kits. With mapped
drum and instrument stems, stock-kit balance adjusts tonal lane volumes
around the fixed DAC level.

Next, [export a mix or individual channels](09-playback-and-export.md).

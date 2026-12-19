# Which SMPS driver am I writing for?

If you’ve clicked **New** or opened *Lantern walk*, you’re writing for
**Sonic 3 & Knuckles**, usually shortened to **S3K**. If you’re just
starting out, you can leave it there.

SMPS is a family of sound drivers. The music for two games can use the
same chips and still be quite different to play back. One fairly important
example is what happens when you turn the tempo up.

## Try this with Lantern walk

1. Open **Start → Lantern walk**. The inspector shows about **75 BPM**.
2. Choose **Song settings…** and turn the native tempo delay down from
   `192` to `176`. Leave **Ticks per beat** at `12` and click **OK**.
3. Play the tune. It’s quicker! The inspector now reads about **93.8 BPM**.
   Undo with **Ctrl+Z** or **Cmd+Z**.

The S3K tempo byte tells the driver how often to *delay* a tick.
At `192`, 15 ticks go by each second. At `176` it’s 18.75. There are 12
ticks in a beat in this song, so `18.75 × 60 ÷ 12` gives us 93.75 BPM.

Changing **Ticks per beat** changes how Studio counts and draws the beats.
It leaves the lengths of existing notes alone. To speed up a tune you’ve
already written, change the tempo.

## Driver clocks

The table uses decimal values and the 60 Hz clock in OpenSMPS-Deck. These
are averages. Individual ticks still land on driver frames.

| Clock | Native tempo | Ticks per second for tempo `t` | A bigger number plays… |
| --- | --- | --- | --- |
| Sonic 1 | 2–255 | `60 × (t − 1) ÷ t` | Faster |
| Sonic 2 | 1–255 | `60 × t ÷ 256` | Faster |
| Sonic 3 & Knuckles | 0–255 | `60 × (256 − t) ÷ 256` | Slower |
| Candescence | 0–255 | Same as S3K | Slower |

**Song settings…** tells you which clock you’re editing. An older project
without a separate `nativeTempo` uses the S3K delay clock. For the exact
frame calculations, see [TargetClock](../../project-core/src/main/java/com/opensmpsdeck/project/TargetClock.java).

## What else changes?

- **Pitches.** Studio accepts MIDI pitches 12–106 on FM. On PSG the range is
  45–117 for S3K and 48–116 for Sonic 1 and 2.
- **Voice volume.** S3K uses flags in each FM voice to decide which operators
  respond to the channel’s volume. Sonic 1 and 2 use the algorithm to pick
  the carriers. This matters if you’ve designed a voice that gets brighter
  as it gets louder.
- **Envelopes and effects.** The classic drivers have different envelope
  rules. An S3K modulation envelope, for instance, won’t transfer unchanged.
  Check the [driver profiles](../../project-core/src/main/java/com/opensmpsdeck/project/TargetProfile.java).
- **Samples.** A rate byte depends on the driver’s playback routine. Check the
  pitch and duration on the target you’re using, especially with tuned drums.

## Picking a destination

For a [reconstruction](10-importing.md), choose **Target game** before
building. The project carries that choice through to export. Studio’s
**Import S3&K…** reads the locked-on game. The other game options in
**ROM settings…** are useful for testing and export.

Candescence projects keep their own target name and currently use the S3K
rules. They support portable packages. To try one in game, preview it
through S3K. OpenGGF mods and disassembly kits use retail game targets.

You can [export audio](09-playback-and-export.md) from any of the bundled
examples without a cartridge. [Test in game](14-test-in-game.md) needs
your own compatible dump.

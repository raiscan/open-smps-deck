# Write your first song

This tutorial turns the example song, *Lantern walk*, into a piece of your
own. By the end you'll have written a new PSG part that answers the existing
one, given the song a proper ending, changed a voice and the tempo, and
exported a WAV. You can do the whole thing with the examples in the Studio
JAR. You don’t need a ROM or any AI tools.

Allow about 45 minutes. Each step says what to click, what you should hear
and how to back out if you don't like the result.

## Before you start

Open **Start → Lantern walk**. If this is your first visit, the
[quick start](01-quick-start.md) will get you there. If you changed the G
to an A, keep it. The steps below work either way.

On a short screen, double-click a clip or a sequence to show its notes in
**Editor**. Switch back to **Arrangement** for the timeline. If you see
both at once, you can drag the divider between them.

## What’s a clip?

- A **sequence** is a reusable piece of music, such as a melody or a bass
  figure. Sequences are listed under **SEQUENCES** on the left.
- A **clip** is one placement of a sequence on the timeline. Several clips can
  play the same sequence. They're *linked*, so editing the sequence's notes
  changes every clip that uses it.
- A **lane** is a hardware channel. **FM1** to **FM5** are the YM2612's FM
  channels, **PSG1** to **PSG3** are the SN76489's square-wave channels and
  **DAC** plays samples. Each lane plays one note at a time.
- A **tick** is Studio's unit of time. Lantern walk has 12 ticks to a beat and 48
  to a bar, so bar 1 starts at tick 0, bar 3 at tick 96, bar 5 at 192 and
  bar 9 at 384.

**Ctrl+Z** undoes any edit in this tutorial and **Ctrl+Shift+Z** redoes it.
Use **Cmd** instead of **Ctrl** on macOS.

## 1. Listen to what's there

Press **Space** to play the whole song, then look at what's playing.

| Lane | Clips | Voice | What you hear |
| --- | --- | --- | --- |
| FM1 | *Lantern / A*, *Lantern / B*, *A*, *B* | *Glass keys* | The melody, in two-bar phrases |
| FM3 | One *Stepping stones* clip | *Round bass* | The bass, a note every two beats |
| PSG1 | Three *Fireflies* clips | PSG tone | Three high notes climbing C–E–G, in bars 2, 4, 6, 7 and 8 |

The ruler above the lanes counts bars, with smaller marks for the beats. The
bass is one clip that repeats its two-bar sequence four times. The thin lines
inside the clip mark each repeat. The last *Fireflies* clip does the same
thing, playing its one-bar sequence three times.

Click a clip and look at the **CLIP INSPECTOR** on the right. Its first line
reads `≈ 75.0 BPM · native delay 192`. The second gives the ticks per beat.
Under those, **START TICK** and **LENGTH IN TICKS** say exactly where the clip
sits and how long it runs.

## 2. Hear one part at a time

Each lane has an **S** (solo) and an **M** (mute) beside its name.

1. Click **S** on **FM3**. It lights up. Press **Space** to hear just the
   bass.
2. Click **S** on **FM3** again to turn it off, then click **M** on **FM1**.
   Now you hear everything except the melody.
3. Click **M** on **FM1** again before you carry on.

Solo and mute only change what you hear in Studio. They aren't saved with the
song, and exports always include every lane.

## 3. Reshape the melody

You can change notes by dragging them or by typing their values. Both edit the
sequence, so every linked clip follows.

1. Double-click the first *Lantern / A* clip on **FM1**. Its six notes fill the piano
   roll below the timeline.
2. Click the note that starts on beat 3. If it's still a G5, press **=** twice
   to raise it to an A5. Each press is one semitone, and **Shift** makes it an
   octave, so leave Shift alone.
3. Back on the timeline, double-click the first *Lantern / B* clip, in bar 3. Its last note, a G4 on
   beat 7, stops half a beat before the end of the phrase.
4. Drag that note's right edge to the **9** in the piano roll's ruler, which
   marks the end of the phrase, or type `24` in **Length** and click
   **Apply note**. The note now lasts two full beats.

Play from bar 3. The B phrase now holds its last G until the A
phrase comes back in bar 5. Drag a note's middle to move it in time or pitch
instead. The note snaps to a quarter of a beat.

## 4. Write a reply

*Fireflies* climbs C–E–G in bars 2, 4, 6, 7 and 8. You'll write a new part that
falls G–E–C in bars 1, 3 and 5, so the two answer each other.

1. Under **SEQUENCES**, click **+ New sequence**.
2. Type `Reply` as the **Name**, set **Channel type** to **PSG** and click
   **OK**. *Reply* appears in the list as `PSG / 48 ticks / 0 notes`. That’s one bar,
   ready for notes.
3. Double-click *Reply* in the list. In the empty piano roll, double-click a little to the right of its **2**. A
   short note appears and its fields open under the roll.
4. Set **Tick** to `12`, **Length** to `6` and **MIDI pitch** to `91`, then
   click **Apply note**. That's a G6 on beat 2.
5. Double-click again, near beat 3, and set `24`, `6` and `88` (E6). Click
   **Apply note**.
6. Double-click near beat 4 and set `36`, `6` and `84` (C6). Click
   **Apply note**.

*Reply* now reads `PSG / 48 ticks / 3 notes`. The exact numbers matter less
than the shape. You can drag notes into place too. If two notes
overlap, Studio refuses the edit and says why in the status bar.

## 5. Place the reply

A sequence makes no sound until it has a clip on the timeline. *Reply* goes on
**PSG2**, so it doesn't collide with *Fireflies* on PSG1.

1. Scroll the timeline down until you can see **PSG2**, then click an empty
   spot on the PSG2 lane. Studio highlights it as the selected lane.
2. With *Reply* selected under **SEQUENCES**, click **+ Place on timeline**.
   A clip appears at the start of PSG2, in bar 1.
3. Click **+ Place on timeline** again. The new clip lands straight after the
   first one, in bar 2. In the inspector, change **START TICK** to `96` and
   click **Apply clip changes**. It moves to bar 3.
4. Click **+ Place on timeline** once more, set **START TICK** to `192` and
   click **Apply clip changes**. That's bar 5.

You can also drag *Reply* from **SEQUENCES** straight onto a lane. Drops snap
to a quarter of a beat, so use **START TICK** when you want a clip exactly on
the bar.

Play from the start. *Reply* falls in bars 1, 3 and 5, and
*Fireflies* climbs in bars 2 and 4. *Reply* is a bit louder than *Fireflies*
for now. You'll balance that in step 7.

## 6. Give the song an ending

Lantern walk finishes on *Lantern / B*, which ends on a G and sounds as if
it wants to go round again. One more *Lantern / A* brings the melody home to
the C it started on.

1. Click the last clip on **FM1**, *Lantern / B* in bar 7, so that FM1 is the
   selected lane.
2. Click *Lantern / A* under **SEQUENCES**, then click **+ Place on timeline**.
   Studio adds it after the last clip on FM1, at bar 9.
3. The bass now stops two bars early. Click the *Stepping stones* clip on
   **FM3**, change **LENGTH IN TICKS** from `384` to `480` and click
   **Apply clip changes**. The inspector shows `5.00 repetitions`. You can
   also drag the clip's right edge to the bar 11 line.
4. For a last echo, click one of the *Reply* clips, click
   **+ Place on timeline**, then set the new clip's **START TICK** to `384`.
   Click **Apply clip changes**. It falls into the final phrase in bar 9.

Listen again. The song now runs ten bars and the melody ends on a held C in bar
10. Clips can stretch to any length, so a clip can also stop partway
through its sequence.

## 7. Change the sound

Each sequence has its own voice and volume. You'll find them under
**Commands**, in the **LINKED SOURCE SETTINGS** section.

### Balance the reply

1. Click one of the *Reply* clips, then the **Commands** tab under the
   timeline.
2. **Volume (0–127)** reads `100`. *Fireflies* uses `76`. Change it to `76`
   and click **Apply source**. Every *Reply* clip gets quieter together.

### Try a different bass voice

1. Click the *Stepping stones* clip and open **Commands**.
2. Change **Source voice** from *Round bass* to *Glass keys* and click
   **Apply source**. Play the song. The same bass notes now use the lead's
   voice. Keep it, or press **Ctrl+Z** to go back to *Round bass*.

### Change the tempo

1. Click **Song settings…**.
2. The tempo box is labelled
   `Native S3K tempo delay (0–255; larger is slower)`. That’s the driver’s
   tempo byte. *Lower* numbers play faster. Change `192`
   to `176` and click **OK**.
3. The inspector's first line now reads `≈ 93.8 BPM · native delay 176`.

Try a few values. Any edit stops playback, so press **Space** to hear each
one. If you'd like to design voices of your own, see
[FM voices](04-fm-voice-editor.md).

## 8. Save, and keep versions

Press **Ctrl+S** or click **Save**. The file line under the song name goes
from `UNSAVED` back to `LIVE · lantern-walk.smps.json — Saved`.

To keep a snapshot before a bigger change, use **Save as…** and name a new
file, such as `my-first-song-v2.smps.json`. Studio writes the song as it is
now to the new file and carries on editing *that* file. The old file keeps
whatever you last saved there.

If you close Studio with unsaved edits, it asks whether to **Save**,
**Discard local edits** or cancel.

## 9. Export a WAV

1. Click **Export…**. **Format** starts on **WAV audio**.
2. Leave the defaults for a full mix, or change any of these options.
   - **Limit to a span** exports only the **Start (seconds)** to
     **End (seconds)** range.
   - **Fade out (seconds)** fades the end of the export.
   - **Separate channel stems** writes one file per channel into a new
     folder. Add **Bundle stems in a ZIP** to get a single ZIP instead.
   - **Master to −14 LUFS** is on by default and makes a listening copy.
     Clear it for the raw chip level.
3. Click **Choose output…** and name a new file.

The status bar says `Exported` followed by the file name. Studio uses ffmpeg
for WAV and MP3, so install it if the export fails with an ffmpeg error.
The CLI can render a raw WAV without FFmpeg. These examples use the
default copy in a Linux or macOS shell. Save first and change the path if
you used **Save as…**.

```sh
java -jar headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar render-project \
  ~/.local/share/opensmpsdeck/examples/lantern-walk.smps.json ~/my-first-song.wav --frames 2100
```

`--frames` counts 60 frames a second. 2100 frames, 35 seconds, covers the
ten-bar version at either tempo. Raise it for a longer song. With ffmpeg
installed, the CLI's `export` command makes the same mastered WAV as Studio
and works out the length for you.

```sh
java -jar headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar export \
  ~/.local/share/opensmpsdeck/examples/lantern-walk.smps.json ~/my-first-song-mastered.wav --format wav
```

## When something goes wrong

Studio explains a refused edit in the status bar at the bottom left, usually
starting `Could not apply:`. Nothing changes when an edit is refused.

| Message or problem | What it means |
| --- | --- |
| `… overlaps another clip …` | Clips on one lane can't overlap. Move one, shorten it or use another lane. |
| `… lane type must match sequence type …` | FM sequences go on FM lanes, PSG sequences on PSG lanes and DAC sequences on the DAC lane. |
| `… overlaps another note; source sequences are monophonic` | A sequence plays one note at a time. Shorten or move the earlier note, or put the other note in a sequence on another lane. |
| `… must end within sequence length …` | A note can't run past the end of its sequence. |
| `Transpose refused · …` | Keep MIDI pitches within 12–106 for FM and 45–117 for PSG in this song. |
| `The placement is outdated…` | The song changed after you selected the clip. Click it again and re-enter the values. |
| A clip didn't land exactly where you dropped it | Drops snap to a quarter of a beat. Type the exact **START TICK**. |
| A part has gone quiet | Check the lane's **S** and **M**. A solo on any lane silences the others. |
| `CONFLICT` in the file line | Another program changed the file while you had unsaved edits. Click **Reload with recovery**. Studio writes your version to a recovery file beside it, then opens the version on disk. |
| `INVALID FILE` in the file line | The file on disk isn't a valid project, perhaps because something is part-way through writing it. Studio keeps showing the last valid version and picks up the file again once it's fixed. |

Undo a change with **Ctrl+Z**. To keep your experiment and start again,
save it, then choose **Start → New copy** beside *Lantern walk*.

## Where next

- The other [examples](00-index.md#which-example-should-i-open) build on Lantern walk with
  driver commands, envelopes and drums. Open a copy of each.
- [FM voices](04-fm-voice-editor.md), [PSG envelopes](05-psg-envelopes.md)
  and [DAC samples](06-dac-samples.md) cover the sound design.
- [Recipes](recipes.md) has short worked examples for common jobs.
- [Playback and export](09-playback-and-export.md) covers listening, looping
  and every export format.
- [Groups](studio.md#group-clips-into-a-sequence) turn a set of clips into a
  reusable section, such as a verse or chorus.
- [Test in game](14-test-in-game.md) plays your song on the Sonic 3 &
  Knuckles title screen, using your own clean ROM.
- Start a song from nothing with **New**. Studio asks where to save it, then
  opens an empty project with the two Lantern walk voices, so you can add FM
  sequences straight away.

# Things to try with the examples

What happens if you give the tune the bass guitar’s instrument? What
happens if you play the kick drum a bit too fast? I find it much easier
to get my head round these things when I can hear the difference.

Pick a song on **Start**. You get your own copy, so you can make quite a
mess of it and still go back for a **New copy**. You can do all of this
without a ROM. If the window’s short, **Arrangement** and **Editor**
share the same space. Double-click a clip to get to its editor.

## Give the piano a bit more bite

1. Open **Voices and envelopes**. Solo **FM1** with **S**. Play the first
   four bars. The two phrases use the same instrument, *Glass keys*.
2. Go to **Voices & assets → FM voices**, select *Glass keys* and click
   **Duplicate**. Call the copy `Bright keys` and click **Apply voice**.
3. Select *Lantern / A*. In **Commands → Linked source settings**, choose
   *Bright keys* as the **Source voice** and click **Apply source**.
4. Back in **FM voices**, select *Bright keys*. On **Native slot 0**,
   lower **Total level** from `34` to `18` and raise **Feedback** from
   `0` to `4`. Click **Apply voice**.
5. Play those four bars again. The first two use your voice. The next two
   still use *Glass keys*. Swap the two voices over if you prefer the
   change on the answering phrase.

If you’d like it shorter, try **Decay 1 rate** `18` and **Sustain level**
`10` on slots 1 and 3. To find out why turning a number *down* made
the sound brighter, see [Editing an FM voice](04-fm-voice-editor.md).

## Give the PSG a go

1. Open **Lantern walk**. Solo **PSG1** and play from the start. Give it
   four seconds. There are three little square wave notes in bar 2.
2. Go to **Voices & assets → Envelopes → New PSG envelope**. Call it
   `Pluck`. Enter `00 00 01 02 03 05 07 0A 0F 83` in **Native bytes
   (hex)** and click **Apply envelope**.
3. Select *Fireflies* and open **Commands → Linked source settings**.
   Choose *Pluck* under **PSG volume envelope** and click **Apply source**.
4. Listen to the same three notes. They die away quite quickly now.
   Change the bytes to `00 00 02 04 06 04 02 80`, apply the envelope
   again and listen for the volume coming back up. The `80` sends it
   back to the beginning.

For a small wobble in pitch, open **DAC percussion** (a version 4
project). Choose **New modulation** in **Envelopes**, enter
`00 01 02 01 00 FF FE FF 80`, give it a name and apply it. Assign it as
the **Modulation envelope** on *Lantern / B* and click **Apply source**.
[Envelopes](05-psg-envelopes.md) explains the two different uses of the
same editor.

## Get three drums out of one

Open **DAC percussion** and solo **DAC**. The entire kit consists of a kick
and a snare. We could do with a couple of toms.

1. Open **Voices & assets → DAC samples**. Select *Soft kick* and click
   **Duplicate**. Call the copy `High tom`, set **Rate (hex)** to `08`
   and click **Apply sample**.
2. Select the original *Soft kick* again and duplicate it. Call this one
   `Floor tom` and apply rate `14`. The original is still at `0C`.
3. Double-click *Walking drums* on **DAC**. In **DAC hits** enter **Tick**
   `40`, choose *High tom* under **Sample** and click **Add hit**. Do the
   same for *Floor tom* at tick `44`.
4. Listen to the end of each bar. Every hit cuts the previous sample
   short if it’s still playing. Try moving the second tom a tick earlier
   with **Apply hit**. [DAC samples](06-dac-samples.md) covers the rates
   and importing your own recordings.

## Why does the bass keep getting quieter?

Open **Native controls** and solo **FM3**. *Stepping stones* plays four
times inside one long clip. Look at the first row in **Commands**. Every
time it gets to tick 0, `E6 03` adds three steps of attenuation.

**Repeat state** is set to **CARRY**, so you get 3, 6, 9 and 12 steps
as the clip plays. Set it to **RESET** in **Linked source settings**,
click **Apply source** and play the clip again. This time each repeat
starts at the same volume.

Take the solo off and try headphones. *Lantern / A* on **FM1** pans left
at tick 6 (`E0 80`), then back to the centre at tick 48 (`E0 C0`). Try
changing the `80` to `40` and click **Apply** to send it to the right.

## Change both choruses at once

Open **Signal garden**. Double-click the first purple *Chorus* header,
then the *Signal melody* clip inside it. Select a note and press **=**
twice to raise it two semitones. Go back to **Arrangement** if you’re on
a small screen, then click **Song** above the timeline. Play both
choruses. The second one’s shorter, but your edit is there as well.
[Repeating a whole chorus](08-chains-and-phrases.md) goes into how the
nested bass and percussion parts work.

## Your own instrument catalogue

Which song did I use that bass in? It’s quite easy to end up opening
half your projects trying to find one instrument.

Here’s how to borrow *Short tap* from **Signal garden** for **Lantern
walk**. You can do the same thing with a folder full of your own songs.

1. If you’ve just got the Studio JAR, open **Signal garden** from **Start**
   once so you have a copy on disk. Open **Lantern walk**.
2. Click **Voices & assets → Catalogue → Build catalogue…**. Select your
   saved *Signal garden* project in `~/.local/share/opensmpsdeck/examples/`,
   or select all six `.smps.json` files in [examples](../../examples)
   if you’ve got the source tree. Save the catalogue under a new name,
   e.g. `Example sounds.json`. Studio reads the saved projects and leaves
   them where they are. Save any recent edits first.
3. Type `tap` into **Search sounds**. Select *Short tap* and click
   **Audition**. With the list focused, **↑** and **↓** move between
   sounds and **Space** plays the selected one. **Enter** shows you
   where it came from. **Esc** returns you to the list.
4. Click **Add to project**. Play the tune. It still sounds exactly the
   same! You’ve added a voice to the project and haven’t told anything
   to use it yet.
5. Select *Lantern / A* on **FM1**. Under **Commands → Linked source
   settings**, choose *Short tap* as the **Source voice** and click
   **Apply source**. Play the first four bars again.

![Ten sounds from the six examples with the source song and DAC playback rates shown](images/catalogue.png)

If you picked all six examples you’ll get ten entries. There are two
*Glass keys* voices with different track volume settings. There are also
two *Soft kick* entries. That’s the same sample played at two different
rates. The `+2` beside a song means you’ll find that sound under two
other song names as well. **View variant** shows the details.

Next time use **Open catalogue…** and pick the JSON file. You don’t have
to collect the sounds again. The file contains actual instruments and
sample data, so keep a private catalogue somewhere private.

## Make the same catalogue from the command line

Run these from the repository root with the [headless JAR](../../headless/README.md)
built. The examples below use a POSIX shell. The command is spelt
`catalog`.

```sh
CLI=headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar
mkdir -p work
```

### Scan the six songs

```sh
java -jar "$CLI" catalog scan work/examples-catalogue.json --rips examples
```

Here’s the summary for the bundled examples.

```json
{"formatVersion":1,"auditionProfile":"s3k-ntsc-v1","indexedSongs":6,"assets":{"FM_VOICE":5,"PSG_VOLUME":1,"MODULATION":1,"DAC_SAMPLE":2},"variants":10,"issues":[]}
```

### Find a sound

List the FM voices, then narrow the search to *Short tap*.

```sh
java -jar "$CLI" catalog search work/examples-catalogue.json --kind fm-voice
java -jar "$CLI" catalog search work/examples-catalogue.json --query tap --kind fm-voice
```

Search for DAC samples to see both rates for *Soft kick*. The CLI gives you `12` and `14` in decimal. Studio shows the same values in hex, `0C` and `0E`.

```sh
java -jar "$CLI" catalog search work/examples-catalogue.json --kind dac-sample
```

Use the `variantId` from the search. This is the one for *Short tap* in the supplied example.

```sh
SHORT_TAP=variant-1447908f7dacd7e9497ac5eb854439788b6b90e37ec4076edf14d4557500242d
```

### Look at the details

```sh
java -jar "$CLI" catalog show work/examples-catalogue.json "$SHORT_TAP" --brief
```

This shows the asset ID, driver (`s3k`), role tags (`tone`, `algorithm-7`), audition recipe, and occurrence count without dumping every single occurrence record.

### Hear it as a WAV

```sh
java -jar "$CLI" catalog audition work/examples-catalogue.json "$SHORT_TAP" work/short-tap.wav
```

By default `catalog audition` masters the clip to −14 LUFS so quiet patches are easy to hear. Add `--loudness off` for raw chip output, or test the same patch in a lower octave with `--midi` and `--gate-ticks`.

```sh
java -jar "$CLI" catalog audition work/examples-catalogue.json "$SHORT_TAP" \
  work/short-tap-bass.wav --midi 48 --gate-ticks 36
```

### Add the voice to a copy of Lantern walk

```sh
java -jar "$CLI" catalog apply work/examples-catalogue.json "$SHORT_TAP" \
  examples/lantern-walk.smps.json work/lantern-with-tap.smps.json

java -jar "$CLI" validate-project work/lantern-with-tap.smps.json
```

Open `work/lantern-with-tap.smps.json` in Studio and follow step 5
of [the catalogue exercise](#your-own-instrument-catalogue) to use the
voice. You can browse `work/examples-catalogue.json` in **Open catalogue…**
as well.

## Export the channels separately

In **DAC percussion** click **Export…**, choose **WAV audio** and tick
**Separate channel stems**. Leave **Master to −14 LUFS** off if you’re
going to mix the files back together. Click **Choose output…** and pick
a new folder name. You can also bundle the stems in a ZIP.

Here’s the same export from the command line.

```sh
CLI=headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar
mkdir -p work
java -jar "$CLI" export examples/dac-percussion.smps.json work/dac-stems \
  --format wav --stems --loudness off --json
```

You’ll get ten time-aligned 48 kHz WAVs, `FM1.wav` to `FM5.wav`,
`PSG1.wav` to `PSG3.wav`, `Noise.wav` and `DAC.wav`. You can use these
in a DAW or the [Mega Drive visualiser](../../tools/visualiser/README.md).

Just want the first little PSG answer on its own? This takes six
seconds from *Voices and envelopes* and brings the level up for listening.

```sh
java -jar "$CLI" render-project examples/voices-and-envelopes.smps.json work/psg-solo.wav \
  --solo PSG1 --start 2 --end 8 --loudness -14 --json
```

See [Playback and export](09-playback-and-export.md) for the other formats.

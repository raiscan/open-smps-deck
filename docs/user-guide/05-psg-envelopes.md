# PSG and modulation envelopes

Open **Start → Lantern walk** and solo **PSG1**. The first thing you’ll
hear is about four seconds of silence. The second is three little beeps.

Now try the same thing in **Start → Voices and envelopes**. Same notes,
same sound chip. What’s changed is how long each note spends at its
loudest.

## Changing the three beeps

1. Stay in **Voices and envelopes**. Click **Voices & assets → Envelopes**
   and select *Firefly pluck*. You can also select *Fireflies* on PSG1
   and use **Commands → Linked source settings → Edit PSG envelope**.
2. Have a look at **Native bytes (hex)**. You should see
   `00 00 01 02 03 05 07 0A 0F 83`.
3. Change the bytes to `00 01 02 04 04 81`. Click **Apply envelope** and
   play the phrase again. You should hear more of the end of each note.
4. Try `00 00 02 04 06 04 02 80`. Apply it again. This time the volume
   drops, comes back up and goes round again for as long as the note lasts.
5. Undo the two changes with **Ctrl+Z** or **Cmd+Z**. The envelope’s
   shared, so they’ve affected every *Fireflies* clip in the song.

## What do the numbers mean?

A **PSG volume envelope** tells the driver how much to turn a note down
as it plays. The numbers are hexadecimal. `00` leaves the sequence volume
alone, `01` takes one step off and `0F` is silent. You can reach silence
a lot sooner if the sequence is already quiet.

The driver reads a level each frame, about 60 times a second in the
NTSC player. Four levels go by in about 67 milliseconds. If the whole
thing’s over before you’ve heard it, write each level twice. The ticks
in the piano roll follow the song tempo and can be considerably longer.

| Byte | On the PSG |
| --- | --- |
| `80` | Go back to the first byte and carry on. |
| `81` | Stay at the last level written. |
| `83` | Silence the channel and stop the envelope. |

For example, try `00 02 05 09 0F 83` with a noise hit for a very short
hi-hat. For a note that swells up slowly, start quietly with
`0C 0A 08 06 04 02 01 00 81`.

## Changing the pitch instead

Take the solo off PSG1 and solo **FM1**. The second phrase, *Lantern / B*,
starts at bar 3, about 6.4 seconds in. Pick **Shimmer lift** in
**Envelopes**. This is a **modulation envelope**. It works on FM and PSG.

The bytes `00 01 02 03 02 01 00 80` nudge the FM pitch up and back to
the original note, then repeat. Try `00 03 06 09 06 03 00 80` to hear
the movement more clearly. End with `81` in place of `80` to play the
shape just once. Both `81` and `83` hold the pitch offset in a modulation
envelope.

These are changes to the number written to the sound chip. They aren’t
semitones. On FM, adding to the frequency number sharpens the note.
On PSG, adding to the period flattens it. The same shape can sound
quite different an octave higher.

### Going below the starting note

*Voices and envelopes* uses the version 3 project format. Its pitch
offsets run from `00` to `7F`. Open **DAC percussion** for the version 4
example. Find *Shimmer lift* there and try `00 01 02 01 00 FF FE FF 80`.
On FM this takes you a little above and a little below the starting note.

In S3&K modulation envelopes from version 4 onwards, `85` through `FF`
are signed negative offsets. `FF` is −1 and `FE` is −2. The five values
in between `7F` and `85` have special meanings. In addition to the three
controls above, `82 xx` jumps to byte position `xx`, counting from zero,
and `84 xx` adds `xx` to the modulation multiplier.

## Using your own envelope

1. In **Envelopes** click **New PSG envelope** or **New modulation**.
   Give it a name, enter the bytes separated by spaces and click
   **Apply envelope**. **Duplicate** gives you a copy of an existing
   envelope to experiment with.
2. Select the clip you want and open **Commands → Linked source settings**.
   Choose your **PSG volume envelope** or **Modulation envelope** and
   click **Apply source**. Choose **None** to take it off again.
3. To change it halfway through a phrase, use a timed **Set PSG envelope**
   or **Set modulation envelope** command. **Off** switches it off.
   Check these commands as well as the source settings if **Delete unused**
   is greyed out.

If Studio won’t accept the bytes, start with one of the short examples
above. A loop has to play at least one step, so `80` on its own won’t
work. Check the envelope kind and project version if it objects to a
negative offset. With the basic version 3 format, finish with `80`,
`81` or `83`.

Next, [make a drum fill with the DAC](06-dac-samples.md), or
[add an envelope to the original Lantern walk](recipes.md#give-the-psg-a-go).

# Notes and timing

Open **Start → Lantern walk** and double-click the first green *Lantern / A*
clip on FM1. There are two rulers in front of you. The top one counts **bars
in the song**. The one above the piano keys counts **beats in the sequence**.
On a short screen, switch between **Arrangement** and **Editor** to see them.

The tune is two bars long. So why does the piano roll go up to 9?
Eight beats have to *finish* somewhere. The 9 marks the end of beat 8.

![Lantern walk with the G5 on beat three selected in the lower editor](images/lantern-walk.png)

## Give a note some breathing room

Click **S** beside FM1. Listen to the first two notes of the tune. There’s
a little gap before each new note. Click the first one in the piano roll.

| Field | Value | What it means |
| --- | --- | --- |
| Tick | 0 | Start on beat 1 of this sequence |
| Length | 9 | Hold for three quarters of a beat |
| MIDI pitch | 72 | Play C5 |

There are 12 ticks to a beat here. The E starts at tick 12, so the three
ticks between the end of the C and the start of the E are silence in the
score. You may hear a little of the instrument ringing on.

1. Change **Length** to `3` and click **Apply note**. Play it again.
2. Try `12`. The C now lasts right up to the E.
3. Try `13`. Studio refuses it. You’ve asked FM1 to play the end of the C
   and the start of the E at the same time.
4. Set the length back to `9`, click **Apply note** and take FM1 off solo.

You can hear this edit in bar 5 as well. Both clips use *Lantern / A*.
The tick numbers are local to the sequence. The first note still says
`0` when you open the second clip, even though the clip starts at tick 192.

## Put in a pickup

The long G finishes at tick 42. The next E comes in at tick 48.
That leaves us half a beat to play with.

1. Double-click in the gap, halfway between beats **4** and **5**. You can
   also right-click there and choose **Insert note here**.
2. Set **Tick** to `42`, **Length** to `3` and **MIDI pitch** to `77`.
   Click **Apply note**. That’s a little F on the way back down to E.
3. Listen to the run back down. Try **Length** `6` and decide which you prefer.

To remove the pickup, click it in the piano roll and press **Delete**.
If you’re still typing in a field, use **Delete** beside **Apply note**.

## Moving things about

- Drag the middle of a note to move it. Up and down changes pitch. Drag
  the right edge to change its length. The highlighted key names the pitch.
- A drag snaps to a quarter of a beat in this example, or three ticks.
  Use the boxes below the roll for the awkward ones that sit between grid lines.
- Click a note, then use **=** or **−** for a semitone. Add **Shift** for
  an octave. On keyboards where **+** needs Shift, **=** is the safe choice.
- You can also change a pitch by typing a number. Middle C is `60`. Add
  `12` for an octave or `7` for a perfect fifth. The driver’s pitch range
  still applies. Studio skips transposition for PSG noise notes and DAC hits.
- For a chord, place another FM or PSG sequence on a free compatible lane.
  A new sequence only plays once you’ve placed it on the timeline.

## It’s the right note, but it sounds different

Open **Start → Native controls**. Double-click *Lantern / A*. The small
diamonds at the top of the piano roll mark commands. Click one to see what
the driver has been asked to do at that tick. For instance, the pan command
at tick 6 moves the sound to the left while the first note is already playing.

See [native commands](studio.md#edit-native-commands) for the operands,
[DAC hits](06-dac-samples.md) for drums and
[linked sections](08-chains-and-phrases.md) for repeating a whole chorus.

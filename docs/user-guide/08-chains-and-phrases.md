# Repeating a whole chorus

Open **Start → Signal garden**. There’s a short pickup, two purple blocks
called *Chorus* and a few notes at the end. Have a listen. The first
chorus is twice as long as the second. They both use the same music.

## What’s inside the purple blocks?

Double-click the first **Chorus** header, or right-click it and choose
**Edit inside**. The surrounding song dims. You’re still looking at the
same point in the song, but you can edit the parts inside the group.

![Inside Chorus with the linked Rhythm bed on FM2 and FM3](images/inside-chorus.png)

| Part | Lane | Length of the source |
| --- | --- | --- |
| *Signal melody* | FM1 | 96 ticks |
| *Rhythm bed* | FM2 and FM3 | 48 ticks, played twice |
| *Canopy echoes* | PSG1 | 48 ticks, played twice |

Double-click **Rhythm bed**. Inside you’ll find *Low roots* and *Taps and
accents*. Press **Esc** once to go back to the chorus. Another **Esc**
takes you back to the whole song. You can also click **Song** above
the timeline to go straight there.

## One edit, three chances to hear it

1. Go inside the first **Chorus** and double-click *Signal melody*.
2. Click the first note, D5. Press **=** twice to change it to E5.
3. Return to **Arrangement** if you’re using tabs. Click **Song** and play
   from the beginning.

That first note is played at ticks **24**, **120** and **180**.
Only two purple blocks, but you’ve heard the change three times!

The **source** lasts 96 ticks. The first **placement** starts at 24 and
runs for 144 ticks, so it plays the whole chorus and the first half again.
There’s a 12-tick gap. The second placement starts at 180 and plays just
the first 72 ticks. At tick 252, *Pickup bells* comes back to finish the song.

This distinction matters when you want a different ending. A note near
the end of the source can be fine in the editor and never get a chance to
play in a shorter placement.

## Change just the first placement

Undo the pitch changes if you like. Select the first purple header in
the full song. In the inspector, shorten its **placement** from `144` to
`96` ticks and click **Apply group placement**. You’ll now hear a longer gap before the
second chorus. It still starts at tick 180.

The **LINKED GROUP SOURCE** fields underneath change the name or length
of the repeating music itself. Leave these alone for this exercise.
Press **Ctrl+Z** (**Cmd+Z** on macOS) to put the half-repeat back.

## Make your own group

Try this on a copy of **Lantern walk**.

1. Click the first *Lantern / A* clip, then hold **Ctrl** (**Cmd** on macOS)
   and click the first *Fireflies* clip on PSG1. **Shift** works too.
2. Choose **Groups → Group into sequence** or press **Ctrl+G**. Studio
   calls it *Group sequence 1*. Change **Name** under **Linked group source**
   and click **Apply group source** to rename it. The two clips keep their original lanes and spacing.
3. Select the group in **SEQUENCES** and click **+ Place on timeline**.
   The new placement goes after the song. Listen to the last two bars.
   The bass stops because you didn’t put *Stepping stones* in the group.
4. To take that placement apart, select its header and choose
   **Groups → Ungroup** or press **Ctrl+Shift+G**. The group is still
   available in the list, and its musical sequences are still linked.

Dragging a group moves it in time. Its children keep their lanes. You can
put other parts in the gaps. If an edit would make two clips use the same
lane at once, Studio checks **every** placement, including the ones inside
other groups, and refuses the edit.

See [group editing](studio.md#group-clips-into-a-sequence) for nesting
limits and [the piano roll](07-tracker-grid.md) for the individual notes.

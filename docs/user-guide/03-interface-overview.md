# Interface overview

This page walks round the Studio window as it looks with *Lantern walk* open,
from the buttons along the top to the status bar at the bottom. The
[quick start](01-quick-start.md) and [tutorial](02-tutorial-first-song.md)
use most of it. Come back here when you want to know what something does.

## The main window at a glance

![Studio with Lantern walk open on the timeline and a note selected](images/lantern-walk.png)

The **top bar** stays put when you change songs. **Start** opens the six
examples and your recent projects. **▶** beside a title plays the bundled
original without changing your files. Click the title to open your copy.
If you’ve got a song open, **Esc** or
**Back to** takes you back to it. The **project bar** below holds the
transport, song settings, export and save controls. The **file line**
shows whether the file on disk matches what you’re editing.

The reusable parts live on the left. The **arrangement timeline** in the
middle shows where they play, with the **source editor** underneath.
The **clip inspector** on the right shows the selected placement. Look at
the bottom left for a message after an edit, especially if nothing moved.

## Ideas behind the layout

- **Sequences and clips.** A sequence holds notes. A clip places a sequence
  on a lane at a start time and for a length. Clips are linked to their
  sequence. Edit the notes once and every clip that plays them changes. A
  clip longer than its sequence repeats it, and the last repeat can be
  partial.
- **Lanes are hardware channels.** **FM1**–**FM5** are YM2612 FM channels.
  **PSG1**–**PSG3** are SN76489 square-wave channels. PSG3 can also drive the
  noise channel through a PSG noise command. **DAC** plays samples through
  the YM2612's sixth channel. Each lane plays one note at a time, so a chord
  takes several lanes.
- **Time is in ticks.** The song sets how many ticks make a beat. *Lantern
  walk* uses 12. The ruler shows bars and beats, and the inspector shows exact
  ticks. Studio shows the driver’s tempo value and the approximate BPM
  beside it.
- **The file is the project.** Studio edits a `.smps.json` file that the CLI
  and agents can also edit. **Save** writes it back, and Studio picks up
  outside changes on its own.

## Top bar

| Button | What it does |
| --- | --- |
| **Start** | Stops playback and shows examples, recent projects and the option to create a song. |
| **New** | Asks for a file name, then opens an empty project with two starter FM voices. |
| **Open…** | Opens another `.smps.json` project in this window. |
| **Import S3&K…** | Imports a song from your own locked-on Sonic 3 & Knuckles cartridge image into a new project. It opens in a separate window if you already have a song open. See [Import S3&K music](studio.md#import-s3k-music). |
| **Import Suno folder…** | Checks a Suno MIDI and stem download and starts a reconstruction. See [Import a Suno folder](studio.md#import-a-suno-folder). |
| **Open reconstruction…** | Opens a reconstruction work directory in its own window. See [Inspect and edit a reconstruction](studio.md#inspect-and-edit-a-reconstruction). |
| **ROM settings…** | Registers clean ROMs for stock assets, packages and Test in game. |

**New**, **Open…** and closing the window ask first if you have unsaved edits.

## Project bar

The song name sits on the left. An asterisk after it means unsaved edits.

- **▶ Play** plays from the playhead, and **■ Stop** stops. **Space** does
  both, as long as you're not typing in a text box.
- **Song settings…** sets the song name, the native S3K tempo and the ticks
  per beat. For an S3K song, the tempo is a delay value from 0 to 255.
  Larger values slow the song down. Ticks per beat change the ruler and
  leave the notes at their original lengths.
- **Export…** lets you save WAV, MP3, VGM, raw S3K SMPS,
  SMPS packages, portable packages, OpenGGF mods and disassembly kits. It
  also has **ROM settings…** and **Test in game…**. See
  [Playback and export](09-playback-and-export.md).
- **Save** writes the project to its file. **Ctrl+S** does the same.
- **Save as…** writes the project to a new file, then carries on editing the
  new file. The old file keeps what you last saved there.

## File line

The file line starts with the file's state, then its name and the latest file
message.

| State | Meaning |
| --- | --- |
| `LIVE` | What you see matches the file. Studio watches it and refreshes when another program saves a valid change. |
| `UNSAVED` | You have edits that aren't in the file yet. |
| `CONFLICT` | The file changed on disk while you had unsaved edits. **Save** won't overwrite it. |
| `INVALID FILE` | The file on disk can't be read as a project. Studio keeps showing the last valid version. |

When the file is in conflict or can't be read, a **Reload with recovery**
button appears. It writes your current version to a recovery file beside the
project, then loads the version on disk, so you settle the conflict without
losing either side.

**Review** opens the review sidebar in place of the inspector. A review adds a
reference WAV to compare against and timestamped notes.

- **Add reference…** and a picker for the reference WAV.
- **Render** plays the song, **Reference** plays the WAV and
  **A/B** switches between them at the playhead when you press **R**.
- **Loop selection**, which loops the selected clip. Once a loop is set, the
  same button reads **Clear loop**.
- **Add note**, which starts a review note at the loop, the selected clip or
  the playhead. In the sidebar, **Resolve selected** closes a note.

[Review a reconstruction](studio.md#review-a-reconstruction) covers the
review workflow.

## SEQUENCES

Each card shows a sequence's name, type, length in ticks and note count.
Click a card to open it in the source editor. Double-click to jump to its
notes.

- **+ Place on timeline** adds the selected sequence after the last clip on
  the selected lane. If that lane is the wrong type, it uses the first lane of
  the right type, such as FM1 or PSG1.
- **+ New sequence** asks for a name and a channel type (**FM**, **PSG** or
  **DAC**) and creates a one-bar sequence. New FM sequences use the first FM
  voice in the project.
- **Voices & assets** opens the **Assets** tab.

You can also drag a card straight onto a lane. Group sequences appear here
too, marked `Group`.

## Arrangement timeline

The bar above the timeline has the breadcrumb (**Song** at the top level), the
**Groups** menu with **Group into sequence** and **Ungroup**, and a **ZOOM**
slider.

The ruler shows bar numbers, with smaller marks for beats. Below it, each lane
has two buttons beside its name.

- **S** solos the lane. With any lane soloed, only soloed lanes play.
- **M** mutes the lane, even if it's soloed.

Solo and mute affect what you hear in Studio only. They aren't saved, and
exports include every lane.

### Working with clips

- **Click** a clip to select it and open its sequence below. **Ctrl-click**
  or **Shift-click** adds clips to the selection, for grouping.
- **Drag** a clip's body to move it in time or to another lane of the same
  type. Moves snap to a quarter of a beat.
- **Drag** a clip's right edge to repeat or trim it.
- **Double-click** a clip to jump to its notes. Double-click a group to edit
  inside it.
- **Right-click** a clip for **Edit notes**, **Duplicate clip**, **Delete**
  and **Play from here**. Right-click empty space for **Play from here**.

### Working with time

- **Click** the ruler to move the playhead, even while the song’s playing.
- **Shift-drag** along the ruler to set a loop. **Clear loop** in the
  **Review** toolbar removes it.

Groups package several clips into one reusable placement, such as a chorus.
[Group clips into a sequence](studio.md#group-clips-into-a-sequence) explains
them, and the [signal-garden example](../../examples/signal-garden.smps.json)
uses them.

## Source editor

The source editor shows the sequence of the selected clip or card. Its header
gives the sequence name and how many clips use it, for example
`Linked source · 2 instances`. Edits here change every one of those clips.

It has three tabs.

**Notes** is the piano roll. Time runs left to right, numbered in beats, and
pitch runs up the keyboard on the left.

- **Double-click** empty space to add a short note.
- **Click** a note to select it. Its **Tick**, **Length** and **MIDI pitch**
  appear under the roll; edit them and click **Apply note**, or click
  **Delete**. MIDI pitch 60 is C4.
- **Drag** a note to move it in time and pitch, or drag its right edge to
  change its length.
- **=** or **+** raises the selected note a semitone and **−** lowers it.
  Add **Shift** to move an octave. If your keyboard needs Shift to type **+**,
  use **=** or **Numpad +** for a semitone.
- **Right-click** a note for **Delete**, **Transpose** and **Copy for agent**.
  Right-click empty space for **Insert note here**.

For a DAC sequence, this tab is called **DAC hits** and holds a sample grid
instead. See [DAC samples](06-dac-samples.md).

**Commands** holds timed native driver commands, such as panning, vibrato and
detune. **LINKED SOURCE SETTINGS** lets you choose the **Source voice**,
**Volume (0–127)**, **Repeat state**, and the PSG volume and modulation
envelopes. Click **Apply source** to commit the settings. The inspector's
**Source controls & commands** button opens this tab.
[Edit native commands](studio.md#edit-native-commands) explains the command
form.

**Assets** holds the project's **FM voices**, **Envelopes** and
**DAC samples**, plus the **Catalogue** for [collecting and reusing instruments](recipes.md#your-own-instrument-catalogue). See
[FM voices](04-fm-voice-editor.md), [PSG envelopes](05-psg-envelopes.md) and
[DAC samples](06-dac-samples.md).

The **Screenshot lasso** button in the header copies a region of the piano
roll, with a text description of its notes, for pasting to an agent.

## CLIP INSPECTOR

The inspector's first lines show the approximate BPM, the native tempo
value and the ticks per beat, for example
`≈ 75.0 BPM · native delay 192` and `12 ticks / beat · 4 beats / bar`.

Select a clip to get at the following controls.

- **HARDWARE LANE**, **START TICK** and **LENGTH IN TICKS**. Type exact
  values and click **Apply clip changes**.
- How many times the clip repeats its sequence, such as
  `5.00 repetitions · 96 ticks / source`.
- **Duplicate linked clip**, which places another clip of the same sequence
  straight after this one, and **Delete clip**.
- **Source controls & commands**, which opens the **Commands** tab.

With a group selected, it shows the group's start and length, **Edit inside**,
**Ungroup**, **Delete placement** and the group's own name and length.

## Status bar

Look at the left of the status bar for messages such as `Playing`,
`Playback finished`, `Saved lantern-walk.smps.json` or `Exported …`. A
refused edit starts `Could not apply:` and says why. The project doesn't
change when an edit is refused.

## Short screens

When the window is shorter than 800 logical pixels, Studio swaps the stacked
timeline and source editor for two tabs, **Arrangement** and **Editor**.
Double-click a clip to switch to its notes. The inspector scrolls on its own.

## Other windows

- **Imported S3&K songs** open with three tabs. **Arrangement** shows what
  the bank plays. You can inspect **Voices & assets** or edit the bytes
  in **Native bank**. **Save editable copy…** turns the song into
  an ordinary arrangement you can edit with clips and notes.
- **Reconstructions** open in their own window with the **Roles**, **Notes**,
  **Review** and **Export** workspaces. See
  [Inspect and edit a reconstruction](studio.md#inspect-and-edit-a-reconstruction).
- **Import Suno folder…** opens a checking window before any reconstruction
  starts.

## Keyboard and mouse

Use **Cmd** in place of **Ctrl** on macOS. Shortcuts other than **Ctrl+S**
don't act while you're typing in a text box.

| Keys | Action |
| --- | --- |
| **Space** | Play or stop on the timeline, audition the selected result in the catalogue |
| **Ctrl+S** | Save |
| **Ctrl+Z** | Undo |
| **Ctrl+Shift+Z** or **Ctrl+Y** | Redo |
| **Delete** or **Backspace** | Delete the selected clip, note, hit or command, depending on which editor has focus |
| **=**, **+** or **Numpad +** | Raise the selected note a semitone (piano roll focused) |
| **−** or **Numpad −** | Lower the selected note a semitone |
| **Shift** with the keys above | Move the note an octave |
| **Ctrl+G** | Group the selected clips |
| **Ctrl+Shift+G** | Ungroup the selected group |
| **Esc** | Leave the group you're editing |
| **N** | Add a review note |
| **R** | Switch A/B between the render and a reference WAV |
| **Ctrl+C** | Copy the selected notes for an agent (piano roll focused) |
| **Ctrl+Shift+L** | Turn on the screenshot lasso (piano roll focused) |

| Mouse | Action |
| --- | --- |
| Click the ruler | Move the playhead |
| Shift-drag the ruler | Set a loop |
| Drag a sequence card onto a lane | Place a clip |
| Drag a clip, or its right edge | Move it, or repeat and trim it |
| Double-click a clip | Open its notes |
| Double-click empty piano roll | Add a note |
| Drag a note, or its right edge | Move it, or change its length |
| Ctrl-click or Shift-click | Add clips or notes to the selection |
| Right-click | Open the menu for what's under the pointer |

# OpenSMPS-Deck Timeline Studio

Studio and external agents can edit the same `.smps.json` files. Studio
plays them through OpenSMPS, OpenGGF’s implementation of the SMPS driver.
Launch with no arguments and choose **Lantern walk** from **Start**. Studio
opens your own copy. See the [quick start](01-quick-start.md) for a first edit.

Studio follows native display scaling, including Linux GTK/Xft preferences.
Restart after changing desktop scale. On a short logical screen, use the
**Arrangement** and **Editor** tabs to give each editor enough space. Double-click
a clip or source to open Notes. The inspector has its own scroll area.

## Import S3&K music

1. Click **Import S3&K…** and choose your 4 MiB locked-on S3&K cartridge image.
2. Select a song by title or hex ID.
3. Choose a new `.smps.json` destination. The song opens on **Arrangement**.
   If you already have a song open, the import gets a separate Studio window.

The pinned sequencer lays out FM and PSG notes and DAC hits in eight-second
clips. The ruler measures playback time, so tempo changes and loops stay
aligned with the playhead. Select a clip to see its piano roll or DAC hits.
Use **Edit in Native bank** to change the bank and refresh its arrangement.

Click **Save editable copy…** in the imported arrangement and choose a new
file. Studio opens that file in a separate window with the usual clip, piano
roll, and DAC editors. The copy rebuilds the preview interval as editable
notes and hits, including the FM voices and sample playback rates it uses.
Open **Commands** to edit imported modulation, envelope and voice changes,
PSG noise, pan, detune, level changes, SSG-EG and holds. The copy keeps the
envelope bytes as linked assets. Loop iterations appear where they played.

The editable timeline uses one tick per presentation. A song's original tempo
and divider can advance effect counters at a different rate. Commands outside
the arrangement format, such as raw frequency and global driver operations,
still require **Native bank** for exact playback and export. Reduce **Preview
frames** if a long preview exceeds the project or compiled bank size limit.

Imported projects carry the bank and native asset bindings, so they can be
opened and rendered without the cartridge. **Extra Life** restores previous
music and uses the headless renderer's `--previous-project` and
`--previous-frames` options for that context. [CLI import and rendering](../../headless/README.md#import-locked-on-s3k-music)

## Open a local audio reconstruction

Start from a local mix using the headless
[separation and audio-only build](../../headless/README.md#external-stem-separation).
Choose **Open reconstruction…** and select the generated
`import-work/reconstruction` directory to inspect the aligned stems,
audition the result and make or review edits.

### Copy notes into chat

Select notes in Analysis **Roles** or **Notes**, or in the arrangement
piano roll. Press Ctrl+C (Cmd+C on macOS) or right-click and choose
**Copy for agent**. The clipboard text gives the project, note IDs,
timing, playback evidence and a command an agent can use to inspect the
following bar. In the piano roll, Ctrl/Cmd-click or Shift-click adds or
removes a note from the selection. [Clipboard format](agents.md#investigate-notes-pasted-from-studio)

Turn on **Screenshot lasso** in the toolbar or the empty-space menu, or press
Ctrl/Cmd+Shift+L with the plot focused. Drag to select an image region and
release to copy the crop and a plain-text handoff for the visible notes inside
it. In Analysis, hold Space while dragging to pan with the lasso armed. The
image includes a short reference in its footer. **Save lasso PNG…** saves
the most recent capture for attachment.
[Decode a lasso attachment](agents.md#decode-a-screenshot-lasso)

## Import a Suno folder

Choose **Import Suno folder…**, select the download, then select a separate
work directory. Studio lists the detected files, the mapped MIDI parts and
any gaps. A tick marks a passing check, a warning marks a fallback or
unmapped file, and a cross marks an error that blocks reconstruction.
Choose the **Target game** before starting. The default is Sonic 3 & Knuckles
(S3K). Sonic 1 and Sonic 2 reconstruction are in progress, and assembly can
stop if the selected driver cannot play an envelope or command used by the
arrangement. S1 and S2 builds place notes on their respective driver clocks
(about 59.76 ticks per second), accounting for the frames where each driver
holds durations. The project keeps its target and native tempo for export.
Choose **CANDESCENCE** for songs bound for Candescence. It follows the S3K
rules for now and renders exactly like S3K, but the project keeps the
Candescence target. Its lane-policy preset is S3K layering, Test in game
previews it in S3K, and Export offers portable packages but not mods or
disassembly kits.
For an S1 or S2 song with DAC drums, register the clean cartridge in the
ROM library before starting. Reconstruction fits the game's stock kit.
The [headless drum kit options](06-dac-samples.md#drum-sources-in-headless-reconstruction)
also support custom PCM for portable projects.

Use a stem's **Override** dropdown to select a MIDI part, exclude the stem,
or restore automatic mapping. Choose **Re-check** to apply your changes and
refresh `import.json` in the work directory. With a usable mix and MIDI and
no import errors, choose **Start reconstruction** and select your instrument
catalogue. Studio shows progress and opens the completed arrangement in a
new window.

## Arrange clips

The sequence browser on the left contains reusable musical sources. Drag one
onto an FM/PSG hardware lane, or choose it and click **Place on timeline**.
Placement via the button appends to the selected compatible lane. A sequence's
channel type must match the lane; overlapping clips are rejected.

Click a clip to select it. Drag its body to move it in time or to another
compatible lane. The snap is a quarter of the current beat, at least one tick.
Drag its right edge to repeat or trim it; a partial final repeat is allowed.
The inspector provides exact start/length and lane fields; press **Apply clip
changes** to commit those fields. Duplicate creates another linked instance.
Delete or Backspace with the timeline focused removes the selected clip.
Right-click a clip to edit its source, duplicate it or delete it. Group
placements offer **Edit inside** and **Ungroup**. Use **Play from here** on the
timeline to start at the clicked position. Use Ctrl+Z or Ctrl+Shift+Z (Cmd on
macOS) for project undo and redo outside text fields.

## Group clips into a sequence

Try the original [Signal garden example](../../examples/signal-garden.smps.json).
It has two linked **Chorus** placements, each containing a nested **Rhythm bed**.

1. Click one clip, then Ctrl-click (Cmd-click on macOS) or Shift-click others
   across lanes. Choose **Groups → Group into sequence** or press Ctrl+G
   (Cmd+G). You can include existing group placements.
2. Drag a group's purple header to move all its children in time. Drag the
   right edge to trim or repeat the group. Vertical marks show the start of
   each repeat, and the last repeat can be partial. The inspector accepts
   exact start and length values.
3. Double-click a group header or choose **Edit inside**. Studio shows the
   children in place at that instance's first repeat, with the surrounding
   song dimmed. Edit child clips and nested groups with the usual controls.
   Inspector start ticks are relative to the open group. Every linked
   instance updates together. Press Esc to go out one level or click a
   breadcrumb to return to that level.
4. Drag a group from **Sequences** onto the timeline to reuse it. A group
   always keeps its authored hardware lanes, regardless of the drop lane.
   **Place on timeline** appends a selected group after the current arrangement.
   Use **Apply group source** in the inspector to rename the group or change
   the duration of one repeat. The length of each placement stays independent.
5. **Groups → Ungroup** or Ctrl+Shift+G (Cmd+Shift+G) restores the children of
   the selected instance at their expanded positions and lengths. Nested
   group children stay linked. The reusable source stays in the library.
   Grouping, ungrouping and placement changes use the usual undo/redo.

With groups, a hardware lane is occupied only where an expanded child clip
lies. Gaps remain usable. Studio refuses a move, extension or linked edit if
it would overlap another clip on the same lane in any instance. A cycle or
more than four group levels is also rejected. Clean external refreshes keep
your breadcrumb path by ID while it still exists, and return to the closest
surviving level if a placement disappears.

## Edit the source notes

Selecting a clip opens its source in the piano roll below. Notes are bars:
horizontal position is time, vertical position is pitch, width is duration.
Double-click empty space to add a note. Drag a note to change time/pitch; drag its
right edge for duration. Select a note to edit exact tick, duration and MIDI pitch
in the fields, then press **Apply note**. Pitch 60 is C4 on both chips. Delete
or Backspace with the piano roll focused removes a selected note. Right-click
a note for **Delete**, **Transpose**, or **Copy for agent**, or right-click
empty space to insert a note at that pitch and time. Press **+** or **=** (or
**Numpad Add**) to raise its pitch one semitone, or **−** (or **Numpad
Subtract**) to lower it. Hold **Shift** with any of those keys to move by an
octave. Each move is undoable. The status line reports any move outside the
chip's pitch range or skipped PSG noise note.

During playback, release a moved or resized note to hear it with half a
second of lead-in. **Apply note** and keyboard transposition work the same
way. Studio uses the selected clip and the nearest repetition in the play
range. Selecting a source in the library lets Studio choose the nearest
linked clip. A loop limits the replay to its range. When playback is
stopped, editing leaves it stopped.

For an FM clip, choose **Linked FM voice** in the clip inspector to switch
sounds while the song continues. Select a note first to change the voice
at its attack. The picker shows whether you're changing the initial voice
or a **Set FM voice** command and gives the command tick. The change applies
to every linked clip until the next voice command. **Edit FM patch…** opens
the shared patch. Press **Apply voice** to hear changes across all its uses.

Changing a source changes all its instances.
Editing a clip's repeated length leaves the source unchanged. The header shows
how many instances use that source. **New sequence** creates an empty FM or PSG
source; a new project includes original starter FM voices. Use **Voices & assets** to edit instruments and envelopes.

## Edit native commands

The source editor has **Notes** and **Commands** tabs. Choose **Commands**, or
**Source controls & commands** in the clip inspector. Gold markers in the piano
roll select events in the command table. These are linked source edits, affecting
every clip that uses the source.

Choose a command, enter a decimal tick and its raw **hex operand bytes**, then
**Add**. The selector supplies the opcode: for left pan, choose Pan and enter
`80`, not `E0 80`. Select an event to edit it and press **Apply**. Up/Down changes
authored row order, which determines execution order at the same tick. Delete
with the table focused removes an event. Commands use the same save and undo
history as notes and clips. Typing in a form alone does not change the project.

Commands include pan/AMS/FMS, detune, chip volume, transpose and custom
modulation. Version 4 also supports holds, PSG noise, SSG-EG and timed
voice or envelope selections. For an asset command, select its named voice
or envelope alongside any raw operands. Choose **Off** to disable an envelope.
Version 4 allows modulation setup during a hold. Older project versions
require the setup at a note attack. Transpose applies when the driver reads
a new pitch.

On a short window, **Browse** opens the command list with its reorder
controls. Choose a row and use **Edit command** to return to its fields.
Switching views keeps the current selection and draft.

**Linked source settings** selects an existing FM voice, base volume and repeat
policy. **RESET** restores supported state each repetition. **CARRY** resets at
clip entry, then lets relative changes accumulate across its repetitions.
Independent clips always reset. Press **Apply source** to commit these fields.
Try the [native controls example](../../examples/native-controls.smps.json).

A form draft survives external changes to its source. Applying an outdated event
is refused; use **Reload event** or **New form** to continue from the current
source. Source settings merge untouched fields and refuse conflicting edits.
These draft fields are not saved until applied.

## Voices and envelope assets

Choose **Voices & assets**, or the source editor's **Assets** tab. The **FM
voices** view lists linked local voices and their source usage. New creates a
native starting patch; Duplicate copies the applied voice. Delete refuses any
voice still assigned to a source. Assign voices in **Commands → Linked source
settings**, then **Apply source**.

The voice editor exposes algorithm/feedback and four native stored slots, labelled
with their YM register offsets. Values are decimal. Total level0 is loudest and
127 is quietest. **Apply track volume** is an independent native TL high-bit flag;
algorithm changes retain it. **Apply voice** commits those fields.
**Raw bytes** jumps to the second form. **Apply raw bytes** commits exactly 25 hex bytes in native order.
The two drafts are independent; Reload replaces both with the current voice.

The **Envelopes** view creates PSG volume or modulation envelopes. Give the asset
a name and raw hex bytes, then **Apply envelope**. Assign it through the two
envelope selectors in **Commands → Linked source settings**. None disables that
envelope on the next source reset. Envelopes are linked: editing one changes all
assigned sources and clips. Their steps advance with the driver, independently
of the piano-roll tick ruler.

Version 3 uses the basic envelope profile with PSG attenuation 00–0F,
modulation offsets 00–7F, and 80 / 81 / 83 controls. Version 4 also accepts
native signed modulation offsets and resolved 82 jump and 84 multiplier
operands. Validation rejects programs that can run outside their bytes or
cycle without advancing time. Try [voices-and-envelopes.smps.json](../../examples/voices-and-envelopes.smps.json).

Voice/envelope drafts survive external changes to the same asset. Applying a stale
or deleted asset is refused; Reload adopts its current definition. A removed
selection does not become a different asset. These forms use the shared project
undo, Save and recovery flow; typing alone does not save a draft.

## Browse the instrument catalogue

Under **Voices & assets → Catalogue**, choose **Build catalogue…**. Select
one or more saved project files and give the catalogue a new name. Studio
reads the files you choose. It leaves the projects alone and won’t replace
an existing file. **Open catalogue…** opens an index made here or by the CLI.

Search by name or choose a kind. The source song appears on the right.
Use the arrow keys in the results list and press **Space** to audition a
sound. **Enter** or **View variant** shows the settings and all its sources.
**Esc** returns to the results. **Audition** uses the variant’s driver
and shares the song’s **Stop** button. **Add to project** is undoable.
A PSG noise recipe adds a linked PSG3 clip after the arrangement. Save your
project to keep the added assets. Try the [catalogue exercise](recipes.md#your-own-instrument-catalogue).

To build an index for Sonic 1 or Sonic 2, use your own verified REV01 ROM.
From a private working directory, set `jar` to the path to the headless JAR
and run the commands for your game.

```sh
java -jar "$jar" rom set s1 "$s1_rom"
java -jar "$jar" catalog scan s1-instruments.json --game s1
java -jar "$jar" rom set s2 "$s2_rom"
java -jar "$jar" catalog scan s2-instruments.json --game s2
```

You can also pass `--rom PATH` to scan directly. Open the resulting JSON
in Studio. Each variant auditions with its own driver. Use the matching
game when adding catalogue instruments to a project or starting a
reconstruction. Keep ROM-derived indexes local. The same workflow
supports a verified locked-on S3&K ROM with `--game s3k`.
[Catalogue guide](../architecture/instrument-catalogue.md#first-pass-in-use)

## Samples and the DAC lane

Open **Voices & assets → DAC samples** to import PCM WAV or raw unsigned 8-bit
mono PCM (`.pcm` / `.bin`). WAV import supports 8-bit and 16-bit PCM mono or
stereo. Studio downmixes stereo and resamples to a native S3K rate while
preserving duration approximately. Raw PCM imports unchanged at rate `0C`.
The sample library shows the waveform, native rate byte, and linked usage.
Rename, change rate, replace the audio or duplicate a sample. Apply commits
your changes. Clear a sample's hits before deleting it.

Create a **DAC** sequence and place it on the **DAC** lane. Double-click a
sample row in **DAC hits** to add a hit. Click a hit to edit its tick or sample.
Use **Add hit**, **Apply hit** and **Delete hit** for exact edits. Drag a clip's
right edge to repeat or trim its hits. Each hit starts a one-shot sample and
replaces the previously playing sample. A sample can finish after the clip
ends, and Studio includes that tail in preview and WAV export.

The DAC lane uses the FM6 hardware channel, with fixed stereo output and
sample level set by the PCM. Rate controls speed and pitch together. Rate
`01` is fastest and `00` is slowest. Use **Export… → SMPS package** to include the
PCM and native mapping with the track. Try the original
[DAC percussion example](../../examples/dac-percussion.smps.json).

## Save, external changes and recovery

**Save** writes the open project. **Save as** creates a new file, retaining the
original. An agent can edit the same source using a text editor or script; the
headless commands validate, compile and render without starting Studio.

Clean projects refresh automatically after valid writes or atomic replacement.
Selection is retained by ID, and zoom/scroll stay in place. A removed selection
is cleared. An in-progress drag is cancelled on external adoption, so it cannot
revert newer external data when released. Invalid/partially written/missing files
show a status message while the last valid project remains visible. Correct the
file and refresh resumes automatically.

With unsaved local edits, external changes produce a **CONFLICT**. Your local
work remains visible, and Save refuses to overwrite the external file.
**Reload with recovery** writes your local version to a unique
sibling recovery JSON, then opens the valid disk version. Save As can also keep a
separate working copy. Reload will not discard work if the disk file is invalid.
New/Open/Close ask about unsaved changes. Undo history resets on adopting an
external revision; undo never secretly crosses into another writer's version.

## Inspect and edit a reconstruction

Choose **Open reconstruction…** from the Studio toolbar and select the
stage work directory created by `reconstruct import --run` (the
`reconstruction` subdirectory) or `reconstruct run`. Studio opens on **Roles**,
with the song or work-folder name and a suggested next step. The **Workspace** switch stays above the plot.

- **Roles** is for assigning musical roles and voices. Click a note, drag a
  selection or select by role in the legend. Use **Set role** for the selection
  or **Assign** beside a voice to move the notes to that voice.
- **Notes** is for editing notes on the spectrogram. The inspector follows
  the selection and includes **Note evidence** for a single note.
- **Review** is for comparing and stitching edit branches, deciding on agent
  proposals, checking edit history and reading the latest **Trace diff**.
- **Export** opens the built song in the arrangement editor or saves it as
  audio, native data or a game package.

Selection, zoom, scrolling and playback survive a workspace change. The header
counts unsaved changes. **Apply & rebuild** saves the edits and rebuilds the chip
result. Use **Changes** to undo or redo drafts.

### Reconstruction context menus

- **Notes (Detail)**. Right-click a note to edit the selection. The menu offers
  deletion, transposition, a split at the clicked time, merging, velocity,
  pitch bend or glide, vibrato, lane pinning, and musical roles. It also offers
  selection by part or bar, **Copy notes** for pasting in Studio, **Copy for
  agent**, and **Play from here**. Right-click empty pitch space to insert or
  paste at that time, play, fit the view, select all, or turn on **Screenshot
  lasso**.
- **Roles**. Right-click a note to set its role, assign its voice, delete the
  selection, select all notes with that role, use **Copy for agent**, or play
  from that time. Right-click empty plot space for **Screenshot lasso**.
  Right-click a voice row to rename its tag, select its notes, or solo or mute
  it in Chip playback. Solo highlights its notes. Mute hides them from the
  plot. The Original reference remains available as recorded.
- **Review → Proposals**. Right-click a proposal card or a proposed note outline
  to accept or reject it, or use **Show in Detail** to jump to the affected
  notes or the proposed insertion.

Menus show available keyboard shortcuts and explain unavailable actions on
hover. A right-click on an already selected note keeps the selection. A
right-click on another note selects that note. **Play from here** uses the
current listening range when it contains that time, and otherwise selects
**Song**.

With the **Notes** plot focused, use Ctrl+A to select all and Ctrl+V to paste
at the playhead (Cmd on macOS). Ctrl+C also prepares the selected scored
notes for pasting in Studio when it copies the agent handoff. Paste uses the
selected **Insert voice** and preserves relative onset, duration, pitch and
velocity. Right-click empty space to paste at the clicked position.

### Listen to the reconstruction

In the bottom transport, choose **Play range** then click **Play**, or tap
**Space** with the plot focused. **Song** plays from the current playhead. For
**Section**, click a section, period or phrase band above the plot to choose a
range. **Selection** plays the time spanned by the selected notes. **Voice**
auditions the chosen voice's built notes. **Lane** solos the chosen chip lane.
Click a note or lane to bring its voice or lane into the corresponding picker.

Choose **Original** for the reference audio, **Chip** for the built result, or
**A/B** to switch between them at the current playhead. Press **R** to flip the
A/B side, or to switch between Original and Chip outside A/B. When **Stems**
is available, its selection applies to every play range. In other reconstructions,
**Voice** uses its mapped source stem when available and **Lane** uses the chosen
reference.

**Set loop…** lets you enter a start and end in source seconds. You can also
Shift-drag on the ruler. The transport shows the active loop; use **Clear loop**
or press **Esc** to remove it.

#### Listen to separated stems

In Analysis **Roles**, **Notes** or **Review**, open **Stems** beside **Hear**
when the reconstruction uses a separator folder. The buttons follow the
separator's stem list. Toggle any combination, or Alt/Ctrl-click a stem to
solo it. With a stem focused, Space toggles it and Alt+Space solos it.
Soloing the same stem again restores **All**. With every stem enabled,
**Original** plays the original mix. A subset plays the aligned stem sum at
its source levels, with a shared gain reduction if needed to avoid clipping.
Turning every stem off silences **Original**.

Changes fade in at the current playhead once the selected audio is ready.
The play range and loop still apply. In **A/B**, switch between the selected
source audio and **Chip**. Studio remembers the selection for this work
directory on this machine.

The source spectrogram dims the full mix and draws the selected stems in
their channel colours. A single stem uses the standard colour map at full
strength. **Display** controls the **Mix backdrop**, spectrum contrast and
**Sharp** for these layers. In **Auto**, the backdrop keeps its own mix contrast. You can still choose **Chip render** under
**Spectrum source** to inspect the chip spectrogram while auditioning stems.

### Audition note edits while playing

In an attached S3K, S1 or S2 reconstruction, open **Notes** and choose **Chip** or
switch A/B to the Chip side. Play or seek to any part of the song with
the **Song**, **Section** or **Selection** range.

**Export…** includes current journal edits by rebuilding them privately when
needed. **Apply & rebuild** publishes the edited arrangement and reports back
to the work directory.

Drag pitch or length, transpose, draw a supported bend, or change a note's
velocity, role, lane or voicing. You can also insert, delete, split, merge
or retrigger attacks and audition chord and layer edits. **Live preview ·
Provisional** means Studio is playing the local edit with saved sounds while
it checks the canonical arrangement. When that result is ready, Chip
continues at the playhead. **Live preview · Saved edits** means Studio saved
the checked changes to `edits.json`. **Changes → Undo** and **Redo** use the
same playback and journal workflow.

When you release a move, resize, bend or vibrato gesture, Chip replays from
half a second before the edited note as soon as the audio is ready. For a
move, you hear the new position. A section, selection or loop bounds the
lead-in. Edits outside that range leave the playhead alone. A later seek
takes precedence. Studio builds playback checkpoints in the background.
Cold seeks and edits that invalidate earlier checkpoints can take longer.

To switch instruments in the mix, right-click a note in **Notes** and
choose **Change instrument…**. Pick **This voice** or **These notes only**,
choose the chip and catalogue instrument, then press **Assign instrument**.
The song keeps its place. **Audition selection** plays a separate excerpt
without changing the assignment.

**Rebuild needed · Rebuilding in background** means Studio needs a canonical
replay to produce the first preview. Chip continues playing and switches to
the compiled result when ready. A saved edit from disk is labelled with its author.
Use **Apply & rebuild** to update the arrangement, trace and export files.

While Chip is playing, open **A/B → Compare before last N edits…** to
compare with an earlier journal. To compare patches, select notes from a
single part and choose two stock voices through **A/B → Compare stock
voices for selected part…**. **Refit voice for this part** runs the stock
fitter and offers the result as B. **Hear A** and **Hear B** switch at the
playhead. **Apply B** stages the proposal or stock choice, and **End A/B**
returns to the current arrangement.

### Adjust the view

Open **Display ▾** for time and pitch zoom, spectrum contrast, ridges, note opacity,
outlines, lane visibility and the spectrum source. When **Stems** is available,
**Spectrum source** controls the display. Otherwise, choosing a mix or stem
also sets the **Original** reference. The chip spectrum keeps the current
reference.

The spectrogram measures more rows per semitone as you zoom pitch, so it stays
sharp at any zoom. **Auto** fits the contrast to the visible audio, so quiet
stems and passages fill the colour scale. Moving **Top** (the level that draws
brightest) or **Range** (the decibels down to black) switches Auto off.
**Sharp** draws a reassigned spectrogram: each frequency bin moves to its
measured frequency, so steady notes become thin lines. Sharp changes only the
display and its ridges; reconstruction analysis is unchanged. Close partials
that beat against each other can show as braided strands in Sharp. **Project time** switches both the ruler and the transport clock
to the steady project clock.

Scroll over the plot to zoom time at the pointer. Hold **Shift** while
scrolling to zoom pitch. Hold **Space** and left-drag or use the middle mouse
button to pan. **Fit song** restores the overview. **Fit pitch** follows the
tonal notes in the visible time window. Press **O** to toggle outlines.

Zoom to read pitch, voice and lane labels. Hover to see the patch, note fate
and any competing notes. Dashed bars mark dropped or merged notes. For a bend,
the curve shows the applied FM pitch when available and the stage curve
otherwise.

- Choose the target's preset under **Notes → Lane policies** (**S1 layering**,
  **S2 layering**, or **S3K layering**) to rebuild with octave-up PSG doubling
  and a 14-tick FM echo on available channels. The echo uses
  11 carrier TL steps of attenuation relative to the dry note by default.
  Choose **Off** to clear the lane policies. Both choices replace any
  custom lane policies. [Adjust the echo level](../architecture/reconstruction-stages.md#optional-lane-policies)

### Review agent proposals

Agent proposals appear as magenta dashed outlines on the pitch plot. Hover
to read the reason. Open **Review → Proposals** to decide on individual
edits or a batch. Expand **Details** to see the proposal ID and source evidence. **Preview A/B**
compares the current journal with the accepted proposal at the playhead during
Chip playback. With the transport stopped it builds a sibling preview and
plays the same span twice, built first and proposal second. **Accept** stages
an edit for live audition or **Apply & rebuild**. Undo can bring the proposal back while it is staged.
**Reject** removes it from the shared journal immediately. Studio picks up
new proposals from agents while the reconstruction window is open.

### Compare and stitch edit branches

Open **Review → Branches** after a human or agent saves an edit branch in the
reconstruction work directory. **Refresh** picks up new work. Select a branch
to see its base revision, edit count and note changes by part and source time.
Expand **Edit groups and rationale** for the author's notes. **Needs rebase**
means main has changed since the branch was created. **Rebase branch** checks
the branch against main and reports conflicts before updating its base.

Turn on **Overlay** for any branch to mark its changes in Review, Notes and
Roles. The branch's swatch identifies it by colour and pattern. A plus marks an
added note, a strike-through and minus mark a removed note, and a tilde marks a
changed note. If a pitch or gate moves, the overlay shows both positions.

For an attached editable arrangement, choose **Hear branch** and use the persistent
transport's **Chip version** selector to switch between **A · Parent**, each
branch and a checked **Merge draft**. Start playback if it is stopped. The
selector uses the same song, section or selection range and switches at the
current playhead. In Original/Chip A/B, it changes the Chip side. The voice
and lane audition modes use the built arrangement.

To stitch a merge, select a branch and choose **Whole branch**, **By part**,
**By region** or **By edit group**. For a region, click **Pick region** and
drag a rectangle on the plot. Its horizontal span selects edits in source
time. Each selection contributes complete journal edits. Repeat for other
branches or groups, and remove any selection from **Merge draft**.

Conflicts show the two edits side by side. Use **Hear A** and **Hear B** to
compare the draft with one conflicting edit excluded, then **Keep A** or
**Keep B** to retain that side. Inspect and audition any reported changes
outside your selections before accepting them. **Apply to main** stages the
checked merge as one Studio journal action, then saves through live Chip
playback or rebuilds if playback is stopped. Use **Changes → Undo** or
Ctrl/Cmd+Z to reverse the merge. With playback stopped, use **Apply &
rebuild** to publish the undo. Keep the window open while reviewing a merge
draft. [Branch commands for agents](../architecture/edit-branches.md)

## Review a reconstruction

1. Open the shared project and choose **Review → Add reference…**. Pick a
   16-, 24-, or 32-bit PCM or 32-bit float WAV with one or two channels and
   up to 256 MiB of audio.
   For several guides or stems,
   use the reference picker to choose the visible and audible WAV. The
   waveform shares the arrangement's horizontal scroll, zoom and playhead.
   Drag it to align the guide, or focus it and use Left/Right to move it by
   10 ms. Studio saves the alignment with the project.
2. Click the ruler to position the playhead. Select **Render**, **Reference**
   or **A/B**, then press Play. In A/B, press **R** to switch sources at
   the current position. **R** also enters A/B from either source. On the
   render lanes, click **S** to solo or **M** to mute. Multiple solos are
   allowed and mute takes precedence. These controls affect Studio audition.
3. Shift-drag the ruler to loop a range, or select a clip and click **Loop
   selection**. Clear it with **Clear loop**.
4. Press **N** or click **Add note**. The note takes its time from the
   active range, selected clip, or playhead. Click an empty lane to attach
   lane context, or click the ruler to place a note without a lane.
   Enter the feedback and click **Add**, then **Save** to share it.
5. Click an open note or its ruler/lane marker to jump and set a loop with
   1.5 seconds of context on each side. Agent-authored notes use violet
   markers and text. After reviewing a note, select it and click **Resolve
   selected**, then save.

Review edits use the same undo, save and conflict behavior as arrangement
edits. A clean window picks up notes written by the CLI, and a draft in the
composer stays available across a refresh. The
[review protocol](../architecture/review-loop.md) covers the agent side.

- Choose **Insert** and a MIDI part, then click an empty pitch row. The initial
  gate ends at the next beat. Drag either end to resize it, or drag its body
  to move it in time or pitch. Switch between **Beat** and **Bar** snapping,
  or hold **Alt** while placing or dragging to work freely. Zoom in to grab
  short note edges.
- In **Select**, drag from empty space to box-select. Hold **Shift** to add
  or **Ctrl** to toggle notes. A plain drag on a note still moves or resizes it.
  In **Notes**, filter the current selection by role, voice or lane. To
  select a role across the song, open **Musical roles** in the Roles legend
  and use the pointer icon. Shift-click, Ctrl-click or Cmd-click adds the
  role to the selection.
- With the reconstruction plot focused, press **+**, **=** or **Numpad
  Add** for one semitone up, and **−** or **Numpad Subtract** for one down.
  Hold **Shift** to move by an octave. The **Notes** inspector also has
  **−1**, **+1**, **−Oct** and **+Oct** buttons. Each step previews immediately
  and can be undone separately. Studio skips drums, noise and generated
  notes without a score attack. If a pitched note would leave its chip's
  range, Studio refuses the move and
  explains why in the status line. Use **Apply & rebuild** to rebuild with the new pitches.
- Use the **Notes** inspector to set roles, move notes to a voice, create a named voice,
  choose FM, PSG tone, PSG noise or DAC, pin an exact lane, or set or scale
  velocity. An incompatible chip choice shows the reason. **This voice**
  sets the instrument for the whole identified voice. **These notes only**
  applies it to the selected attacks. Search the catalogue and use **Audition
  selection** to hear the chosen instrument on the selected allocated notes.
- In **Notes → Retrigger**, select a single tonal note, enter the interval
  and gate in milliseconds and the number of attacks, then choose
  **Queue retrigger** and **Apply & rebuild**. The first attack keeps its note ID.
- In **Notes → Layers**, choose **Echo**, **Chorus**, **Double** or
  **Off**. Pick a spare FM or PSG target and set the level. Echo shows the
  delay in frames and milliseconds. The default is 14 frames (233.3 ms)
  and a −3 dB trim from the original 7-TL echo, for 11 TL below dry.
  Clear **Trim from 7 TL echo** to enter dB relative to the dry note.
  With that setting, 10 frames is 166.7 ms and −9 dB is 12 TL.
  Use **Preview A/B** to hear the built span and then the selected setting.
  Choose **Queue layer** to stage the edit, then **Apply & rebuild**. The plot draws
  the copy beneath the pitch in its lane color. A small × marks a skipped
  copy. Hover over it to see competing note IDs and lanes, or open the
  **Note evidence** for details. With **Off**, check the policies to mask. Leave
  them all clear to suppress every layer and policy for the selected notes.
- **Collapse repeats** sustains same-pitch attacks from one part. Select
  two notes of different pitches for **Merge with glide**. Select
  co-attacking chord tones from one part for **Arpeggio** or **Chord instrument**.
- In **Cut**, click inside a scored note. Select the note first and
  **Alt-click** at the desired pitch within the note's time span to retune
  the second half. You can also Alt-drag from the cut time to the new pitch.
- In **Bend**, grab the point where the slide should begin and
  drag up or down. Drag farther right for a longer slide. Hold **Shift**
  to snap to semitones. Drag a handle on the selected curve to revise it.
  The driver plays authored bends on FM.
- In **Vibrato**, start a drag where you want a stage to begin within an
  S3K FM note. Drag right for a faster oscillation and up for more depth.
  Start inside the note to leave the opening plain, then add another stage
  farther right to deepen it. Drag from a gold marker to edit that stage.
  **Alt-click** a marker to remove it. Drag down to zero depth to stop the
  vibrato from that point. **Note evidence** lists the stages in ticks, Hz, and
  cents.
- Press **Delete** or **Backspace** in **Notes** or **Roles** to delete the
  selected notes as one edit step. Click a note to focus the plot. These keys
  keep their normal behavior in text fields and spinners. Use **Ctrl+Z** to
  restore the selection's notes and **Ctrl+Y** or **Ctrl+Shift+Z** to redo
  (Cmd on macOS). Deletions are staged in the draft and saved as `deleteNote`
  edits when you choose **Apply & rebuild**. The trace shows the fate and reason,
  role, lane, instrument, both clocks, competing note IDs, and applied edits.
  Expand **Raw trace JSON** for detailed evidence.
- Gold outlines mark pending edits. **Changes → Undo** and **Redo** change
  the draft, including removals from **Review → Edits**. Press
  **Apply & rebuild** to save the shared `edits.json` and rebuild from the first affected stage. Cancel before
  publication to keep the draft. The **Trace diff** tab summarizes changed
  notes, lane permutations, compiled events and PCM outside the edited span.
- The **Edits** tab lists the shared intents with their author, reason and
  last build outcome. Old entries with no author are shown as agent edits.
  Studio adopts updates to `edits.json` and `sections.json` when the draft
  is clean. When pending edits conflict, **Resolve conflict…** can reload
  the disk version and discard the draft, or keep the draft visible.
- Click a section, period or phrase to set the transport range. Drag a boundary or right-click
  a band to rename, split at the pointer or merge with the next sibling.
  These changes go directly to `sections.json` as human edits.


## Listen and export

Open the [native bank example](../../examples/native-evening-clock.smps.json)
to inspect a v5 project. Select an event to highlight its bytes and address
in **Native bank**. Edit the hex and use **Apply bank** to commit an
in-place change. Use **Preview frames** to set playback length and the export fallback for banks with no detected end or loop.
Edits use the usual undo, save and external refresh. An unsupported
instruction appears as a playback diagnostic. **Export… → SMPS package** still
preserves the exact bank and asset bindings.

**Play** previews from the playhead. Space toggles Play/Stop outside text fields.
Edits or adopted external changes stop the previous playback snapshot. Use **Song settings** to rename the project or change native tempo and ruler
resolution. The inspector shows approximate BPM for context. The native
S3K tempo byte controls delay frames: larger is slower, zero is valid. Tick ruler
resolution is in the project file. Playback and WAV export allow up to ten minutes
and use 48 kHz stereo at 60 NTSC presentations per second with upstream's hardware
frame budget. No audio device? The app reports the problem; WAV export still works.

Choose **Export…** in Studio or the reconstruction window. WAV and MP3 use
ffmpeg. Enable **Limit to a span** to enter project seconds, set a fade-out
duration, or choose separate channel stems with an optional ZIP. A looping
native bank supports an explicit loop count. VGM captures the full native
chip-write stream with DAC writes and a loop point when one is found. The
export runs in the background and reports progress.

Want to hear your song on a Mega Drive? For projects using the S3K rules,
choose **Mega Drive jukebox ROM (.gen)**. Studio puts the open song,
including unsaved changes, on a cartridge with the OpenSMPS Z80 driver
and a scrolling score. You can load the file in an emulator or copy it
to a flash cart. You don't need to set up a game ROM. The
[jukebox guide](14-test-in-game.md#build-a-jukebox-rom) covers the controls
and how to put several songs on one cartridge.

For a driver-ready export choose **Raw S3K SMPS** for an arrangement with
local voices, or **SMPS package** to keep native bank addresses, envelope
and DAC bindings, resources and editable source. OpenGGF can use the native
contents via an adapter. OpenGGF currently has no direct ZIP loader.

Choose **Portable SMPS package** for a package that references eligible stock
assets from the player's ROM. Choose **OpenGGF mod** for a music replacement
JAR and enter the decimal music IDs to replace. Both use the project driver,
include redacted source by default and accept an optional SPDX license. For a
native S3K retail bank, **Store changes as a retail song patch** omits source.
An edited bank needs a matching ROM to build the delta. OpenGGF's current
package reader supports the embedded form.

Choose **Disassembly kit** for an SMPS2ASM ZIP targeting the project's driver.
**DPCM closed** quantises the exported WAV samples for DPCM playback. Optional
replacement DAC notes use hexadecimal. A ROM materialises stock files for
personal use.

Register a clean ROM under **ROM settings…** in the toolbar or the Export dialog.
Packages and kits show the filename of the registered ROM for the project's
driver and use it by default. Clear **Use ROM for stock assets** to export
without a ROM when the project has the data it needs. If a previous export
selection verifies and the game has no registered ROM, **Register previous
export ROM** appears in ROM settings.

Choose **Use another ROM for this export…** when the stock assets need a different
image, such as standalone Sonic 3 or Sonic & Knuckles. Studio keeps that
selection for the open Export dialog only. Review the matched stock assets
and provenance warnings before writing. A mismatch identifies the slot that
failed. Keep embedded retail data and ROM-materialised kits for personal use.
When you open redacted package source, the same Export dialog requires a
registered ROM or a matching image for that export to resolve stock references.

To hear the song on the Sonic 3 & Knuckles title screen, register a verified
locked-on ROM under **ROM settings…** and choose **Export… → Test in game…**.
[Test in game setup and options](14-test-in-game.md)

In the reconstruction window, choose **Export → Open as arrangement** to edit the
final sequence in the Studio timeline, piano roll and command editor. The
first hand edit marks the arrangement as **Detached from reconstruction**.
Save the project to persist that state. Returning to the reconstruction and pressing
**Apply & rebuild** opens a warning for both saved and unsaved hand edits. Cancel,
keep a sibling copy and apply, save a separate project and apply, or
explicitly overwrite the arrangement.

Make-unique, remaining DAC commands, FM6 switching, envelope semantics and other
native commands are subsequent work. The [S3K support matrix](../architecture/s3k-support.md)
records coverage for the retail importer and the remaining driver gaps.

### Classify notes in Roles

The **Roles** canvas uses voice colours and patterns that match the swatches
in the **Voice and role legend**. Notes show short tags when space allows.
Hover for the voice and patch names. Unassigned notes are grey with a **?** tag.
Gold dots mark notes with detail edits. Turn on **Show drums** to see kick,
snare and hat shapes in a separate strip. Drum hits are also available in the
Notes chip lanes.

Use the pointer icon to select a voice or role. The eye icon shows or hides
it, and the target icon highlights it on the plot. The voice controls also
mute or solo that voice in Chip playback. Drag selected notes onto
a voice row or click **Assign** to move them to that voice. Double-click a note
to focus the selection in **Notes**.

Use **New voice** to create an empty tonal or drum voice, or to create a voice
from the selection. Open **⋯** to rename, split or merge a voice. **Edit tag…**
changes its short label. Clear the field to restore the automatic tag. Studio
saves tags and swatches locally for the reconstruction and checks whether a
classification change would orphan detail edits before queuing the change.

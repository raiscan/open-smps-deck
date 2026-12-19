# OpenSMPS-Deck user guide

If you’ve never written a note for the Mega Drive, start with *Lantern walk*.
It’s eight bars long. You can hear the individual parts, pull the tune to
bits and put it back together again. Studio keeps the original for you.

1. [Get it playing](01-quick-start.md) and change one note.
2. [Write a new part](02-tutorial-first-song.md), give the song an ending,
   change the tempo and save a WAV.
3. [Find your way round Studio](03-interface-overview.md) or look up a
   [keyboard shortcut](11-keyboard-reference.md).

## Which example should I open?

Click **Start** in Studio. All six songs work without a ROM. You can also
read their [project files](../../examples/) in the repository.

| Example | Something to try |
| --- | --- |
| [Lantern walk](../../examples/lantern-walk.smps.json) | [Edit notes](07-tracker-grid.md) in the opening tune and hear the change four bars later. |
| [Signal garden](../../examples/signal-garden.smps.json) | Open the [linked choruses](08-chains-and-phrases.md) and find the rhythm section inside them. |
| [Native controls](../../examples/native-controls.smps.json) | Find the commands that make notes wobble and move between your speakers in the [recipes](recipes.md). |
| [Voices and envelopes](../../examples/voices-and-envelopes.smps.json) | Change the [FM sound](04-fm-voice-editor.md) and the way a [PSG note dies away](05-psg-envelopes.md). |
| [DAC percussion](../../examples/dac-percussion.smps.json) | Turn a [kick drum into a tom](06-dac-samples.md) and put it in the song. |
| [Evening clock](../../examples/native-evening-clock.smps.json) | See the [native bank](../architecture/native-bank-source.md) behind the music. This one’s for anyone who wants to look at the bytes. |

## Working on your own music

- [Bring music in](10-importing.md) from a cartridge dump, a recording or a Suno download.
- [Collect a set of sounds](recipes.md#your-own-instrument-catalogue) to use again in your next song.
- [Choose the right driver and tempo](12-smps-modes.md) for your project.
- [Play and export](09-playback-and-export.md) a mix, stems or driver data.
- [Test in game](14-test-in-game.md) with your own clean cartridge image.
- [Work with an agent](agents.md) through the command line or MCP, if you want to.

## Reference

The [glossary](13-glossary.md) explains the musical and hardware terms.
The [Studio reference](studio.md) covers native commands, assets, recovery
and reconstruction review. For scripts and tools, see the
[headless CLI](../../headless/README.md), [project format](../../project-core/README.md)
and [S3K support matrix](../architecture/s3k-support.md).

The earlier tracker is preserved at the `legacy-final` Git tag.

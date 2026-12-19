# Glossary

## What am I editing?

| Term | What it means in Studio |
| --- | --- |
| Project | The `.smps.json` file you open and save. Studio and the command-line tools read the same file. |
| Sequence | A reusable part. *Lantern / A* contains six notes, the choice of instrument and its settings. |
| Clip | One use of a sequence on a lane. The two *Lantern / A* clips play the same six notes in different bars. |
| Linked | Edit the music once and every clip using that source changes. A clip’s start, length and lane belong to that placement. |
| Group | A reusable section containing clips and possibly other groups. The two *Chorus* blocks in [Signal garden](08-chains-and-phrases.md) are placements of one group. |
| Lane | Where you place a part on the timeline. Each lane corresponds to a hardware channel or, for DAC, the sample playback path. |
| Piano roll | The note editor. Left to right is time, higher up is a higher pitch, and the width of a note is its duration. |
| Tick | The unit used for note positions and lengths. Tick 0 is the start. In *Lantern walk*, 12 ticks make a beat. |
| Frame | One update at the playback clock’s 60 Hz. Depending on [the driver and tempo](12-smps-modes.md), several frames can pass before the next tick. |
| Command | An instruction at a particular tick, such as a pan change or a pitch bend. Gold markers in the piano roll lead to the command list. |
| Repeat state | **RESET** starts each repetition of a sequence with its initial settings. **CARRY** lets changes such as volume reductions accumulate inside the clip. |

## What’s making the sound?

| Term | What it means |
| --- | --- |
| FM | Frequency modulation. The Yamaha YM2612 uses four operators per FM channel to make sounds ranging from a soft bell to a fairly antisocial bass. |
| Voice or patch | The settings for one FM instrument. A voice can be used on several channels. In S3K a native FM voice occupies 25 bytes. |
| Operator | A tone generator in the FM chip. A **carrier** contributes to the sound you hear. A **modulator** changes another operator’s sound. |
| Algorithm | The way those four operators connect. See the [FM voice editor](04-fm-voice-editor.md). |
| Attenuation | How much level you take away. A larger total level value on a carrier generally makes it quieter. |
| PSG | Programmable sound generator. The SN76489 family gives you three square-wave tones and a noise generator. |
| Envelope | How a sound changes over time. You can use a [volume envelope](05-psg-envelopes.md) to turn a continuous square wave into a short pluck. |
| Noise | The PSG’s hiss or buzz. In an S3K arrangement, PSG3 can switch to noise for hi-hats, crashes and other effects. |
| DAC | Digital-to-analogue converter. Here it means the YM2612 sample output, which takes the place of FM6. You still have FM1 to FM5. |
| PCM and DPCM | PCM stores sample values. DPCM stores changes between them. The S3K driver uses four-bit differences for its compressed drums. |
| Hit | A command to start a [sample](06-dac-samples.md). Another hit on that lane cuts off the first one. |
| Catalogue | A separate, searchable index of instruments and their sources. A **variant** includes the playback settings, so the same drum at two rates can have two entries. |

## What am I playing or sharing?

| Term | What it means |
| --- | --- |
| SMPS | A family of Sega sound drivers and the sequence data they play. Different games use different versions. |
| OpenSMPS | OpenGGF’s implementation of the sound driver. OpenSMPS-Deck uses it for preview and rendering. |
| S3K | Sonic 3 & Knuckles, the default driver target for new songs. |
| Native bank | A block of driver data. Studio can show the events it plays and let you inspect the instructions themselves. Try *Evening clock*. |
| ROM | A cartridge image. You need a compatible one for [Test in game](14-test-in-game.md). |
| Stem | An audio file containing one part of a mix, such as the drums or bass. When exporting from Studio you can also get one recording per chip channel. |
| Reconstruction | An attempt to work back from a recording or MIDI and stems to an arrangement that fits the chip. You can [listen and correct it](10-importing.md). |
| VGM | A log of the writes to the sound chips, with their timing. A VGM player uses those writes to play the music. |
| LUFS | A measure of perceived loudness. Studio’s listening export can target −14 LUFS. Leave mastering off for stems you’ll mix back together. |
| CLI | The command-line interface. [Headless](../../headless/README.md) means you can run it without opening a desktop window. |
| MCP | Model Context Protocol. It lets a compatible [agent](agents.md) call the project tools. |

[Back to the user guide](00-index.md)

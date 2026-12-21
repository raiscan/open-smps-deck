# Portable package driver support

Portable schema 4 targets Sonic 1 (`s1`), Sonic 2 (`s2`) or
Sonic 3 & Knuckles (`s3k`, the default). Sonic CD's FM loader has no music
or DAC implementation and `driver: scd` is rejected. Projects retain their `S3K` mode. Reconstruction can save a target before
analysis and uses its native duration clock for new classic builds. Portable and mod export default to that target and accept an
explicit driver override. See the [package contract](portable-package.md) for the bank
and asset wire format.

| Arrangement or playback feature | S1 | S2 | S3K |
|---|---|---|---|
| Editable versions 1–4 and 6 | Supported | Supported | Supported |
| v5 native banks, global voices and native control flow | Rejected | Rejected | Existing S3K native profile |
| Compiled lanes | DAC, FM1–FM5, PSG1–PSG3 | Same | Same |
| Clip gaps, partial repeats, reset/carry state and nested groups | Flattened into timed events | Same | Same |
| Repeated material in editable arrangements | Compacted into finite loops and calls | Same | Same |
| Local FM table | Up to 128 voices, order 4/3/2/1 | Up to 128 voices, order 4/2/3/1 | Up to 128 voices, order 4/3/2/1 |
| FM carrier selection | Algorithm | Algorithm | TL high bit |
| Note pitch | MIDI 12–106 FM, 48–116 PSG | Same | MIDI 12–106 FM, 45–117 PSG |
| PSG volume envelope | Slots 1–255, `80` holds | Same | Slots 1–255, `80` loops, `81`/`83` rest |
| Modulation envelopes, FM volume envelopes, SSG-EG | Rejected | Rejected | Supported in existing arrangement profile |
| PCM DAC | 95 virtual bindings, rate base 301 | 95 virtual bindings, rate base 295 | 95 virtual bindings, rate base 297 |
| Normal tempo | Countdown. At expiry, extend track durations by one pass. Header 2–255 | Accumulator. No carry extends durations by one pass. Header 1–255 | Accumulator. Carry extends durations by one pass. Header 0–255 |
| Speed shoes | Optional S3K-clock input converted to a native byte | Same | Native frame multiplier |
| ROM resources tested | REV00 and REV01 | REV00 and REV01 | Locked-on S3&K |

DAC bindings are runtime sample entries. The retail tables contain fewer
slots and use DPCM, while the portable session plays the supplied decoded
PCM without a ROM patch. At most 512 KiB of total PCM and one 32 KiB bank
are allowed. DAC occupies FM6, leaving five FM arrangement lanes. Outputs
use the chosen driver's native pitch table, chip-write ordering, envelope
behavior, timer and DAC rate. The FM table orders above describe ROM storage
order. The pinned loaders and sequencer normalize the order for chip writes,
including the [Sonic1SmpsData load-time swap](../../openggf-audio/src/main/java/com/openggf/game/sonic1/audio/smps/Sonic1SmpsData.java)
and [Sonic3kSmpsData's raw `30,38,34,3C` traversal](../../openggf-audio/src/main/java/com/openggf/game/sonic3k/audio/smps/Sonic3kSmpsData.java).

## Project playback

`TargetPlayback.prepare(project)` compiles and selects the backend from the
project's saved target. S3K uses the existing arrangement compiler, native
bank reader and pinned S3K session. S1 and S2 use the classic arrangement
compiler and portable-bank preflight, then load the bank into the pinned
Sonic 1 or Sonic 2 session. The session uses the target's DAC rate base
and supports channel masks and chip-write observers.

Reconstruction uses this path for patch and articulation probes, level and
drum balance, lead effects, bend traces, timeline and PSG-tail comparisons,
and final, vocal phrase and audition WAVs. Studio uses it for playback and reconstruction
monitoring. Catalogue audition uses the driver saved with each variant.
PSG cymbal calibration uses the target's noise clock, envelope grammar and
native duration clock. Raw S3K banks and native S3K-to-editable conversion
retain their existing native reader.

## Reconstruction DAC kits

Reconstruction uses the target profile's DAC base cycles for sample probes,
rate-byte quantization and stem slicing. The S3K default searches catalogue
sounds and nearby rates. S1 and S2 default to fixed native DAC entries
decoded by the pinned loaders from the verified cartridge in the ROM library.
S2 rates come from the decompressed driver playlist also used by Test in game.

The classic kits include kick and snare. S1 uses four fixed timpani aliases.
The raw timpani command inherits an earlier rate write, so the matcher uses
the aliases for deterministic playback. S2 fits all 17 entries, including
clap, scratch and the timpani, tom and bongo pitches. Kick, snare, clap and
tuned percussion provide drum-class priors. The editable project pairs
unchanged PCM and a native rate with the stock note locator and PCM hash.
Portable export resolves that reference from the target ROM. Test in game
matches the same PCM and rate to the original note in the cartridge's DAC
table.

The classic DAC lane has fixed output level. With suitable mapped stems the
balance fit measures drum and tonal renders through the target driver and
adjusts tonal lane gains. The native render must improve the drum-to-tone
ratio, and increases must pass the peak check. Stock PCM stays byte-identical.

`--drum-kit custom` enables catalogue and sliced PCM on S1 and S2 at target
rates. Portable playback supports 95 virtual bindings and 512 KiB of PCM
on each target. The S1 cartridge engine has room for three custom slots
with a shared 1,030-byte DPCM budget. S2 substitutes stock drums for custom
samples. Test in game reports the resulting approximations.

## Tempo conversion

Classic playback and same-target export use the saved `nativeTempo` when
present. Otherwise, classic playback and export convert the editable source
tempo byte `t` to a target header byte `b` by matching the long-run number of
duration ticks per NTSC frame.

| Driver | Load and duration rule in the pinned sequencer | Rate | Export byte |
|---|---|---|---|
| S3K (`OVERFLOW`) | The load service ticks unconditionally. The accumulator starts at `t`. Later services add `t` modulo 256 and hold the duration on carry | `1 − t/256` | `t` |
| S2 (`OVERFLOW2`) | The accumulator starts at `b` and adds `b` modulo 256 starting on the load service. Only a carry advances durations. Weight zero freezes music progression | `b/256` | `min(255, 256 − t)` |
| S1 (`TIMEOUT`) | The countdown starts at `b` and decrements starting on the load service. Reaching zero holds durations and reloads `b` | `1 − 1/b` | Nearest rate among countdowns 2–255, choosing the smaller byte for a tie |

For `n ≥ 1` frames from a cold load, the cumulative duration counts are
`n − floor(n·t/256)` on S3K, `floor((n+1)·b/256)` on S2 with `b > 0`, and
`n − floor(n/b)` on S1. S3K tempo zero ticks on every frame. Its nearest
classic bytes are both 255, with tick-rate errors of −0.392157% on S1 and
−0.390625% on S2.
At S2 weight zero the sequencer primes the tracks once and then freezes
duration progression, so exports use only 1–255.

S1 matches exactly when `256/t` is an integer in 2–255. It then holds the
same frames as S3K over the full period. S2 matches the rate for every
nonzero `t`. The cumulative counts match throughout the period when `t`
divides 256. For other bytes the counts can differ by one because the load
service and carry condition differ. For example, `0x1F` gives 225/256 on
S3K, matches that rate with S2 byte `0xE1`, and maps to S1 byte `0x08`
(224/256, or −0.444444%). These formulas describe duration timing. The track
walk can still update pitch, volume and envelopes on a held frame.

Inexact rates raise `TEMPO_APPROXIMATED` with both bytes and the signed
relative rate error `100 × (targetRate/sourceRate − 1)` as a percentage.
CLI `--strict-tempo` or MCP `strictTempo: true` rejects the export in that
case. For S1/S2 the optional speed-shoes input uses the same S3K byte scale
and conversion. The manifest stores the resulting native byte. Omitting the
input leaves the normal tempo in effect. The rate model applies once the
effect is active. Its transition phase depends on the driver's current
accumulator or countdown.

### Target-built reconstructions

S1 and S2 reconstructions both use native tempo byte `0xFF` and divider one.
Their nominal rates are `60 × 254/255` and `60 × 255/256` duration ticks per
second respectively. Both advance on the load service (presentation
index zero). S1 holds indices 254, 509, 764, and so on. S2 holds indices
255, 511, 767, and so on. Zero-based tick `k` plays at presentation
`k + floor(k/254)` on S1 or `k + floor(k/255)` on S2.

Reconstruction maps source seconds through any selected beat warp, then
selects the tick whose actual presentation is closest. Audio and reference
exports still count 60 presentations per second. The score records the
nominal `ticksPerSecond` and the editable arrangement records `nativeTempo`.
A same-target portable or mod export writes that byte directly, including
in strict-tempo mode. Explicit cross-target exports use the arrangement's
fallback S3K `tempo`. Earlier arrangements without `nativeTempo` keep
their existing S3K tempo conversion.

### PSG reconstruction on S1 and S2

Reconstruction converts the generated and catalogue PSG volume programs to
plain attenuation steps followed by a single `80` hold. S3K `81` parks at the
last level and becomes a hold. `83` explicitly silences the channel and
becomes `0F 80` if reached during a sounding gate. S3K `80` rewinds to the
start and `82 xx` jumps to byte offset `xx`. Both are expanded for the
longest sounding use of the envelope, up to 254 steps plus the hold byte.
The pinned PSG volume interpreter consumes and ignores `84 xx`. Unknown,
incomplete and non-yielding commands fall back to a hold with a reason in
the reconstruction report. The classic package compiler still validates
hand-authored and imported projects against the native grammar.

Classic catalogue variants already use `80` as a hold, including custom
envelopes without a stock reference. Fitting and assembly preserve that
interpretation. Identical programs share a slot. A flat zero envelope uses the driver's
envelope-disabled setting. Exact stock envelopes reuse their stock identity.
With `OPENSMPSDECK_S2_ROM` set, reconstruction can reuse an S2 stock envelope
within one attenuation step during the sounding gate, with silence
preserved. `report.json` records custom envelope count and bytes, stock
count, and any approximation. Test in game still applies the ROM's own
space limit and reports any further substitutions.

A classic reconstruction reserves PSG3 for noise when drums or a noise
assignment need it. Assembly writes one PSG3 noise clip, with rests and
timed volume, envelope and clock changes. The driver stays in noise mode
throughout this clip. The pinned drivers use `F3 E7` for white noise and
`F3 E3` for periodic noise, with both modes clocked by tone 3. S1 and S2
use MIDI 116 with base period 17 for the clock note. Signed detune adjusts
it to the intended period, including the closed hat's two clock rates.
Tonal layers use the remaining two PSG lanes while PSG3 is reserved.

## Arrangement commands

| Arrangement command | S1 and S2 encoding and restrictions |
|---|---|
| PAN, DETUNE | `E0 byte`, `E1 byte` |
| VOLUME, FM_VOLUME | Compute the attenuation at compile time and emit signed `E6 delta`. S1 rejects changes that would overflow its TL write |
| PSG_VOLUME | `EC delta` with the source byte-wrap/clamp rule. Rejected while an envelope is selected because the S3K command also retriggers that envelope |
| TRANSPOSE, TRANSPOSE_ADD | Compute the relative difference or add the signed byte with `E9 delta` |
| HOLD | `E7`. Long notes and interrupted notes reuse duration-only units under hold |
| MODULATION, MODULATION_OFF | `F0 delay rate delta steps`, `F4`. Parameters have the target's native timing, including the S1 step halving |
| FM_VOICE, PSG_ENVELOPE | `EF slot`, `F5 slot`. PSG slot zero disables the envelope |
| PSG_NOISE | `F3 byte`, restricted to nonzero noise on PSG3. Resetting a noise track to tone or resetting its state on a subsequent clip or repeat is rejected. A tone must rest before switching to noise |
| MODULATION_ENVELOPE, FM_VOLUME_ENVELOPE, SSG_EG | Rejected with the target and command in the error |

## Loops and calls

S1 and S2 compact repeated timed events by default. They look for counted
loops first, then for phrases to share. The search compares event bytes,
transposition and attenuation, keeps hold boundaries inline and excludes
source-relative state changes. The [additional search for short phrases](s3k-support.md#how-repeated-phrases-fit-in-the-bank)
applies only to targets using the S3K rules.
Use `render-project PROJECT OUTPUT.wav --linear` to compare playback with
the uncompressed stream. The compiler checks the final size against the
32,768-byte bank limit.

The classic portable profile uses `F7 index count pointer` for backward
loops to event starts and `F8 pointer` for calls to standalone routines
after the track's `F2` stop. A routine ends with `E3`. The `F9` return
opcode is specific to S3K among these targets. Classic banks may also use
`F6 pointer` to jump forward to an event in the same track. The reader
validates finite flow, explicit note/rest durations and duration-only
continuations. It reserves counter 0 for non-nested loops and uses one
call level, with no branches inside a loop or subroutine.

| Target | Control-flow pointer | Retail storage per track |
|---|---|---|
| S1 | Signed big-endian word relative to the second operand byte | 12 shared bytes. Up to 12 counters without calls, three return addresses without loops, or two return addresses with counter 0 reserved |
| S2 | Little-endian absolute Z80 address from the bank base | 10 shared bytes. Up to 10 counters without calls, five return addresses without loops, or four return addresses with counter 0 reserved |

Each counter occupies one byte. Counters grow up from the start of the
shared region. Return addresses grow down from its end, using four bytes
each on S1 and two on S2.

The S1 limits come from `SMPS_Track.LoopCounters` in
`s1.sounddriver.ram.asm` and `cfRepeatAtPos`, `cfJumpToGosub` and
`cfJumpReturn` in `s1.sounddriver.asm`. See `zTrack.LoopCounters` and
`zTrack.GoSubStack` in `s2.sounddriver.asm` for S2.
Schema 4 includes S2 branch pointer operands in `bank.relocations`.
Test in game installs S2 at Z80 address `$8000` in bank `$20` and
relocates those words alongside the header. S1 branch words move with their
tracks.

Headless preview tests compare NTSC PCM and native chip writes with the
linear encoding. ROM-gated tests patch a retail image and render the
installed bank through the pinned driver.

The pinned [Sonic1SmpsData](../../openggf-audio/src/main/java/com/openggf/game/sonic1/audio/smps/Sonic1SmpsData.java),
[Sonic2SmpsData](../../openggf-audio/src/main/java/com/openggf/game/sonic2/audio/smps/Sonic2SmpsData.java) and
[SmpsSequencer](../../openggf-audio/src/main/java/com/openggf/audio/smps/SmpsSequencer.java)
define headers, operators, note tables and coordination flags. The
[S1](../../openggf-audio/src/main/java/com/openggf/game/sonic1/audio/Sonic1SmpsSequencerConfig.java) and
[S2](../../openggf-audio/src/main/java/com/openggf/game/sonic2/audio/Sonic2SmpsSequencerConfig.java)
configurations select the respective tempo, modulation and envelope rules.
Relevant disassembly symbols are `InitMusicPlayback`, `TempoWait`,
`DAC_sample_rate` and `CoordFlag` in s1disasm's `s1.sounddriver.asm`. In s2disasm, see
`DecompressSoundDriver` in `s2.asm` and `zInitMusicPlayback`,
`TempoWait` and `zPSG_EnvTbl` in `s2.sounddriver.asm`. See also
[S3K support](s3k-support.md).

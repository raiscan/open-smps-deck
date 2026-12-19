# Editing an FM voice

What makes a piano sound like a piano? If you’ve just spent a while
getting six notes in the right order, it’s quite entertaining to hear
what you can turn them into without moving any of them.

Open **Start → Voices and envelopes** and play the first few bars.
*Glass keys* plays the tune on FM1. *Round bass* is on FM3. The three
little notes answering the tune are on PSG1, which we’ll [come to
next](05-psg-envelopes.md).

## Have a play with Glass keys

1. Click **S** on FM1. Hold **Shift** and drag along the timeline ruler
   from bar 1 to bar 3 to loop the first two bars.
2. Click **Voices & assets → FM voices** and choose *Glass keys*. You can
   also get here from **Commands → Linked source settings → Edit selected
   voice** when you’ve selected the clip.
3. On **Native slot 0 · YM +00**, change **Total level** from `34` to `18`.
   Click **Apply voice** and press **Play**. It should sound brighter.
4. Try changing **Feedback** from `0` to `5`. Apply it and listen again.
   Pay particular attention to the start of the note.
5. On **Native slot 1 · YM +08** and **Native slot 3 · YM +0C** change
   **Decay 1 rate** from `7` to `18` and **Sustain level** from `2` to
   `10`. Apply the voice. You’ve taken quite a lot of the ring out of it.
6. Press **Ctrl+Z** (**Cmd+Z** on a Mac) once per change and listen as
   you put it back together.

Both *Lantern / A* and *Lantern / B* use this voice. If you want the
second phrase to answer the first with a different sound, **Duplicate**
the applied voice and give the copy a name. Click **Apply voice**, select
*Lantern / B*, then choose the copy under **Commands → Linked source
settings → Source voice** and click **Apply source**.

## Why did turning it down make it brighter?

The YM2612 builds a sound out of four little sine wave generators,
called **operators**. Some go to the output. We call those **carriers**.
Others feed into another operator and change the shape of its wave.
Those are the **modulators**.

**Total level** is the amount you take *off* an operator. Changing `34`
to `18` made the first operator louder. It’s a modulator in this voice,
so you’re hearing the effect it has on the second operator. Try doing
the same thing with a carrier and listen to the difference in volume.

The four cards follow the order of the bytes in an S3&K voice. If you’re
looking at the chip registers, the middle two addresses look backwards.
That’s deliberate.

| Studio card | Operator | What it does in *Glass keys* |
| --- | --- | --- |
| Native slot 0 · YM +00 | Op 1 | Modulates Op 2. This one gets the feedback. |
| Native slot 1 · YM +08 | Op 2 | Goes to the output |
| Native slot 2 · YM +04 | Op 3 | Modulates Op 4 |
| Native slot 3 · YM +0C | Op 4 | Goes to the output |

## Algorithms and feedback

**Algorithm** sets the connections. *Glass keys* uses algorithm 4,
so you have two pairs of operators. Compare that with *Short tap* in
**Signal garden**. It uses algorithm 7, with all four operators going
straight to the output at multiples of 1, 5, 2 and 9.

| Algorithm | Carriers (you hear these) | Modulators (shape the tone) | Routing | Good starting point for |
|---|---|---|---|---|
| `0` | Op 4 | Op 1, Op 2, Op 3 | `Op 1 → Op 2 → Op 3 → Op 4 → OUT` | Thick leads, growly bass, distorted guitar |
| `1` | Op 4 | Op 1, Op 2, Op 3 | `(Op 1 + Op 2) → Op 3 → Op 4 → OUT` | Punchy brass, layered synth leads, tight bass |
| `2` | Op 4 | Op 1, Op 2, Op 3 | `Op 1 → Op 4` and `Op 2 → Op 3 → Op 4 → OUT` | Bells, electric piano, metallic percussion |
| `3` | Op 4 | Op 1, Op 2, Op 3 | `Op 1 → Op 2 → Op 4` and `Op 3 → Op 4 → OUT` | Sharp plucks, hollow leads, clavinet |
| `4` | Op 2, Op 4 | Op 1, Op 3 | `(Op 1 → Op 2 → OUT) + (Op 3 → Op 4 → OUT)` | Glass keys, warm bass, two-layer organs |
| `5` | Op 2, Op 3, Op 4 | Op 1 | `Op 1 → Op 2`, `Op 1 → Op 3`, `Op 1 → Op 4` (all `→ OUT`) | Brass stabs, pads, choir-like chords |
| `6` | Op 2, Op 3, Op 4 | Op 1 | `(Op 1 → Op 2 → OUT) + Op 3 → OUT + Op 4 → OUT` | Organ with bite, bright FM layer over clean sines |
| `7` | Op 1, Op 2, Op 3, Op 4 | None | All four `→ OUT` independently | Additive organs, soft flutes, woody percussion |

**Feedback** feeds some of Op 1’s output back into itself. At `0`
there’s none. Try `3`, `5` and `7` on a sustained note. How much of a
difference you hear depends on the level of Op 1 and where you’ve
connected it.

## What each operator parameter does

Use decimal numbers on the cards. Each operator has its own envelope.
For a bright attack that mellows into a held note, try increasing the
**Decay 1 rate** and **Sustain level** on the modulator alone.

| Field | Range | Effect |
| --- | --- | --- |
| Multiple | 0–15 | `0` is half the note frequency, `1` is the note itself, `2` is an octave up and `3` is roughly an octave and a fifth. |
| Detune | 0–7 | `0` and `4` leave the pitch alone. `1`–`3` nudge it sharp and `5`–`7` nudge it flat. |
| Total level | 0–127 | `0` is loudest. At `127` the operator is effectively silent. |
| Apply track volume | On/off | Applies track attenuation to this operator. Stored in bit 7 of the total level byte. |
| Attack rate | 0–31 | `31` gives a sharp attack. At `0` a silent operator won’t start to rise. |
| Decay 1 rate | 0–31 | How quickly it falls towards the sustain level. `0` keeps it at the peak. |
| Sustain level | 0–15 | Where the second decay starts. `0` is full level and `15` is close to silence. |
| Decay 2 rate | 0–31 | How quickly the note continues to fade. `0` holds the level while the key’s down. |
| Release rate | 0–15 | How quickly the sound dies away when you let go. `15` is quickest. |
| Rate scale | 0–3 | Increases the effect of pitch on the envelope rates. Higher values speed up the higher notes more. |
| Amplitude modulation | On/off | Allows the LFO to vary this operator’s level when the LFO and channel sensitivity are enabled. |

**Apply track volume** is worth checking if turning a part down also
changes its tone. You’ll usually want it on the carriers. Studio keeps
the flags when you change algorithm. In this particular *Glass keys*
patch they’re set on slots 2 and 3, so track volume also affects a
modulator. Try ticking slot 1 and unticking slot 2, then changing the
sequence volume.

## Editing exact native bytes

Click **Raw bytes** to jump to the 25 bytes at the bottom of the form.
Enter them in hex, separated by spaces. The positions below start at zero.

| Bytes | Contents |
| --- | --- |
| 0 | Feedback in bits 5–3 and algorithm in bits 2–0 |
| 1–4 | Detune and multiple |
| 5–8 | Rate scale and attack rate |
| 9–12 | Amplitude modulation and first decay rate |
| 13–16 | Second decay rate |
| 17–20 | Sustain level and release rate |
| 21–24 | Track volume flag and total level |

The name and operator cards share one draft. **Apply voice** commits
that draft to the project. **Apply raw bytes** applies just the bytes
and leaves the name alone. **Reload voice** discards both drafts. If
another editor changed the voice while you were typing, copy anything
you want to keep before reloading.

## If you can’t hear the change

- Check the usage count under **Local FM voices**. **New** creates an
  unused algorithm 7 patch. Assign it to a sequence before you play.
- Check the carrier levels and attack rates for your algorithm. A carrier
  with an attack rate of zero can make for a very quiet afternoon.
- Edits to a stock voice create a local copy. Check which voice the
  sequence uses, including any timed **Set FM voice** commands. Those
  references also stop **Delete unused** from removing a voice.

Next, try [PSG and modulation envelopes](05-psg-envelopes.md) or
[collect your instruments for another song](recipes.md#your-own-instrument-catalogue).

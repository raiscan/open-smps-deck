# Mega Drive visualiser

Turn an OpenSMPS-Deck arrangement into a 16:9 video. Five FM traces, the active PSG lanes,
noise and the YM2612 DAC follow separate recordings. The DAC also has a one-second
history of drum transients. The keyboard follows the written notes, and the
locomotive headlamp follows the drum level.

When a closing chord repeats progressively more slowly, the train brakes with
the music and stops on the final attack. The wheels, track and passing scenery
follow the same distance travelled. Steam keeps rising while the last note
rings out. The renderer uses the timed pitches for this cue, so it also works
when the drums drop out. It keeps cruising for a steady ending, a single
long rest or a screen recording without pitched events.

## Make a movie

Use JDK 25, the packaged headless JAR, Python 3.10 or newer, Pycairo and FFmpeg
with libx264, AAC and FFprobe. The renderer runs on little-endian hosts without
a display. Fira Sans, Fira Sans Condensed ExtraBold and DejaVu Sans Mono are
the preferred typefaces. Cairo uses the system fallback if a face is missing.

From the checkout root, set `work` to an existing private directory **outside**
the repository. Use a fresh directory for each set. The example is a synthetic
arrangement included with the project.

~~~sh
mvn -B -pl headless -am package
jar=headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar
project=examples/lantern-walk.smps.json
java -jar "$jar" export "$project" "$work/mix.wav" --format wav --loudness -14
java -jar "$jar" export "$project" "$work/stems" --format wav --stems --loudness off
java -cp "$jar" tools/visualiser/ScoreEvents.java "$project" "$work/events.json"

python3 tools/visualiser/render.py "$work/lantern.mp4" --title 'Lantern Walk' \
    --mix "$work/mix.wav" --stems "$work/stems" --events "$work/events.json"
~~~

By default the renderer produces a 1920×1080, 60 fps MP4 with Rec. 709 colour,
H.264 video and 48 kHz stereo AAC. Use `--height 2160` for 3840×2160. The
type and scope lines render at the requested size. The landscape keeps its
pixel grid. Use `--fps 30` for a smaller preview. Give a new output path for each run.

- To inspect a frame, use a `.png` filename and `--start 8.5`.
- To render an excerpt, use `--start 8.5 --seconds 4`. Times are seconds on the
  complete recording. Export the mix, stems and events from the same origin.
- `--fade 0.8` fades the picture during the final 0.8 seconds of the complete song.
- `--gain-db` applies fixed gain to the master, with no automatic peak protection.
  The default is 0 dB. Leave enough headroom for AAC encoding. The renderer
  never sums the isolated tracks to make the soundtrack.

## Use a captured screen

Add `--screen "$work/screen.mkv"` to replace the centre roll with a recording
of your own player. The picture is fitted without stretching. The screen
does not contribute audio. A 320×168 note display scales by exactly 3× or 6×
when the keyboard is shown. With just a screen and no pitch events, the movie
gets the entire centre panel.

For a ROM capture, record the stereo master and all chip outputs from the same
performance and clock. A console running near 59.92 Hz and an OpenSMPS-Deck render at
60 Hz can drift apart. Trim menus, align any startup delay on **all** streams
and provide events in capture seconds. Capture and playback inside the
emulator are separate from the visualiser.

The stem directory follows [OpenSMPS-Deck’s WAV export](../../headless/README.md#export-project-output).
Provide full-length mono or stereo PCM files named `FM1.wav` through `FM5.wav`,
`PSG1.wav` through `PSG3.wav`, `Noise.wav` and `DAC.wav`. Include silent channels
so that missing recordings are caught. The display hides the PSG3 tone scope
when the output stays below the noise floor. Noise and DAC always have their own
scopes. Trace gain is independent per lane. A retained positive resting voltage
from the chip output does not drive the meters.

## Supply timed labels

`ScoreEvents.java` reads editable arrangements using OpenSMPS-Deck’s project validation,
group expansion and target clock. It follows trimmed and repeated clips, FM
voice choices, transposition, PSG noise and drum triggers. It exports the
authored pitches. Bends, vibrato, gating and release tails remain audible and
visible in the PCM. The short DAC label marks a trigger, not the length of
the drum sample.

For a native bank or a different performance clock, supply a screen, your
own timed events, or both. The JSON is a list of entries like these.

~~~json
[
  {"lane":"FM1","start":0.0,"end":0.5,"pitch":72,"label":"Glass keys"},
  {"lane":"DAC","start":0.2,"end":0.32,"label":"Kick"}
]
~~~

Use the stem names without the extension. An event includes its start and
excludes its end. The optional pitch is a MIDI integer from 0 to 127. The
optional label names a patch or sample. In a lane with overlapping indicators
the latest start takes priority.

## Verify

Run `python3 -m unittest discover -s tools/tests -v`. The signal tests use the
standard library. With Pycairo and FFmpeg installed the tests also encode a
short synthetic movie, check its audio against a silent master, render a
4K still and reject an incomplete screen recording.

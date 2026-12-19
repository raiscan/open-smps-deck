# Your first five minutes in Studio

Let’s change one note in a tune. The interesting bit is what happens about
13 seconds later.

You can do this with the six songs that come with OpenSMPS-Deck. You don’t
need a Mega Drive, a ROM, stems or any AI tools.

## 1. Get Studio running

If you’ve already built the Studio JAR, skip to the last command.
Otherwise you’ll need Git, JDK 25 and Apache Maven. Run `mvn -version` to
check that **Maven** is using Java 25 too. The first build downloads the
dependencies. Build on the machine you’ll use for music, as the JAR includes
the JavaFX libraries for that platform.

In a terminal or PowerShell, run each line in turn.

```sh
git clone https://github.com/raiscan/open-smps-deck.git
cd open-smps-deck
mvn -B -pl studio -am package -DskipTests
java -jar studio/target/opensmpsdeck-studio-0.1.0-SNAPSHOT.jar
```

You’ll need a desktop with sound. On Linux that includes GTK and an X11
or XWayland session. FFmpeg is optional for this walkthrough.

## 2. Pick a tune

![The Start page with Lantern walk highlighted and five more examples underneath](images/start.png)

Press **▶** beside **Lantern walk** to hear the original straight away.
Press the square to stop. You can try all six songs without creating a file.

Click the **Lantern walk** title. Studio opens your own editable
copy in `~/.local/share/opensmpsdeck/examples/`. The `~` means your home
folder, including on Windows. You can use **Save as…** to put it somewhere
more convenient.

The name of the song appears beside **Play**. The line underneath tells you
which file you’re working on. For a first visit it’s `lantern-walk.smps.json`.

## 3. Listen

Press **Play**. The tune lasts about 26 seconds. Listen for three parts.

- **FM1** starts with the tune, *Lantern / A*. It goes up C, E, G.
- **FM3** plays *Stepping stones*, the bass. It changes note every two beats.
- **PSG1** answers with three much higher notes in the second bar. That’s
  *Fireflies*. Scroll down the timeline if you can’t see PSG1.

Try the little **S** beside FM1 to hear the tune on its own. Click **S**
again to bring the others back in. **Stop** ends playback. Click bar **1**
on the ruler to put the playhead back at the start.

## 4. Change the tune

1. Double-click the first **Lantern / A** clip on FM1. This gives the piano
   roll more room. On a short screen it opens the **Editor** tab.
2. Click the long third note in the piano roll, under beat **3**. It’s a
   G5. The boxes below it should read **Tick** `24`, **Length** `18` and
   **MIDI pitch** `79`.
3. Press **=** twice, without Shift. Each press raises the note a semitone.
   You should now have an A5. Alternatively, change **MIDI pitch** to `81`
   and click **Apply note**.
4. Go back to **Arrangement** if you’re using tabs. Click bar **1** on the
   ruler and press **Play**. Listen to the first bar and then the fifth.

![The third note raised to A5, with tick 24, length 18 and MIDI pitch 81 underneath](images/change-a-note.png)

You’ve just changed the tune in two places. There’s only one *Lantern / A*
**sequence**, and the two **clips** on FM1 both play it. Handy if you’ve
made the same mistake in every chorus!

Prefer the G? Use **Ctrl+Z** (**Cmd+Z** on macOS) once per change. You’ll
need two undos if you pressed **=** twice.

## 5. Keep it

Click **Save** or press **Ctrl+S** (**Cmd+S** on macOS). The asterisk beside
the title goes away and the file line changes from `UNSAVED` to `LIVE`.

Next time you run Studio, your song is under **Recent**. If you saved
changes to the original example copy, **New copy** beside the example will
give you a fresh one. You can keep both.

## Make a WAV

If you have `ffmpeg` on your path, click **Export…**, leave **WAV audio**
selected, then click **Choose output…**. Give it a new name. The default
**Master to −14 LUFS** makes a listening copy.

Without FFmpeg, the command-line tool built alongside Studio can write
the unmastered audio. Save the song first. This example uses the default
file location in a Linux or macOS shell.

```sh
java -jar headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar render-project \
  ~/.local/share/opensmpsdeck/examples/lantern-walk.smps.json ~/lantern-walk.wav --frames 1700
```

On Windows, use this in PowerShell.

```powershell
java -jar headless/target/opensmpsdeck-headless-0.1.0-SNAPSHOT.jar render-project "$HOME/.local/share/opensmpsdeck/examples/lantern-walk.smps.json" "$HOME/lantern-walk.wav" --frames 1700
```

At 60 frames per second that allows just over 28 seconds, enough for the
original eight bars. If you used **Save as…**, use the path to that file.

## If something goes wrong

| What happened | What to try |
| --- | --- |
| Maven says the release version isn’t supported | Check `mvn -version`. Set `JAVA_HOME` to your JDK 25 installation. |
| Studio says `Could not open` | Open the file from **Start → Open project…**, or try **Lantern walk** to check the installation. |
| `Preview unavailable` and no sound | Check your output device and press **Play** again. You can still export without an audio device. |
| Space types a space | Click back on the timeline. In the catalogue results Space auditions a sound. |
| The note jumped an octave | Undo, then press **=** without Shift. |
| The **Review** panel appeared | **N** starts a review note. Click **Cancel**, then **Review** to hide the panel. |
| Export mentions FFmpeg | Put `ffmpeg` on your path or try the raw WAV command above. |

Next, [write a part of your own](02-tutorial-first-song.md) or
[take a tour of Studio](03-interface-overview.md).

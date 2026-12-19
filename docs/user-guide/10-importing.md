# Bringing music into Studio

What have you got already? That decides where to start. You can do the
first three of these with just the examples that came with Studio.

| I’ve got… | Start here |
| --- | --- |
| A `.smps.json` song | **Open…** or pick it from **Start → Recent** |
| A sound I like in another project | **Voices & assets → Catalogue → Build catalogue…** |
| A native S3K project | **Open…**, then audition it in **Arrangement** |
| A short WAV or raw unsigned PCM drum hit | [DAC samples](06-dac-samples.md) |
| A WAV to compare with the song I’m writing | [Review](studio.md#review-a-reconstruction) |
| A locked-on Sonic 3 & Knuckles cartridge dump | **Import S3&K…** |
| A complete recording | [Separate the instruments](../../headless/README.md#external-stem-separation), then **Open reconstruction…** |
| A Suno download with MIDI and stems | **Import Suno folder…** |
| A reconstruction I’ve already started | **Open reconstruction…** and select its working directory |

## I only want the bass sound

There’s no need to import a whole song for that.

1. Save the project containing the bass. Open the song you want to use it in.
2. Click **Voices & assets → Catalogue → Build catalogue…**. Choose the
   saved project containing the sound. Give the new index a name.
3. Search for the voice or its source song. Click a result and press
   **Space** to hear it. Check **View variant** if the names are similar.
4. Click **Add to project**. Select the bass clip, open **Commands**,
   set **Source voice** and click **Apply source**. Play the song.

That last step is the easily missed one. Adding an FM voice puts it in the
song’s list of instruments. You still have to tell the bass to use it.
Try the [example catalogue](recipes.md#your-own-instrument-catalogue).

## What’s a native project?

Try **Start → Evening clock**. You’ll see a timeline and hear the tune,
but the data driving it is a bank of SMPS instructions. The timeline
shows what those instructions played. A loop can visit the same handful
of instructions dozens of times.

- To see what played, select a clip in **Arrangement**.
- To inspect the instructions, choose **Edit in Native bank**. Take a
  copy before changing the bytes. See [native bank projects](../architecture/native-bank-source.md).
- To drag notes around, choose **Save editable copy…**. This writes a
  separate arrangement of the preview, including the repeats you heard.
  Keep the native project as well. Some driver operations have no equivalent
  in an editable sequence.

## Starting from a cartridge

**Import S3&K…** needs a verified 4 MiB locked-on image from your own
cartridges. Pick a song by name or hex ID, then choose a new project file.
It opens as a native project like *Evening clock*. If another project is
already open, you get a separate window.

[Import S3&K music](studio.md#import-s3k-music) explains the preview length,
commands and conversion limits. [Test in game](14-test-in-game.md) goes
the other way and puts your own song into a copy of a supported game.

## Starting from a recording

A WAV doesn’t tell us which notes the bass player played. It tells us what
the bass, drums, vocals and everything else sounded like at the same time.
A reconstruction is a first pass at working backwards from that.

1. For a local WAV or MP3, follow the
   [separation and import steps](../../headless/README.md#external-stem-separation).
   Check which instrument each stem contains before building the arrangement.
   For a Suno download, pick **Import Suno folder…**, choose a separate work
   directory and check the MIDI assignments. Use **Override** and
   **Re-check** to correct them.
2. Open the resulting [reconstruction](studio.md#inspect-and-edit-a-reconstruction).
   Listen to a short, recognisable phrase against the source. A bass part
   on the vocal stem will take a fair bit of tidying up if you miss it here.
3. Save the edits you want to rebuild with. When you’re ready for ordinary
   clip and piano roll editing, open the arrangement and use **Save as…**
   to keep your own version outside the reconstruction directory.

Keep recordings, cartridge images, private arrangements and their catalogues
outside a public checkout. A catalogue can contain the actual sample data.

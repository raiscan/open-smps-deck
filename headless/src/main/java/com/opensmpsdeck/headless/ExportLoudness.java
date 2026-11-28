package com.opensmpsdeck.headless;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Optional mastering of a completed render, independent of playback and scoring. */
public enum ExportLoudness {
    OFF, STREAMING;

    private static final double TARGET = -14;
    private static final double CEILING = -1;
    // Suppress residual DC filter tails below two input PCM steps before gain.
    private static final String RESTING_GATE = "agate=threshold=0.000061:range=0:ratio=20:knee=1"
            + ":attack=0.15:release=5:detection=peak:link=maximum";

    public static ExportLoudness parse(String value) {
        return switch (value) {
            case "off" -> OFF;
            case "-14" -> STREAMING;
            default -> throw new IllegalArgumentException("Loudness must be off or -14");
        };
    }

    public record Report(Double inputLufs, Double inputDbtp, Double outputLufs, Double outputDbtp,
                         double gainDb, double maxLimiterReductionDb, double outputTrimDb) {
        public String summary() {
            return String.format(Locale.ROOT, "Master gain %+.2f dB, maximum limiter reduction %.2f dB, output trim %.2f dB",
                    gainDb, maxLimiterReductionDb, outputTrimDb);
        }
    }

    private record Measurement(Double lufs, Double dbtp) {}

    Report encode(Path raw, Path output, boolean mp3) throws IOException {
        var input = measure(raw, null);
        String center = center(raw);
        var centered = measure(raw, center);
        // An ungated result (silence or a clip shorter than the measurement window)
        // has no trustworthy loudness target.
        double gain = centered.lufs == null ? 0 : TARGET - centered.lufs;
        // Allow margin for the downsampler and for lossy encoding.
        double limiterCeiling = mp3 ? -2.5 : -1.2;
        double reduction = centered.dbtp == null ? 0 : Math.max(0, centered.dbtp + gain - limiterCeiling);
        String filter = center + ",volume=" + gain + "dB,alimiter=limit=" + Math.pow(10, limiterCeiling / 20)
                + ":attack=5:release=100:level=0:latency=1,aresample=48000";
        double trim = 0;
        for (int attempt = 0; attempt < 3; attempt++) {
            FfmpegAudio.encode(raw, output, mp3, filter + ",volume=" + trim + "dB");
            var actual = measure(output, null);
            if (actual.dbtp == null || actual.dbtp < CEILING)
                return new Report(input.lufs, input.dbtp, actual.lufs, actual.dbtp, gain, reduction, trim);
            Files.delete(output);
            trim += CEILING - actual.dbtp - 0.2;
        }
        throw new IOException("Could not reach the export true-peak ceiling");
    }

    /** Apply the selected mode at a standalone WAV writer's publish boundary. */
    public Report writeWave(Path output, WaveFileWriter writer) throws IOException {
        if (this == OFF) {
            writer.write(output);
            return null;
        }
        if (Files.exists(output, java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new java.nio.file.FileAlreadyExistsException(output.toString());
        var stage = Files.createTempDirectory(output.toAbsolutePath().getParent(), ".audio-master-");
        var raw = stage.resolve("raw.wav");
        var mastered = stage.resolve("mastered.wav");
        try {
            writer.write(raw);
            var report = encode(raw, mastered, false);
            ProjectExport.publish(mastered, output);
            return report;
        } finally {
            Files.deleteIfExists(raw);
            Files.deleteIfExists(mastered);
            Files.delete(stage);
        }
    }

    @FunctionalInterface
    public interface WaveFileWriter {
        void write(Path output) throws IOException;
    }

    private static String center(Path raw) throws IOException {
        // Subtract the constant chip bias before the zero-phase high-pass so
        // its startup and end transients cannot turn resting DC into a click.
        try (var audio = AudioSystem.getAudioInputStream(raw.toFile())) {
            var format = audio.getFormat();
            if (format.getChannels() != 2 || format.getSampleSizeInBits() != 16 || format.isBigEndian()
                    || format.getFrameSize() != 4 || format.getSampleRate() != S3kRenderer.SAMPLE_RATE)
                throw new IOException("Mastering requires a 48 kHz stereo 16-bit chip render");
            byte[] samples = new byte[16384];
            long left = 0, right = 0, frames = 0;
            for (int read; (read = audio.read(samples)) >= 0;) {
                for (int at = 0; at < read; at += 4) {
                    left += (short) ((samples[at] & 255) | samples[at + 1] << 8);
                    right += (short) ((samples[at + 2] & 255) | samples[at + 3] << 8);
                }
                frames += read / 4;
            }
            double scale = 32768.0 * Math.max(1, frames);
            return "aeval=val(0)-(" + left / scale + ")|val(1)-(" + right / scale
                    + "):c=stereo,aformat=channel_layouts=stereo,highpass=f=12:b=4096,"
                    + RESTING_GATE + ",aresample=192000";
        } catch (UnsupportedAudioFileException failure) {
            throw new IOException("Could not read unmastered PCM", failure);
        }
    }

    private static Measurement measure(Path input, String prefix) throws IOException {
        var output = FfmpegAudio.diagnose(List.of("ffmpeg", "-nostdin", "-v", "info", "-filter_threads", "1", "-i", input.toString(),
                "-af", (prefix == null ? "" : prefix + ",") + "loudnorm=print_format=json", "-f", "null", "-"),
                input.toAbsolutePath().getParent());
        int start = output.lastIndexOf('{');
        int end = output.lastIndexOf('}');
        if (start < 0 || end <= start) throw new IOException("FFmpeg did not return a loudness measurement");
        JsonObject json = JsonParser.parseString(output.substring(start, end + 1)).getAsJsonObject();
        return new Measurement(read(json, "input_i"), read(json, "input_tp"));
    }

    private static Double read(JsonObject json, String key) {
        String value = json.get(key).getAsString();
        return value.endsWith("inf") ? null : Double.valueOf(value);
    }
}

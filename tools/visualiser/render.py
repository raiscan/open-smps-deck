#!/usr/bin/env python3
"""Render a Mega Drive oscilloscope movie or one full-resolution frame."""

import argparse
import contextlib
import math
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import wave

import cairo

from panel import Display
from signals import duration, load_stems, read_events


@contextlib.contextmanager
def video(path, start, fps, frames, height):
    if path is None:
        yield lambda: None
        return
    # Fit the full screen without stretching or chopping off small indicator glyphs.
    filters = (f'fps={fps}:round=near,scale=960:{height}:flags=neighbor:'
               f'force_original_aspect_ratio=decrease,pad=960:{height}:(ow-iw)/2:(oh-ih)/2:0x10132c')
    cmd = ['ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-ss', str(start), '-i', str(path),
           '-an', '-vf', filters, '-frames:v', str(frames), '-pix_fmt', 'bgr0', '-f', 'rawvideo', '-']
    with subprocess.Popen(cmd, stdout=subprocess.PIPE) as process:
        frame = bytearray(960*height*4)
        screen = cairo.ImageSurface.create_for_data(frame, cairo.FORMAT_RGB24, 960, height)

        def read():
            screen.flush()
            if process.stdout.readinto(frame) != len(frame):
                raise ValueError('Screen capture ended before the master audio')
            screen.mark_dirty()
            return screen

        try:
            yield read
            if process.wait():
                raise ValueError('FFmpeg could not finish decoding the screen capture')
        finally:
            if process.poll() is None:
                process.kill()
            process.stdout.close()


def encoder(args, output, seconds):
    size = f'{args.height * 16 // 9}x{args.height}'
    return [
        'ffmpeg', '-nostdin', '-v', 'error', '-xerror', '-n',
        '-f', 'rawvideo', '-framerate', str(args.fps), '-pixel_format', 'bgr0',
        '-video_size', size, '-i', '-', '-ss', str(args.start), '-t', str(seconds),
        '-i', str(args.mix), '-map', '0:v:0', '-map', '1:a:0', '-map_metadata', '-1',
        '-vf', 'scale=out_color_matrix=bt709:out_range=tv:flags=bicubic+accurate_rnd,format=yuv420p,'
               'setparams=range=limited:color_primaries=bt709:color_trc=bt709:colorspace=bt709',
        '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709',
        '-color_range', 'tv', '-c:v', 'libx264', '-preset', 'fast', '-crf', '12',
        '-x264-params', 'colorprim=bt709:transfer=bt709:colormatrix=bt709',
        '-g', str(args.fps * 2), '-threads:v', '14',
        '-af', f'volume={args.gain_db}dB', '-ar', '48000', '-ac', '2',
        '-c:a', 'aac', '-b:a', '384k', '-metadata', 'title=' + args.title,
        '-movflags', '+faststart', str(output),
    ]


def render(args, output):
    total = duration(args.mix)
    seconds = total - args.start if args.seconds is None else args.seconds
    if not 0 <= args.start < total or not 0 < seconds <= total - args.start + .00001:
        raise ValueError('Choose a non-empty interval within the master WAV')
    if not -60 <= args.gain_db <= 24 or not 0 <= args.fade <= total:
        raise ValueError('Check the gain (-60 to +24 dB) and fade (0 to song length)')
    channels = load_stems(args.stems, total, read_events(args.events))
    if not args.screen and not any(scope.part.events for scope in channels.values()):
        raise ValueError('Provide a screen capture or timed events')
    display = Display(args.height // 1080, args.title, channels, total)
    frames = max(1, round(seconds * args.fps))
    started = time.monotonic()
    still = output.suffix.lower() == '.png'
    with video(args.screen, args.start, args.fps, 1 if still else frames,
               504 if display.has_pitches else 608) as read:
        def draw(i):
            t = args.start + i / args.fps
            image = display.frame(t, read())
            if args.fade and total - t < args.fade:
                c = cairo.Context(image)
                c.set_source_rgba(0, 0, 0, min(1, (1 + math.cos(math.pi*(total-t)/args.fade))/2))
                c.paint()
            return image

        if still:
            draw(0).write_to_png(str(output))
            return
        with subprocess.Popen(encoder(args, output, seconds), stdin=subprocess.PIPE) as process:
            for i in range(frames):
                process.stdin.write(draw(i).get_data())
                if (i+1) % (5*args.fps) == 0 or i == frames-1:
                    speed = (i+1) / (time.monotonic() - started)
                    print(f'{i+1}/{frames} frames at {speed:.1f} fps', flush=True)
            process.stdin.close()
            if process.wait():
                raise ValueError('FFmpeg could not finish encoding the movie')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path, help='New .mp4 movie or .png still')
    parser.add_argument('--title', required=True)
    parser.add_argument('--mix', required=True, type=Path, help='Master PCM WAV')
    parser.add_argument('--stems', required=True, type=Path, help='OpenSMPS-Deck WAV stem directory')
    parser.add_argument('--screen', type=Path, help='Synchronous movie to replace the built-in roll')
    parser.add_argument('--events', type=Path, help='Timed labels and MIDI pitches in JSON')
    parser.add_argument('--height', type=int, choices=(1080, 2160), default=1080)
    parser.add_argument('--fps', type=int, choices=(30, 60), default=60)
    parser.add_argument('--start', type=float, default=0, help='Start in seconds')
    parser.add_argument('--seconds', type=float, help='Clip length, defaults to the remaining song')
    parser.add_argument('--fade', type=float, default=0, help='Seconds to fade the picture at song end')
    parser.add_argument('--gain-db', type=float, default=0, help='Fixed gain applied to the master')
    args = parser.parse_args()
    if sys.byteorder != 'little':
        parser.error('The Cairo to FFmpeg pixel format requires a little-endian host')
    if args.output.exists() or args.output.suffix.lower() not in ('.mp4', '.png'):
        parser.error('Choose a new .mp4 or .png path')
    try:
        with tempfile.TemporaryDirectory(dir=args.output.parent) as scratch:
            temp = Path(scratch) / args.output.name
            render(args, temp)
            temp.rename(args.output)
    except (OSError, EOFError, wave.Error, ValueError, KeyError, TypeError,
            subprocess.CalledProcessError) as exc:
        parser.error(str(exc))


if __name__ == '__main__':
    main()

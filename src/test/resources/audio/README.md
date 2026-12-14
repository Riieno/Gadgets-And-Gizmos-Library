# Audio fixtures

These files contain a generated 440 Hz sine wave lasting 0.4 seconds, with two channels at 44.1 kHz. They contain no recorded music.

Regenerate with FFmpeg using `-f lavfi -i sine=frequency=440:sample_rate=44100:duration=0.4 -ac 2`, selecting `pcm_s16le` (WAV), `libmp3lame` (MP3), `libvorbis` (OGG), `flac` (FLAC), `aac` (AAC and M4A), or `libopus` (WebM). The regression checks serve them from a temporary loopback HTTP server.

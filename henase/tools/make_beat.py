"""Synthesises the page's original instrumental rap beat into public/song.mp3.

    pip install numpy lameenc && python tools/make_beat.py

Every sound is generated here; no samples or existing melodies are used.
"""
from pathlib import Path

import lameenc
import numpy as np

SR = 44100
BPM = 92
STEP = 60 / BPM / 4  # one sixteenth note
BARS = 24
N = int(round(BARS * 16 * STEP * SR))
rng = np.random.default_rng(7)

mix = np.zeros((N, 2))
send = np.zeros((N, 2))  # echo bus


def hz(midi):
    return 440 * 2 ** ((midi - 69) / 12)


def at(bar, step):
    swing = 0.14 * STEP if step % 2 == 1 else 0
    return (bar * 16 + step) * STEP + swing


def put(sig, t, gain, pan=0.0, echo=0.0):
    """Add a mono sound; tails wrap to the start so the loop is seamless."""
    idx = (int(t * SR) + np.arange(len(sig))) % N
    stereo = np.stack([sig * np.cos((pan + 1) * np.pi / 4), sig * np.sin((pan + 1) * np.pi / 4)], 1) * gain
    np.add.at(mix, idx, stereo)
    if echo:
        np.add.at(send, idx, stereo * echo)


def tt(sec):
    return np.arange(int(sec * SR)) / SR


def fade(sig, sec=0.006):
    n = int(sec * SR)
    sig[-n:] *= np.linspace(1, 0, n)
    return sig


def band(sig, lo, hi):
    spec = np.fft.rfft(sig)
    f = np.fft.rfftfreq(len(sig), 1 / SR)
    return np.fft.irfft(spec / (1 + (lo / np.maximum(f, 1)) ** 4) / (1 + (f / hi) ** 4), len(sig))


def kick():
    t = tt(0.32)
    phase = 2 * np.pi * np.cumsum(48 + 130 * np.exp(-t * 38)) / SR
    return fade(np.tanh(1.6 * np.sin(phase)) * np.exp(-t * 11) + 0.25 * rng.standard_normal(len(t)) * np.exp(-t * 400))


def clap():
    t = tt(0.3)
    env = sum(np.exp(-np.maximum(t - d, 0) * 130) * (t >= d) for d in (0, 0.011, 0.022)) * 0.6
    env = env + np.exp(-np.maximum(t - 0.03, 0) * 19) * (t >= 0.03)
    return fade(band(rng.standard_normal(len(t)), 900, 6500) * env)


def hat(decay):
    t = tt(min(0.35, 7 / decay))
    return fade(band(rng.standard_normal(len(t)), 7500, 15000) * np.exp(-t * decay))


def bass(midi, steps, slide=None):
    t = tt(steps * STEP)
    f = np.full(len(t), hz(midi))
    if slide is not None:
        k = np.clip((t / t[-1] - 0.6) / 0.25, 0, 1)
        f = hz(midi) * (hz(slide) / hz(midi)) ** k
    s = np.sin(2 * np.pi * np.cumsum(f) / SR)
    return fade(np.tanh(2.1 * s) * np.minimum(t / 0.004, 1) * np.exp(-t * 1.5), 0.03)


def pluck(midi, sec=0.9):
    """Struck-string tone with doubled, slightly detuned courses."""
    t = tt(sec)
    s = np.zeros(len(t))
    for detune in (0.9988, 1.0013):
        for k in range(1, 9):
            fk = hz(midi) * detune * k * (1 + 0.00035 * k * k)
            s += np.sin(2 * np.pi * fk * t) * np.exp(-t * (3.2 + 1.9 * k)) / k**1.15
    return fade(s * np.minimum(t / 0.0015, 1), 0.05)


def lead(midi, steps):
    t = tt(steps * STEP + 0.12)
    vib = 1 + 0.006 * np.sin(2 * np.pi * 5.4 * t) * np.clip((t - 0.16) / 0.2, 0, 1)
    ph = 2 * np.pi * np.cumsum(hz(midi) * vib) / SR
    s = np.sin(ph) + 0.32 * np.sin(2 * ph) + 0.12 * np.sin(3 * ph)
    env = np.minimum(t / 0.03, 1) * np.clip((t[-1] - t) / 0.12, 0, 1)
    return s * env


def pad(notes, steps):
    t = tt(steps * STEP + 0.4)
    s = np.zeros(len(t))
    for m in notes:
        for d in (0.997, 1.0, 1.003):
            p = 2 * np.pi * hz(m) * d * t
            s += np.sin(p) + 0.3 * np.sin(2 * p) + 0.1 * np.sin(3 * p)
    return s * np.minimum(t / 0.25, 1) * np.clip((t[-1] - t) / 0.4, 0, 1)


# D harmonic minor: Dm, Bb, Gm, A.
CHORDS = [[62, 65, 69], [58, 62, 65], [55, 62, 67], [57, 61, 64]]
ROOTS = [38, 34, 31, 33]
# (step, midi, accent)
RIFF = [
    [(0, 74, 1), (3, 77, .7), (4, 76, .8), (7, 74, .6), (10, 81, 1), (13, 77, .7), (14, 76, .6)],
    [(0, 77, 1), (3, 74, .7), (6, 70, .8), (8, 74, .7), (11, 77, .8), (14, 79, .7)],
    [(0, 79, 1), (2, 77, .6), (3, 79, .7), (6, 74, .9), (9, 70, .7), (12, 74, .8), (15, 76, .5)],
    [(0, 76, 1), (3, 73, .8), (6, 69, .8), (8, 73, .7), (10, 76, .9), (12, 79, .8), (14, 76, .6)],
]
LEAD = [[(0, 69, 6), (8, 72, 3), (12, 70, 4)], [(0, 70, 5), (6, 65, 6)],
        [(0, 67, 6), (8, 70, 3), (12, 69, 4)], [(0, 69, 7), (10, 73, 5)]]
KICKS = [[0, 7, 10], [0, 3, 10], [0, 7, 10], [0, 6, 10, 13]]

K, C = kick(), clap()
duck = np.ones(N)

for bar in range(BARS):
    c = bar % 4
    intro, brk = bar < 4, 12 <= bar < 16
    drums = not intro and not brk
    put(pad(CHORDS[c], 16), at(bar, 0), 0.016, 0, 0.3)

    for step, note, acc in RIFF[c]:
        put(pluck(note), at(bar, step) + rng.uniform(0, 0.006), 0.13 * acc * (0.7 if drums else 1), 0.25, 0.35)
        if bar >= 16 and step in (0, 10):
            put(pluck(note + 12), at(bar, step), 0.05, -0.4, 0.5)
    if brk or bar >= 16:
        for step, note, length in LEAD[c]:
            put(lead(note, length), at(bar, step), 0.075 if brk else 0.06, -0.2, 0.4)

    if drums:
        for step in KICKS[c]:
            put(K, at(bar, step), 0.62)
            i = int(at(bar, step) * SR)
            n = min(int(0.16 * SR), N - i)
            duck[i:i + n] = np.minimum(duck[i:i + n], np.linspace(0.45, 1, n))
        steps = KICKS[c] + [16]
        for a, b in zip(steps, steps[1:]):
            last = b == 16
            put(bass(ROOTS[c] + (12 if c in (2, 3) else 0), (b - a) * 0.96,
                     ROOTS[(c + 1) % 4] + 12 if last and c % 2 else None), at(bar, a), 0.34)
    if not intro:
        for step in (4, 12):
            put(C, at(bar, step), 0.3 if drums else 0.16, 0.05, 0.12)
    for step in range(0, 16, 2):
        put(hat(60), at(bar, step), (0.13 if step % 4 else 0.09) * (0.5 if intro else 1), -0.25)
    if drums:
        put(hat(14), at(bar, 14), 0.07, 0.3)
        if c in (1, 3):  # triplet roll
            for r in range(6):
                put(hat(75), at(bar, 8 if c == 1 else 12) + r * STEP * 2 / 3, 0.05 + 0.014 * r, 0.2)

# Dotted-eighth ping-pong echo, wrapped around the loop point.
echo = send
for i in range(1, 6):
    echo = np.roll(echo[:, ::-1], int(3 * STEP * SR), axis=0) * 0.5
    mix += echo * (0.9 if i == 1 else 1)

mix *= (0.35 + 0.65 * duck)[:, None]
mix = np.tanh(mix * 1.35)
mix *= 0.89 / np.abs(mix).max()

enc = lameenc.Encoder()
enc.set_bit_rate(128)
enc.set_in_sample_rate(SR)
enc.set_channels(2)
enc.set_quality(2)
data = enc.encode((mix * 32767).astype(np.int16).tobytes()) + enc.flush()
out = Path(__file__).resolve().parent.parent / "public" / "song.mp3"
out.write_bytes(data)
rms = 20 * np.log10(np.sqrt((mix**2).mean()))
print(f"{out.name}: {N / SR:.1f}s, {len(data) / 1024:.0f} KB, RMS {rms:.1f} dBFS")
for b in range(0, BARS, 4):
    seg = mix[b * N // BARS:(b + 4) * N // BARS]
    print(f"  bars {b}-{b + 3}: {20 * np.log10(np.sqrt((seg**2).mean())):.1f} dB")

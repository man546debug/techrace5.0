"""Original procedural sound design for TechRace. Generated assets: CC0-1.0.
No recordings, libraries or third-party copyrighted audio are sampled.
Run Python with NumPy. WAV mono PCM16 24 kHz; deterministic seed.
"""
from pathlib import Path
import wave
import numpy as np
ROOT = Path(__file__).resolve().parents[1] / 'app/src/main/res/raw'
ROOT.mkdir(parents=True, exist_ok=True)
sr = 24000
rng = np.random.default_rng(606)
def save(name, data):
    data = np.asarray(data)
    data = data / max(1, np.max(np.abs(data)) / .78)
    with wave.open(str(ROOT / (name + '.wav')), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((data * 32767).astype('<i2').tobytes())
# Periodic spectral design: integer harmonics eliminate loop discontinuities.
t = np.arange(sr) / sr
noise = rng.normal(0, 1, sr)
f = np.fft.rfftfreq(sr, 1/sr)
spectrum = np.fft.rfft(noise) * np.exp(-((f-2400)/1800)**2)
air = np.fft.irfft(spectrum, n=sr); air /= max(abs(air))
loop = (.22*np.sin(2*np.pi*1570*t) + .09*np.sin(2*np.pi*3140*t) +
        .04*np.sin(2*np.pi*4710*t) + .16*air)
save('turbo_loop', loop)
for name, duration, style in [('turbo_pshh',1.15,0),('turbo_flutter',1.0,1),
                              ('turbo_ssqv',.9,2),('turbo_short',.42,3)]:
    t=np.arange(int(sr*duration))/sr
    n=rng.normal(0,1,len(t)); n=np.concatenate(([0],np.diff(n))) / 4
    env=(1-np.exp(-t/.008))*np.exp(-t/(duration*.30))
    if style==1:
        env *= (.12+.88*((.5+.5*np.cos(2*np.pi*(13*t-2*t*t)))**5))
    tone = np.sin(2*np.pi*(3300*t-1000*t*t))
    s=env*(.60*n + (.22 if style==2 else .045)*tone)
    s *= np.minimum(1,(duration-t)/.025)
    save(name,s)
print('Generated original seamless loop and four original valve effects')

# Keep the approved whistle when regenerating all built-in turbo assets.
import runpy
runpy.run_path(str(Path(__file__).with_name("generate_approved_whistle.py")), run_name="__main__")

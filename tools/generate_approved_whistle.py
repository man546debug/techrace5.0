"""TechRace: approved C whistle, raised by 22%, stationary seamless PCM loop.
Original stochastic synthesis, CC0-1.0. No fixed acceleration envelope is baked in.
The app controls duration, pitch and amplitude using real telemetry.
Run Python + NumPy. Only turbo_loop.wav is changed; valve/alarm assets stay intact.
"""
from pathlib import Path
import wave
import numpy as np
SR=24000; N=SR*6
rng=np.random.default_rng(702)
def band(center,width):
    f=np.fft.rfftfreq(N,1/SR)
    y=np.fft.irfft(np.fft.rfft(rng.normal(size=N))*np.exp(-.5*((f-center)/width)**2),n=N)
    return y/np.sqrt(np.mean(y*y))
def air():
    f=np.fft.rfftfreq(N,1/SR)
    profile=(1-np.exp(-(f/800)**4))*np.exp(-(f/5200)**4)
    y=np.fft.irfft(np.fft.rfft(rng.normal(size=N))*profile,n=N)
    return y/np.sqrt(np.mean(y*y))
# Advance exactly the A/B preview random streams, then build C's approved mix.
for center,width in [(1750,160),(2050,95)]:
    band(center,width); band(center*1.23,width*3.8); air()
# Frequency-domain scale retains a periodic loop (no phase jump at the boundary).
# Band centers/widths ×1.22 match the approved higher-pitched C timbre.
f=np.fft.rfftfreq(N,1/SR)
core=band(2550*1.22,65*1.22)
skirt=band(2550*1.23*1.22,65*3.8*1.22)
profile=(1-np.exp(-(f/(800*1.22))**4))*np.exp(-(f/(5200*1.22))**4)
wind=np.fft.irfft(np.fft.rfft(rng.normal(size=N))*profile,n=N)
wind/=np.sqrt(np.mean(wind*wind))
y=.65*core+.20*skirt+.15*wind
# Preview's full-load target RMS; reserves headroom for car audio hardware.
y*=.14/np.sqrt(np.mean(y*y))
if np.max(abs(y))>.65: y*=.65/np.max(abs(y))
out=Path(__file__).resolve().parents[1]/'app/src/main/res/raw/turbo_loop.wav'
with wave.open(str(out),'wb') as w:
    w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
    w.writeframes((y*32767).astype('<i2').tobytes())
print('Approved C +22% loop:',len(y)/SR,'seconds, peak',round(np.max(abs(y)),3))

#!/usr/bin/env python3
"""Static contrast and generated-file checks, not a substitute for device testing."""
import json
import subprocess
import sys
from pathlib import Path
root = Path(__file__).resolve().parents[1]
subprocess.run([sys.executable, str(root / 'scripts/generate_design_tokens.py'), '--check'], check=True)
colors = json.loads((root / 'design/tokens.json').read_text())['colors']
def luminance(value):
    rgb = [int(value[i:i+2], 16)/255 for i in (0, 2, 4)]
    rgb = [x/12.92 if x <= .04045 else ((x+.055)/1.055)**2.4 for x in rgb]
    return .2126*rgb[0] + .7152*rgb[1] + .0722*rgb[2]
for mode in ('light', 'dark'):
    for foreground, background in [('textPrimary','background'), ('textPrimary','surface'), ('textSecondary','background'), ('textSecondary','surface'), ('interactive','background'), ('interactive','surface'), ('interactive','surfaceMuted'), ('onAction','actionPrimary'), ('textPrimary','surfaceMuted'), ('textSecondary','surfaceMuted'), ('error','surface'), ('error','surfaceMuted'), ('onError','error'), ('onErrorContainer','errorContainer'), ('success','successContainer'), ('warning','warningContainer'), ('information','informationContainer'), ('inverseText','inverseSurface'), ('identityText','identitySurface'), ('identitySecondary','identitySurface'), ('identityText','identityMark')]:
        a, b = sorted((luminance(colors[foreground][mode]), luminance(colors[background][mode])), reverse=True)
        ratio = (a+.05)/(b+.05)
        print(f'{mode}: {foreground} on {background}: {ratio:.2f}:1')
        if ratio < 4.5: raise SystemExit('Text contrast below 4.5:1')

    for background in ('surface', 'surfaceMuted'):
        a, b = sorted((luminance(colors['controlOutline'][mode]), luminance(colors[background][mode])), reverse=True)
        ratio = (a + .05)/(b + .05)
        print(f'{mode}: controlOutline on {background}: {ratio:.2f}:1')
        if ratio < 3: raise SystemExit('Control outline contrast below 3:1')

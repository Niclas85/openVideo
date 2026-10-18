#!/usr/bin/env python3
"""Compare actual paused Android preview captures; usage: capture_directory prefix.

Requires Pillow. Each PNG has a same-name UiAutomator XML. Captures must use
one controlled source at the same paused position. This checks rendered pixels,
not merely the selected controls or the serialized edit state.
"""
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from PIL import Image, ImageChops, ImageStat

root, prefix = Path(sys.argv[1]), sys.argv[2]
def frame(label):
    stem = root / f'{prefix}-{label}'
    xml = ET.parse(stem.with_suffix('.xml'))
    nodes = [n for n in xml.iter() if n.get('content-desc', '').startswith('format_preview_frame_')]
    assert len(nodes) == 1, 'Expected one visible preview frame'
    bounds = tuple(map(int, re.findall(r'\d+', nodes[0].get('bounds'))))
    assert bounds[3] - bounds[1] >= 560, 'Preview must be fully visible'
    return Image.open(stem.with_suffix('.png')).convert('RGB').crop(bounds)

baseline = frame('baseline')
results = {}
for label in ['original', 'reset']:
    actual = frame(label)
    assert actual.size == baseline.size
    # Exclude the border and the lower-right app-owned play overlay.
    roi = (5, 5, baseline.width - 150, baseline.height - 5)
    error = sum(ImageStat.Stat(ImageChops.difference(baseline.crop(roi), actual.crop(roi))).mean) / 3
    results[label + 'MeanAbsoluteError'] = error
    assert error < 2, f'{label}: old frame or geometry retained (MAE {error:.2f})'

portrait = frame('portrait')
w = baseline.height * 9 / 16
left = (baseline.width - w) / 2
expected = baseline.crop((round(left), 0, round(left + w), baseline.height)).resize(portrait.size)
roi = (5, 5, portrait.width - 5, portrait.height - 5)
error = sum(ImageStat.Stat(ImageChops.difference(expected.crop(roi), portrait.crop(roi))).mean) / 3
results['portraitCropMeanAbsoluteError'] = error
assert error < 8, f'Portrait must show centered crop, not a squeezed/stale frame (MAE {error:.2f})'
mono = frame('mono')
r, g, b = mono.crop((5, 5, mono.width - 150, mono.height - 5)).split()
chroma = sum(ImageStat.Stat(ImageChops.difference(r, g)).mean + ImageStat.Stat(ImageChops.difference(g, b)).mean) / 2
results['monoChromaError'] = chroma
assert chroma < 2, f'Paused filter not rendered (chroma {chroma:.2f})'
print(json.dumps({'status': 'passed', 'checks': results}, indent=2))

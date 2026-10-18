"""Static parity contracts. Runtime/visual parity still needs paired devices."""
from pathlib import Path
import hashlib
import json
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
android = (root / 'core/model/src/main/kotlin/com/openvideo/core/model/Effect.kt').read_text()
vm = (root / 'feature/editor/src/main/kotlin/com/openvideo/feature/editor/EditorViewModel.kt').read_text()
controls = (root / 'feature/editor/src/main/kotlin/com/openvideo/feature/editor/ui/ContextMenuSheet.kt').read_text()
swift = (root / 'ios/OpenVideoIOS/Models/EditorModels.swift').read_text()
ios_controls = (root / 'ios/OpenVideoIOS/Views/ControlPanel.swift').read_text()

def enum_block(text, name, kotlin=False):
    pattern = (r'enum class ' if kotlin else r'enum ') + name + r'\b'
    start = re.search(pattern, text).start()
    first = text.index('{', start)
    depth = 1
    for index in range(first + 1, len(text)):
        depth += (text[index] == '{') - (text[index] == '}')
        if not depth:
            return text[first + 1:index]
    raise AssertionError(name)

def camel(token):
    if token.startswith('RATIO_'):
        return 'ratio' + token.removeprefix('RATIO_').replace('_', 'x')
    chunks = token.lower().split('_')
    return chunks[0] + ''.join(c.title() for c in chunks[1:])

checked = []
for name in ['FilterPreset', 'AspectRatio', 'OverlayPosition', 'TextFont', 'EditorPreset', 'TrackingQuality']:
    source = controls if name == 'FilterPreset' else vm if name in ['EditorPreset', 'TrackingQuality'] else android
    if name == 'FilterPreset':
        choices = re.findall(r'FilterPreset\.(\w+) to "([^"]+)"', source)
    else:
        choices = re.findall(r'\b([A-Z][A-Z_0-9]*)\("([^"]+)"', enum_block(source, name, True))
    expected = {camel(k): v for k, v in choices}
    block = enum_block(swift, name)
    cases = set()
    for line in block.splitlines():
        match = re.match(r'\s*case\s+([\w, ]+)\s*$', line)
        if match:
            cases.update(v.strip() for v in match[1].split(','))
    assert cases == expected.keys(), (name, cases, expected)
    labels = dict(re.findall(r'case \.(\w+): "([^"]+)"', block))
    if name == 'TextFont':
        assert 'rawValue.capitalized' in block
        labels = {case: case.title() for case in cases}
    assert labels == expected, (name, labels, expected)
    checked.append({'contract': name, 'choices': expected, 'passed': True})

for pattern, ios_pattern, name in [
    (r'val stickers = listOf\(([^\n]+)\)', r'ChoiceRow\((\[[^\n]+\]), identifier: "sticker_choices"', 'emoji stickers'),
    (r'listOf\(("STAR"[^\n]+)\)\.forEach', r'ChoiceRow\((\[[^\n]+\]), identifier: "sticker_ascii_choices"', 'text stickers'),
]:
    a = re.findall(r'"([^"]+)"', re.search(pattern, controls)[1])
    b = re.findall(r'"([^"]+)"', re.search(ios_pattern, ios_controls)[1])
    assert a == b, (name, a, b)
    checked.append({'contract': name, 'choices': a, 'passed': True})

# Android has a base app_name table and no locale overrides or language selector.
string_tables = sorted((root / 'app/src/main/res').glob('values*/strings.xml'))
assert [p.parent.name for p in string_tables] == ['values']
base = {node.attrib['name']: node.text for node in ET.parse(string_tables[0]).getroot()}
assert base == {'app_name': 'openVideo'}
assert not list((root / 'ios/OpenVideoIOS').rglob('*.strings'))
assert 'INFOPLIST_KEY_CFBundleDisplayName: openVideo' in (root / 'ios/project.yml').read_text()
checked.append({'contract': 'resource localization', 'languages': ['base fallback'], 'effectiveValues': base,
                'note': 'Hardcoded app-owned control choices checked above; OS picker/date/playback labels remain native.', 'passed': True})
fixtures = [root / p for p in ['app/src/main/assets/people_sample.mp4', 'ios/OpenVideoIOS/Resources/people_sample.mp4']]
hashes = [hashlib.sha256(p.read_bytes()).hexdigest() for p in fixtures]
assert len(set(hashes)) == 1
checked.append({'contract': 'identical source video', 'sha256': hashes[0], 'passed': True})
print(json.dumps({'result': 'Passed', 'staticContracts': checked,
                  'limits': 'No runtime, paired screenshot, permissions, or exhaustive literal-string equivalence claim.'}, ensure_ascii=False, indent=2))

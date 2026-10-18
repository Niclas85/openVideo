"""Production-only symbol/resource seed, with source-domain mappings for review."""
from pathlib import Path
import csv
import json
import re

root = Path(__file__).resolve().parents[1]
output = root / 'parity-evidence/full-parity-2026-10-16'
output.mkdir(exist_ok=True)
roots = ['app/src/main', 'core/model/src/main', 'core/engine/src/main', 'feature/editor/src/main']
function = re.compile(r'\bfun\s+(?:<[^>]+>\s*)?(?:[\w<>,?.]+\.)?(\w+)\s*\(')
type_pattern = re.compile(r'\b(?:enum class|data class|sealed interface|class|interface|object)\s+(\w+)')
mapping = {
 'MainActivity.kt': ('APP-001;MEDIA-001;EXPORT-003;LIFECYCLE-001', 'OpenVideoApp;EditorView;ShareSheet'),
 'EditorScreen.kt': ('LAYOUT-001;PROJECT-001;PROJECT-MANAGE', 'EditorView;ProjectPicker'),
 'EditorViewModel.kt': ('EDITOR-STATE;HISTORY-001;PROJECT-001;TRACK-001;OPT-001;STAB-001', 'EditorViewModel;MediaAnalysisRules;VisionAnalyzer'),
 'ContextMenuSheet.kt': ('ACCESS-001;EDITOR-CONTROLS', 'ControlPanel'),
 'PreviewSurface.kt': ('SELECT-001;PLAY-001;LAYOUT-001', 'PreviewSurface;PlayerView;EffectRenderer.normalizedCrop'),
 'TimelinePanel.kt': ('PLAY-002;PLAY-003;FRAME-STEP;TIMELINE', 'TimelinePanel;EffectTimeline'),
 'TopActionBar.kt': ('APP-001;PROJECT-001;EXPORT-001', 'EditorView.topBar'),
 'EditingRules.kt': ('PROJECT-001;EXPORT-001', 'EditState;EditorViewModel.saveProject'),
 'SamplingAndTrimRules.kt': ('TRIM-001;STAB-001;TRACK-002', 'MediaAnalysisRules.sampleTimes;EditorViewModel'),
 'Exporter.kt': ('EXPORT-001;EXPORT-002;FRAME-001', 'VideoExporter'),
 'EffectMapper.kt': ('FILTER-001;ZOOM-001;SPEED-001;TEXT-001;STICKER-001', 'EffectRenderer;VideoExporter'),
 'PlaybackController.kt': ('PLAY-001;LIFECYCLE-001', 'EditorViewModel.player;PlayerView'),
 'EditorEngine.kt': ('APP-001;PLAY-001;EXPORT-001', 'EditorViewModel;VideoExporter'),
 'FrameGrabber.kt': ('FRAME-001;OPT-001;STAB-001;TRACK-001', 'AVAssetImageGenerator;AnalysisFrame'),
 'ObjectDetectorWrapper.kt': ('TRACK-001;TRACK-002', 'VisionAnalyzer'),
 'ProjectStorage.kt': ('PROJECT-001;PROJECT-MANAGE', 'ProjectStorage'),
 'ExportDimensions.kt': ('FORMAT-001', 'CGSize.exportDimensions;EffectRenderer.outputSize'),
}
rows = []
resources = []
for source_root in roots:
 for p in sorted((root / source_root).rglob('*')):
  if not p.is_file(): continue
  relative = str(p.relative_to(root))
  if p.suffix not in ['.kt', '.java']:
   resources.append({'source': relative, 'classification': 'support/resource', 'mapping':
      'people_sample.mp4 exact SHA' if p.name == 'people_sample.mp4' else
      'Vision native object detector; model labels/confidence are platform-specific' if p.suffix == '.tflite' else
      'OpenVideoIOS Resources/AppIcon/Theme and iOS native picker/share; see platform-boundaries.md'})
   continue
  ids, swift = mapping.get(p.name, ('DATA-SCHEMA' if '/model/' in relative else 'APP-THEME', 'EditorModels' if '/model/' in relative else 'Theme/AppColors'))
  for line_number, line in enumerate(p.read_text().splitlines(), 1):
   if line.strip().startswith(('//','*')): continue
   declarations = [('function', m[1]) for m in function.finditer(line)] + [('type', m[1]) for m in type_pattern.finditer(line)]
   for kind, name in declarations:
    classification = 'internal-support'
    if p.name == 'EditorViewModel.kt' and re.match(r'\s+fun ', line): classification = 'reachable-behavior'
    if p.name in ['MainActivity.kt','EditorScreen.kt','ContextMenuSheet.kt','TopActionBar.kt','TimelinePanel.kt','PreviewSurface.kt'] and kind == 'function': classification = 'reachable-UI-or-layout-support'
    evidence = 'Source review; current candidate runtime evidence still open'
    if (p.name == 'EditorViewModel.kt' and name == 'startObjectTracking') or (p.name == 'EditorEngine.kt' and name == 'open') or (p.name == 'PlaybackController.kt' and name == 'load'):
     classification = 'unreachable-from-current-UI'
     evidence = 'No production caller of startObjectTracking/EditorEngine.open; PlaybackController.load is only called by that unused open helper'
    rows.append({'source':relative,'line':line_number,'kind':kind,'symbol':name,'classification':classification,
                 'behaviorIDs':ids,'iOSMapping':swift,'evidence':evidence})
with (output / 'production-symbols.csv').open('w') as f:
 w=csv.DictWriter(f,fieldnames=list(rows[0]));w.writeheader();w.writerows(rows)
(output / 'resource-inventory.json').write_text(json.dumps(resources,ensure_ascii=False,indent=2)+'\n')
# Replace the whole-repository discovery seed, which had included generated Gradle files.
summary=['# Production source inventory','', 'Production roots only: app, core/model, core/engine and feature/editor src/main. Generated files and tests are excluded.','',
 f'{len(rows)} declarations and {len(resources)} resources are classified in full-parity-2026-10-16/production-symbols.csv and resource-inventory.json.', '',
 'These are source-domain mappings, not proof of complete runtime/branch parity. The behavior ledger and paired runtime/visual evidence must still close before a completion claim.']
(root / 'parity-evidence/source-inventory-full-2026-10-16.md').write_text('\n'.join(summary)+'\n')
print(json.dumps({'productionDeclarations':len(rows),'resources':len(resources),'runtimeClosure':'open'}))

from pathlib import Path
import csv
import hashlib
import json
import shutil
import re
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
out = root / 'parity-evidence/full-parity-2026-10-16'
columns = ['ID','Android source','Domain','Trigger','Preconditions','Branch/state','Android outcome','Platform boundary','Data-field trace','iOS source','Equivalence kind','Functional evidence','Cross-platform evidence','Visual evidence','Usability evidence','Evidence validity','Status']
rows=[]
fields = {'MEDIA':'mediaFileName -> copied bytes -> ProjectStorage -> configurePlayer', 'PLAY':'playheadMicros, trimInMicros, trimOutMicros, playbackSpeed, audioMuted',
'PROJECT':'id, name, createdAt, modifiedAt, mediaFileName, full EditState -> atomic JSON -> load/restore', 'HISTORY':'Snapshot.edit, boxes, selection, quality; continuous-edit boundaries',
'ZOOM':'zoomFactor, zoomKeyframes, zoomStartMicros, focusPoint, followZoomMultiplier', 'SPEED':'playbackSpeed, speedKeyframes(timeMicros,value)',
'FORMAT':'aspectCrop, canvasWidth, canvasHeight; source orientation and output dimensions', 'TRIM':'trimInMicros, trimOutMicros, absolute source and relative timeline bounds',
'AUDIO':'audioMuted; player audio session/rate; output audio track and spectral pitch', 'TEXT':'textOverlay(text,size,font,position,startMicros,endMicros)',
'STICKER':'stickerOverlay(sticker,size,position,startMicros,endMicros)', 'FILTER':'activeFilter, filterIntensity, six colorAdjustments',
'OPT':'autoOptimizeEnabled, activeFilter, filterIntensity, colorAdjustments, processing progress', 'STAB':'stabilizationEnabled, stabilizationKeyframes(focus,zoom,intensity,time)',
'TRACK':'detectedBoxes, selectedBoxID, followKeyframes, followZoomMultiplier, trackingQuality', 'EXPORT':'EditState snapshot, source time map, destination bytes, progress/cancellation',
'FRAME':'source frame time, EditState snapshot, original flag, output PNG bytes', 'PRESET':'aspectCrop, activeFilter, filterIntensity, colorAdjustments, playbackSpeed, speedKeyframes, stabilization',
'APP':'last-project preference, full persisted project and playback lifecycle', 'PREVIEW':'previewOriginal (transient) versus full saved/rendered EditState',
'LAYOUT':'source/output aspect, orientation, viewport and control rectangles', 'ACCESS':'language-independent identifiers and visible control bounds', 'SELECT':'focusPoint, follow path/selection cancellation'}

def add(key, android, trigger, outcome, ios, kind='exact', branch='positive and relevant failure/reversal', evidence=None):
 family=key.split('-')[0]
 rows.append(dict(zip(columns,[key,android,'system integration' if family in ['MEDIA','AUDIO','EXPORT','FRAME'] else 'UI/rules/persistence',trigger,
 'Authorized app; disposable source video/project; settled UI for interaction cases',branch,outcome,
 'Native Photos/AVFoundation/share boundary; see platform-boundaries.md' if family in ['MEDIA','AUDIO','EXPORT','FRAME','TRACK'] else 'App-owned behavior; native rendering/layout with the same capability',
 fields.get(family,'Project/edit state and lifecycle; detailed trace in platform-boundaries.md'),ios,kind,
 evidence or 'Candidate 5: XCTest coverage compiled; current physical execution remains open. macOS/static evidence is recorded separately.',
 'Paired Android/iPhone scenario remains unexecuted; this app has no shared backend or account protocol.',
 'Current-candidate paired screenshots not captured. Build 4 images are historical and cannot validate changed rendering/layout.',
 'Prepared UI tests explicitly reveal controls, check complete rectangles and activate visible coordinates; native execution still open.',
 '0.1.2 build 5; source-sha256.json; changed preview/export/model/layout invalidates coupled build 4 results.', 'implemented'])))

for line in (root/'parity-evidence/matrix.md').read_text().splitlines():
 if not line.startswith('| ') or line.startswith('| ID'): continue
 cells=[x.strip() for x in line.strip('|').split('|')]
 if len(cells)==9 and re.match(r'^[A-Z]+-\d+$',cells[0]):
  add(cells[0],cells[1],cells[2],cells[3],cells[4],cells[5])

new = [
('PROJECT-006','renameProject;ProjectStorage.rename','Rename current or saved project; blank/cancel/100-character limit','Validated new name persists; cancel/blank preserves original','EditorViewModel.renameProject;ProjectPicker;ProjectStorage.rename'),
('PROJECT-007','duplicateProject;ProjectStorage.duplicate','Copy current or saved project','New identity/name; edits preserved; media bytes retained/shared safely','duplicateProject;ProjectStorage.duplicate'),
('PROJECT-008','deleteProject;moveToTrash','Delete confirmation/cancel/current/saved project','Record moves to recoverable trash; source video stays; current editor clears; old autosave cannot recreate record','deleteProject;ProjectPicker;ProjectStorage.moveToTrash'),
('PROJECT-009','restoreProject;restoreDeletedProject','Restore last deletion or selected trash item','Record restored, including after relaunch; conflicts preserve existing records','restoreProject;ProjectStorage.restoreFromTrash'),
('FRAME-002','ContextAction.ExportOriginalFrame','Export original image after applying edits','Unedited source pixels/orientation and original dimensions','exportCurrentFrame(original:);VideoExporter.exportFrame(original:)'),
('FRAME-003','TimelinePanel.step','Step forward/back at boundaries and during playback','Pause and move by one source frame; clamp at trim bounds','stepFrame;TimelinePanel'),
('APP-002','MainActivity lifecycle observer','Background/foreground during playback','Playback pauses and stays paused after foreground','OpenVideoApp.scenePhase;pauseForBackground'),
('AUDIO-002','PlaybackController handleAudioFocus/noisy','Interruption or old output route disappears','Pause safely; preserve edit mute state','AVAudioSession notification observers'),
('AUDIO-003','SpeedRamp.preservePitch','Export speed change with real input audio','Output speed changes while pitch is retained','VideoExporter spectral audio algorithm'),
('EXPORT-004','Canvas.exportDimensionsFor;Exporter','Export each aspect with a smaller source video','Non-original formats use canvas dimensions; original preserves source size','EffectRenderer.outputSize;canvasSize pass-through'),
('EXPORT-006','Transformer source frame rate','Export a 60 fps source','Keep source frame rate and sample count rather than forcing 30 fps','VideoExporter.frameDuration;sourceFrameRate'),
('EXPORT-005','toSafeExportFileName','Blank/punctuation/Unicode/extension/existing destination','Safe name with one extension; no overwrite on repeated export','ProjectStorage.uniqueExportURL'),
('MEDIA-004','cancelProjectScopedWork;pendingLoadJob','Switch source/project while analysis or loading is active','Old completion cannot replace new state; work stops and progress clears','mediaSelectionVersion;AnalysisJob;generation guards'),
('MEDIA-005','validateLoadedVideo;clearCurrentVideo','Invalid video then retry valid video','Clear unusable state; show error; retry works','configurePlayer validation;unvalidated import cleanup'),
('MEDIA-006','PickVisualMedia callback','Photos selection/loading/cancel/retry','Chosen video becomes editable; cancelled/failed handoff preserves expected state','PhotosPicker;ImportedMovie;importTask;import_progress'),
('LAYOUT-002','isExpandedWidth','Rotate both directions and return to portrait','Preview/timeline/tools remain visible, scrollable and usable','EditorView geometry split;PreviewSurface viewport'),
('ACCESS-002','ContextMenuSheet hasVideo guard','Launch without a valid video','No editable tool actions; save/export disabled','ControlPanel.hasVideo;TopBarButton'),
('TRACK-004','EditSnapshot;onDetectionTap;undo/redo','Follow, adjust follow zoom, undo/redo, stop','Curve survives follow-zoom adjustment; candidate/path/quality history restored together','Snapshot;followZoomMultiplier;undo/redo'),
('TEXT-004','defaultOverlayRange;overlay setters','Add at playhead; set start/end in reverse order','Five-second default and quarter-second minimum retained','toggleText;setTextStart/End'),
('STICKER-004','defaultOverlayRange;overlay setters','Add at playhead; set start/end in reverse order','Five-second default and quarter-second minimum retained','toggleSticker;setStickerStart/End'),
('PLAY-004','loadUri;loadProject','Import new video versus reopen saved project','New selection autoplays; reopening saved project starts paused','pendingImportID;configurePlayer shouldAutoplay'),
]
for case in new: add(*case)

families=[('FILTER','filter', ['none','natural','warm','cool','vivid','portrait','landscape','night','mono','vintage','retro','fade','cinema','gold','teal','rose'],'activeFilter','testEveryFilterAdjustmentAndReset'),
('FORMAT','aspect',['original','ratio16x9','ratio9x16','ratio1x1','ratio4x3','ratio3x4','ratio21x9'],'aspectCrop','testAllFormatsAndPresetControls'),
('PRESET','preset',['reels','youtube','cinematic','smoothFollow','fastCut'],'combined edit fields','testAllFormatsAndPresetControls'),
('TEXT','text_font',['bold','serif','mono'],'textOverlay.font','testTextControlsAndAllPositionsFonts'),
('TEXT','text_position',['top','center','bottom','topLeft','topRight'],'textOverlay.position','testTextControlsAndAllPositionsFonts'),
('STICKER','sticker_position',['top','center','bottom','topLeft','topRight'],'stickerOverlay.position','testEveryStickerAndPosition'),
('STICKER','sticker',['⭐','🔥','❤️','✅','🎯','🚀'],'stickerOverlay.sticker','testEveryStickerAndPosition'),
('STICKER','sticker_ascii',['star','fire','heart','ok','target','go','wow','new','sale','like'],'stickerOverlay.sticker','testEveryStickerAndPosition')]
for family,prefix,choices,field,test in families:
 for index,choice in enumerate(choices,1):
  add(f'{family}-CHOICE-{prefix}-{index:02}',f'ContextMenuSheet {prefix} choices',f'Tap {prefix}_{choice}',f'{field} selects {choice}; preview/save/export reflect selection',
      f'ControlPanel {prefix}_{choice}',branch=f'Select {choice} from the fully visible choice row',
      evidence=f'Static choice inventory passed. OpenVideoUITests.{test} compiled; candidate 5 physical execution remains open.')
with (out/'behavior-ledger.csv').open('w') as f:
 writer=csv.DictWriter(f,fieldnames=columns);writer.writeheader();writer.writerows(rows)

reports=out/'reports'
for source in [root/'core/model/build/test-results/test',root/'core/engine/build/test-results/testDebugUnitTest',root/'feature/editor/build/test-results/testDebugUnitTest']:
 for p in source.glob('TEST-*.xml'): shutil.copy2(p,reports/p.name)
suites=[ET.parse(p).getroot().attrib for p in reports.glob('TEST-*.xml')]
unit_sources=list((root/'ios/OpenVideoIOSTests').glob('*.swift'))
ui_sources=list((root/'ios/OpenVideoIOSUITests').glob('*.swift'))
summary={'candidate':'0.1.2 build 5','androidFreshUnitTests':sum(int(s['tests']) for s in suites),
 'androidFailures':sum(int(s['failures'])+int(s['errors']) for s in suites),
 'iPhoneUnitTestsPrepared':sum(len(re.findall(r'func test',p.read_text())) for p in unit_sources),
 'iPhoneUITestsPrepared':sum(len(re.findall(r'func test',p.read_text())) for p in ui_sources),
 'currentCandidateIPhoneTestsExecuted':0,'ledgerRows':len(rows),'fullParity':'open',
 'deviceState':'Organizer is assigned to an active OpenGames test session. No openVideo device automation was started during this continuation.'}
(out/'status.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n')
paths=[*Path(root/'ios/OpenVideoIOS').rglob('*'),*unit_sources,*ui_sources,root/'ios/project.yml',root/'ios/OpenVideoIOS.xcodeproj/project.pbxproj',root/'tests/ios-model-smoke.swift',root/'tests/check-ios-parity-contract.py',root/'tests/inventory-ios-parity.py',root/'tests/update-ios-parity-ledger.py']
for directory in ['app/src/main','core/model/src/main','core/engine/src/main','feature/editor/src/main']:
 paths += list((root/directory).rglob('*'))
paths += [*root.glob('*.kts'),*root.glob('gradle/*.toml')]
for module in ['app','core/model','core/engine','feature/editor']:
 paths += list((root/module/'src/test').rglob('*')) + list((root/module/'src/androidTest').rglob('*'))
 paths += [root/module/'build.gradle.kts']
manifest={str(p.relative_to(root)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(paths) if p.is_file()}
(out/'source-sha256.json').write_text(json.dumps(manifest,indent=2)+'\n')
print(json.dumps(summary,ensure_ascii=False))

"""Replace old domain aliases with reviewed, existing behavior ledger IDs.

This reconciles source traceability only. It never promotes runtime test status.
"""
import csv
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
FOLDER=ROOT/'parity-evidence/full-parity-2026-10-16'
ledger=list(csv.DictReader((FOLDER/'behavior-ledger.csv').open()))
valid={row['ID'] for row in ledger}
base=[row['ID'] for row in ledger if '-CHOICE-' not in row['ID']]
lookup={}
def group(ids,names):
 for name in names.split():lookup[name]=ids.split()
group('PROJECT-001 PROJECT-002 PROJECT-003', 'Project StoredProjectSummary ProjectStorage TrackKind')
group('PROJECT-001 PROJECT-002 PROJECT-003 TRIM-001 SPEED-001 AUDIO-001', 'Clip Track')
group('FORMAT-001 EXPORT-004 EXPORT-006', 'Canvas AspectRatio AspectCrop')
group('ZOOM-001 ZOOM-002 ZOOM-003 TRACK-004 STAB-001', 'Zoom')
group('TRACK-001 TRACK-002 TRACK-003 TRACK-004', 'TrackFollow')
group('FILTER-001 FILTER-002 FILTER-003 FILTER-004', 'ColorFilter ColorAdjustments FilterPreset clamped')
group('SPEED-001 SPEED-002 SPEED-003', 'SpeedRamp')
group('AUDIO-001', 'AudioMute')
group('TEXT-001 TEXT-002 TEXT-003 TEXT-004', 'TextEffect TextFont TextOverlayState')
group('STICKER-001 STICKER-002 STICKER-003 STICKER-004', 'StickerEffect StickerOverlayState')
group('TEXT-002 STICKER-002', 'OverlayPosition')
group('ZOOM-002 SPEED-002 TRIM-001 TRIM-002 TRIM-003', 'shiftedBy shifted t FloatKeyframe PointKeyframe Easing')
group('SELECT-001 ZOOM-001 TRACK-002', 'NormalizedPoint Selection')
group('PROJECT-001', 'save onSaveProject')
group('PROJECT-002 PROJECT-003', 'load loadById loadLatest list summaries loadSavedProject loadProject restoreLastSession')
group('PROJECT-006', 'rename renameProject')
group('PROJECT-007', 'duplicate duplicateProject')
group('PROJECT-008', 'moveToTrash deleteProject')
group('PROJECT-009', 'restoreFromTrash trashSummaries restoreDeletedProject restoreProject')
group('PROJECT-002 PROJECT-006 PROJECT-007 PROJECT-008 PROJECT-009', 'manageProject refreshSavedProjects asProjectDate')
group('PRESET-001', 'EditorPreset applyPreset')
group('TRACK-004', 'TrackingQuality trackingQuality')
group('HISTORY-001', 'EditSnapshot undo redo rememberUndo rememberContinuousUndo finishContinuousEdit updateHistoryFlags restoreSnapshot toSnapshot')
group('PLAY-001 PLAY-002 PLAY-003 FRAME-003', 'TimelineState currentPlayheadMicros currentSourceMicros currentDurationMicros formatMicros')
group('TRACK-001 TRACK-002 TRACK-003 TRACK-004', 'DetectedBox FollowKeyframe FollowObject onFollowObject onDetectionTap stopObjectTracking calculateObjectFollowPath startFollowPreviewPlayback followSampleTimes buildFollowKeyframes grabDetections detectBoxes startObjectTracking toSavedDetectionBox centerPoint recommendedFollowZoomFactor rankForSelection bestTrackingMatch bestFollowMatch chooseFollowBox trackBoxByTemplate averageTemplateDiff grayAt trackingScore smoothTowards overlapsSameDetection normalized iouWith area smoothZoomTowards trackingQuality followFrameAt')
group('ZOOM-002 ZOOM-003 SPEED-002 SPEED-003', 'ValueKeyframe floatValueAt upsertValueKeyframe valueAt smoothedValueKeyframes smoothedValues smoothedZoomValues smoothStep easeOutCubic interpolateTo distanceTo lerp')
group('STAB-001', 'StabilizationKeyframe FrameMotion calculateStabilization makeStabilizationZoom stabilizationSampleTimes buildStabilizationKeyframes estimateFrameShift smoothedForMotion smoothedStabilizationMotion weightedWindow')
group('OPT-001', 'OptimizationResult FrameStats calculateOptimization analyzeOptimization averageStats frameStats')
group('OPT-001 STAB-001', 'analysisSampleTimes average')
group('AUDIO-001', 'RemoveAudio')
group('FILTER-001', 'ApplyFilter')
group('TEXT-001', 'AddText clearTextOverlay')
group('STICKER-001', 'AddSticker')
group('FRAME-001', 'ExportFrame FrameExportFinished onExportFrame')
group('FRAME-002', 'ExportOriginalFrame')
group('OPT-001', 'ToggleOptimize toggleOptimize')
group('STAB-001', 'ToggleStabilize toggleStabilize')
group('EXPORT-003', 'CompletedExport ExportFinished dismissCompletedExport')
group('MEDIA-003 MEDIA-005', 'onPlayerError validateLoadedVideo clearCurrentVideo')
group('MEDIA-001 MEDIA-004 PLAY-004', 'onVideoSelected loadUri updateSourceDurationFromPlayer cancelProjectScopedWork sourceUri')
group('MEDIA-002 PLAY-004', 'loadTestVideo')
group('PROJECT-004', 'scheduleAutosave persistEditState updateFirstClip')
group('PREVIEW-001', 'toggleOriginalPreview')
group('SELECT-001', 'onPreviewTap')
group('ZOOM-001 TRACK-004', 'setZoomFactor makeZoom makeFollowZoom')
group('ZOOM-002', 'addZoomKeyframe makeZoomCurve zoomKeyframes immediateZoomKeyframes')
group('ZOOM-003', 'smoothZoomKeyframes')
group('ZOOM-001 ZOOM-002 ZOOM-003 TRACK-003', 'resetZoom')
group('FORMAT-001', 'setAspectCrop resetFormat makeAspect')
group('FILTER-002', 'setFilterIntensity')
group('FILTER-003', 'setColorAdjustments')
group('FILTER-004', 'resetFilter')
group('FILTER-001 FILTER-002 FILTER-003', 'makeFilter')
group('SPEED-001', 'setSpeed resetSpeed')
group('SPEED-002', 'addSpeedKeyframe makeSpeedRamp startSpeedKeyframePlayback')
group('SPEED-003', 'smoothSpeedKeyframes')
group('TRIM-001', 'markTrimIn')
group('TRIM-002', 'markTrimOut')
group('TRIM-003', 'clearTrim')
group('TRIM-001 TRIM-002 TRIM-003', 'updateTrim applyTrimToPlayer')
group('TEXT-002', 'setTextOverlayText setTextOverlaySize setTextOverlayPosition setTextOverlayFont')
group('TEXT-003 TEXT-004', 'setTextOverlayStartToPlayhead setTextOverlayEndToPlayhead')
group('STICKER-002', 'setSticker setStickerSize setStickerPosition')
group('STICKER-003 STICKER-004', 'setStickerStartToPlayhead setStickerEndToPlayhead')
group('TEXT-004 STICKER-004', 'defaultOverlayRange')
group('TEXT-001 TEXT-002 TEXT-003', 'makeText')
group('STICKER-001 STICKER-002 STICKER-003', 'makeSticker')
group('TRACK-002 TRACK-004', 'makeCalculatedFollowZoom')
group('PLAY-001', 'togglePlayPause onPlaybackStateChanged')
group('EXPORT-001 EXPORT-005', 'onExport toSafeExportFileName')
group('EXPORT-002', 'cancelExport')
group('EXPORT-003 FRAME-001 FRAME-002', 'publishMedia')
group('APP-002 MEDIA-004 EXPORT-002', 'onCleared')
group('APP-001', 'EditorEvent ShowToast Header ControlBlock sliderColors chipColors actionButtonColors MenuColors')
group('FILTER-003', 'AdjustmentSlider')
group('ZOOM-002 ZOOM-003 SPEED-002 SPEED-003', 'KeyframeButtons')
group('TEXT-003 STICKER-003', 'RangeButtons')
group('ZOOM-001 SPEED-001 FILTER-004 FORMAT-001', 'ResetButton')
group('TEXT-002 STICKER-002', 'PositionChips')
lookup.update({name:base for name in ['Effect','EditorUiState','EditorViewModel','EditorScreen','ContextAction','onContextAction','applyEffectsToPreview','ContextMenuSheet','QuickActionButton']})
alias={'LIFECYCLE-001':['APP-002'],'APP-THEME':['APP-001'],'FRAME-STEP':['FRAME-003'],'TIMELINE':['PLAY-001','PLAY-002','PLAY-003','TRIM-001','TRIM-002','TRIM-003']}
p=FOLDER/'production-symbols.csv';rows=list(csv.DictReader(p.open()));fields=list(rows[0]);changed=0;unresolved=[]
for row in rows:
 ids=row['behaviorIDs'].split(';');replacement=[]
 for item in ids:
  if item in valid:replacement.append(item)
  elif item in alias:replacement+=alias[item]
  elif row['symbol'] in lookup:replacement+=lookup[row['symbol']]
  else:unresolved.append((row['source'],row['symbol'],item));replacement.append(item)
 replacement=list(dict.fromkeys(replacement));assert all(item in valid for item in replacement),row
 if replacement!=ids:
  row['behaviorIDs']=';'.join(replacement);row['evidence']+='; 2026-10-17 reconciled old domain alias to concrete ledger IDs; source trace only, runtime remains open';changed+=1
assert not unresolved,unresolved
with p.open('w',newline='') as stream:
 writer=csv.DictWriter(stream,fieldnames=fields);writer.writeheader();writer.writerows(rows)
print(f'Reconciled {changed} symbol rows; {len(rows)} rows reference existing behavior IDs. Runtime status unchanged.')

from __future__ import annotations

import json
import shutil
import subprocess
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MEDIA = ROOT / "playstore" / "media"
TMP = ROOT / "playstore" / "media" / "_tutorial_tmp"
INPUT_VIDEO = MEDIA / "demo-screenrecord.mp4"
LOGO = MEDIA / "logo-square-1024.png"
OUTPUT_VIDEO = MEDIA / "openvideo-anleitung-de.mp4"
OUTPUT_AUDIO = MEDIA / "openvideo-anleitung-de.wav"
FONT = Path("C:/Windows/Fonts/segoeui.ttf")


def run(cmd: list[str]) -> None:
    print(" ".join(cmd))
    subprocess.run(cmd, check=True)


def ffmpeg_path(path: Path) -> str:
    value = path.resolve().as_posix()
    if len(value) > 1 and value[1] == ":":
        value = value[0] + r"\:" + value[2:]
    return value


def write_text(name: str, text: str) -> Path:
    path = TMP / name
    path.write_text(text, encoding="utf-8")
    return path


def probe_duration(path: Path) -> float:
    raw = subprocess.check_output(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_entries",
            "format=duration",
            "-of",
            "json",
            str(path),
        ],
        text=True,
    )
    return float(json.loads(raw)["format"]["duration"])


def create_narration() -> None:
    text = (
        "So nutzt du openVideo. "
        "Oben bleibt die Videovorschau sichtbar, unten bearbeitest du Schritt fuer Schritt. "
        "Die Zeitleiste zeigt Zoom, Tempo, Schnitt und weitere Funktionen farbig an. "
        "Beim Folgen berechnet die App das Objekt im Hintergrund, zentriert es und zoomt dynamisch. "
        "Text, Sticker und Filter bleiben erhalten, auch wenn du danach schneidest. "
        "Am Ende gibst du einen Namen ein und exportierst dein fertiges Video."
    )
    text_file = TMP / "narration.txt"
    text_file.write_text(text, encoding="utf-8")
    ps = (
        "Add-Type -AssemblyName System.Speech; "
        "$s=New-Object System.Speech.Synthesis.SpeechSynthesizer; "
        "$s.SelectVoice('Microsoft Hedda Desktop'); "
        "$s.Rate=-1; $s.Volume=100; "
        f"$t=Get-Content -LiteralPath '{text_file}' -Raw -Encoding UTF8; "
        f"$s.SetOutputToWaveFile('{OUTPUT_AUDIO}'); "
        "$s.Speak($t); $s.Dispose();"
    )
    run(["powershell", "-NoProfile", "-Command", ps])


def create_title(duration: float = 4.0) -> Path:
    title = write_text("title.txt", "openVideo Anleitung")
    subtitle = write_text("subtitle.txt", "Objekt verfolgen, schneiden, Text und Export")
    out = TMP / "title.mp4"
    filters = (
        f"[1:v]scale=180:180[logo];"
        f"[0:v][logo]overlay=(W-w)/2:390,"
        f"drawtext=fontfile='{ffmpeg_path(FONT)}':textfile='{ffmpeg_path(title)}':"
        "fontcolor=white:fontsize=54:x=(w-text_w)/2:y=620,"
        f"drawtext=fontfile='{ffmpeg_path(FONT)}':textfile='{ffmpeg_path(subtitle)}':"
        "fontcolor=0xB9FF66:fontsize=29:x=(w-text_w)/2:y=700"
    )
    run(
        [
            "ffmpeg",
            "-y",
            "-f",
            "lavfi",
            "-i",
            f"color=c=0x090B12:s=720x1600:r=30:d={duration:.3f}",
            "-loop",
            "1",
            "-i",
            str(LOGO),
            "-filter_complex",
            filters,
            "-t",
            f"{duration:.3f}",
            "-an",
            "-c:v",
            "libx264",
            "-crf",
            "18",
            "-pix_fmt",
            "yuv420p",
            str(out),
        ]
    )
    return out


def create_annotated_demo() -> Path:
    callouts = {
        "preview.txt": "Vorschau bleibt sichtbar",
        "timeline.txt": "Zeitleiste mit Play-Funktion",
        "curves.txt": "Farbige Kurven zeigen die Intensitaet",
        "tools.txt": "Werkzeuge unten scrollen",
        "export.txt": "Export mit eigenem Namen",
    }
    files = {name: write_text(name, text) for name, text in callouts.items()}
    out = TMP / "annotated-demo.mp4"
    font = ffmpeg_path(FONT)
    filters = [
        "scale=720:1600,setsar=1,fps=30,format=yuv420p",
        "drawbox=x=0:y=0:w=iw:h=118:color=black@0.52:t=fill:enable='between(t,0,21)'",
        "drawbox=x=14:y=235:w=692:h=455:color=0xB9FF66@0.85:t=6:enable='between(t,0,4)'",
        f"drawtext=fontfile='{font}':textfile='{ffmpeg_path(files['preview.txt'])}':fontcolor=white:fontsize=34:x=38:y=52:box=1:boxcolor=black@0.55:boxborderw=18:enable='between(t,0,4)'",
        "drawbox=x=20:y=784:w=680:h=170:color=0x7CFF92@0.85:t=6:enable='between(t,4,8)'",
        f"drawtext=fontfile='{font}':textfile='{ffmpeg_path(files['timeline.txt'])}':fontcolor=white:fontsize=34:x=38:y=52:box=1:boxcolor=black@0.55:boxborderw=18:enable='between(t,4,8)'",
        "drawbox=x=20:y=945:w=680:h=215:color=0xFF8B3D@0.9:t=6:enable='between(t,8,12)'",
        f"drawtext=fontfile='{font}':textfile='{ffmpeg_path(files['curves.txt'])}':fontcolor=white:fontsize=31:x=38:y=52:box=1:boxcolor=black@0.55:boxborderw=18:enable='between(t,8,12)'",
        "drawbox=x=20:y=1190:w=680:h=365:color=0x47C7FF@0.9:t=6:enable='between(t,12,16)'",
        f"drawtext=fontfile='{font}':textfile='{ffmpeg_path(files['tools.txt'])}':fontcolor=white:fontsize=34:x=38:y=52:box=1:boxcolor=black@0.55:boxborderw=18:enable='between(t,12,16)'",
        "drawbox=x=610:y=82:w=92:h=92:color=0xFFFFFF@0.9:t=6:enable='between(t,16,21)'",
        f"drawtext=fontfile='{font}':textfile='{ffmpeg_path(files['export.txt'])}':fontcolor=white:fontsize=34:x=38:y=52:box=1:boxcolor=black@0.55:boxborderw=18:enable='between(t,16,21)'",
    ]
    run(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(INPUT_VIDEO),
            "-vf",
            ",".join(filters),
            "-an",
            "-c:v",
            "libx264",
            "-crf",
            "20",
            "-preset",
            "medium",
            "-pix_fmt",
            "yuv420p",
            str(out),
        ]
    )
    return out


def create_outro(duration: float) -> Path:
    title = write_text("outro-title.txt", "Fertig zum Teilen")
    subtitle = write_text("outro-subtitle.txt", "Tutorial, Demo oder Play-Store-Video")
    out = TMP / "outro.mp4"
    filters = (
        f"drawtext=fontfile='{ffmpeg_path(FONT)}':textfile='{ffmpeg_path(title)}':"
        "fontcolor=white:fontsize=54:x=(w-text_w)/2:y=630,"
        f"drawtext=fontfile='{ffmpeg_path(FONT)}':textfile='{ffmpeg_path(subtitle)}':"
        "fontcolor=0x47C7FF:fontsize=30:x=(w-text_w)/2:y=715"
    )
    run(
        [
            "ffmpeg",
            "-y",
            "-f",
            "lavfi",
            "-i",
            f"color=c=0x090B12:s=720x1600:r=30:d={duration:.3f}",
            "-vf",
            filters,
            "-an",
            "-t",
            f"{duration:.3f}",
            "-c:v",
            "libx264",
            "-crf",
            "18",
            "-pix_fmt",
            "yuv420p",
            str(out),
        ]
    )
    return out


def concat_video(parts: list[Path]) -> Path:
    video_only = TMP / "video-only.mp4"
    concat_file = TMP / "concat.txt"
    concat_file.write_text(
        "\n".join(f"file '{part.resolve().as_posix()}'" for part in parts),
        encoding="utf-8",
    )
    run(
        [
            "ffmpeg",
            "-y",
            "-f",
            "concat",
            "-safe",
            "0",
            "-i",
            str(concat_file),
            "-vf",
            "fps=30,format=yuv420p",
            "-an",
            "-c:v",
            "libx264",
            "-crf",
            "20",
            "-preset",
            "medium",
            str(video_only),
        ]
    )
    return video_only


def mux_audio(video_only: Path) -> None:
    duration = probe_duration(video_only)
    run(
        [
            "ffmpeg",
            "-y",
            "-i",
            str(video_only),
            "-i",
            str(OUTPUT_AUDIO),
            "-filter_complex",
            f"[1:a]apad,atrim=0:{duration:.3f},volume=0.95[a]",
            "-map",
            "0:v:0",
            "-map",
            "[a]",
            "-c:v",
            "copy",
            "-c:a",
            "aac",
            "-b:a",
            "160k",
            "-movflags",
            "+faststart",
            str(OUTPUT_VIDEO),
        ]
    )


def main() -> None:
    if not INPUT_VIDEO.exists():
        raise FileNotFoundError(INPUT_VIDEO)
    if not LOGO.exists():
        raise FileNotFoundError(LOGO)
    if TMP.exists():
        shutil.rmtree(TMP)
    TMP.mkdir(parents=True)
    try:
        create_narration()
        title = create_title()
        demo = create_annotated_demo()
        audio_duration = probe_duration(OUTPUT_AUDIO)
        outro_duration = max(5.0, audio_duration + 0.6 - probe_duration(title) - probe_duration(demo))
        parts = [title, demo, create_outro(outro_duration)]
        video_only = concat_video(parts)
        mux_audio(video_only)
    finally:
        shutil.rmtree(TMP, ignore_errors=True)
    print(f"Created {OUTPUT_VIDEO}")


if __name__ == "__main__":
    main()

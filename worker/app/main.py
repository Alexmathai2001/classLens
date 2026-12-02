"""Evidence-extraction worker. Returns measurements only; scoring and verdict live in the Java backend."""
import os
import subprocess
import uuid
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel

from . import transcript_features, video_features
from .transcribe import transcribe
from .vtt import parse_vtt

app = FastAPI(title="classlens-worker")
DATA = os.getenv("DATA_DIR", "/data")


class AnalyzeRequest(BaseModel):
    video_path: str | None = None   # file already on the shared volume
    url: str | None = None          # or a link (downloaded with yt-dlp)
    vtt_path: str | None = None     # optional Zoom transcript


def _duration(path: str) -> float:
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
                         capture_output=True, text=True)
    return float(out.stdout.strip() or 0)


def _download(url: str) -> str:
    dest = os.path.join(DATA, "downloads", uuid.uuid4().hex)
    os.makedirs(dest, exist_ok=True)
    r = subprocess.run(["yt-dlp", "-f", "mp4/best", "-o", f"{dest}/video.%(ext)s", url], capture_output=True, text=True)
    files = os.listdir(dest)
    if r.returncode != 0 or not files:
        raise HTTPException(422, f"Could not fetch link: {r.stderr[-200:]}")
    return os.path.join(dest, files[0])


@app.get("/health")
def health():
    return {"ok": True}


@app.post("/analyze")
def analyze(req: AnalyzeRequest):
    path = req.video_path or (req.url and _download(req.url))
    if not path or not os.path.exists(path):
        raise HTTPException(400, "video not found")
    try:
        duration = _duration(path)
    except ValueError:
        duration = 0
    if duration <= 0:
        raise HTTPException(422, "The file could not be read as a video. Please upload an mp4 recording.")
    source = "vtt" if req.vtt_path else "whisper"
    segs = parse_vtt(req.vtt_path) if req.vtt_path else transcribe(path)
    # sample the tutor tile while the tutor speaks; without speaker labels, sample whenever anyone speaks
    times = transcript_features.tutor_times(transcript_features.prepare(segs)) if req.vtt_path \
        else [(s.start + s.end) / 2 for s in segs if s.end - s.start >= 4.0]
    return {
        "duration_s": round(duration),
        "transcript_source": source,
        "transcript": transcript_features.analyze(segs, duration),
        "video": video_features.analyze(path, times),
    }

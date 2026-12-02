"""Fallback ASR when no VTT is supplied. Runs locally (faster-whisper) so audio never leaves the machine.
No speaker labels are produced: downstream code marks speakers_available=False and degrades.

Audio is decoded with ffmpeg and handed to Whisper as an array, so we don't depend on PyAV's file API
(its newer releases broke faster-whisper's own decoder)."""
import os
import subprocess
import numpy as np
from .vtt import Segment


def _decode(path: str) -> np.ndarray:
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", path, "-vn", "-ac", "1", "-ar", "16000", "-f", "f32le", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32)


def transcribe(video_path: str) -> list[Segment]:
    from faster_whisper import WhisperModel  # lazy: heavy import
    model = WhisperModel(os.getenv("WHISPER_MODEL", "small"), device="cpu", compute_type="int8")
    segments, _ = model.transcribe(_decode(video_path), vad_filter=True)
    return [Segment(s.start, s.end, None, s.text.strip()) for s in segments]

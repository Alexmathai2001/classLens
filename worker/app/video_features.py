"""Frame evidence from the tutor's video tile.

8x8 recordings are screen shares: the tutor appears only in a small tile in the top-right corner, which shows
the *active speaker*. So we (1) crop that tile, (2) sample it while the tutor is speaking, and (3) classify each
sample against the official 8x8 logo background (reference/tile_logo.png - branding only, no people):

  bg_person      logo background visible with a person on top   -> background kept, camera on
  not_visible    logo with nobody on it                         -> camera off or room too dark to see the tutor
  person_no_bg   a face with some other background              -> background not used (or a student speaking)
  none           tile absent / screen content / dark            -> ambiguous (layout change), not penalised

Everything runs locally; no frame leaves the worker.
"""
import os
import cv2
import numpy as np

REF_PATH = os.path.join(os.path.dirname(__file__), "..", "reference", "tile_logo.png")
_face = cv2.CascadeClassifier(cv2.data.haarcascades + "haarcascade_frontalface_default.xml")
TILE_W, TILE_H, ROI_H = 320, 180, 130   # compare only the logo glyph area (name label sits below)
BRIGHT = 170
MIN_PERSON_FRAMES = 5   # below this, a background share is noise, so report it as unmeasured


def _load_ref():
    ref = cv2.imread(REF_PATH)
    if ref is None:
        return None, None
    g = cv2.cvtColor(cv2.resize(ref, (TILE_W, TILE_H)), cv2.COLOR_BGR2GRAY)[:ROI_H]
    return g, g > BRIGHT


_REF, _REF_MASK = _load_ref()


def crop_tile(frame):
    h, w = frame.shape[:2]
    t = frame[0:int(h * 0.1667), int(w * 0.8333):w]
    return cv2.resize(t, (TILE_W, TILE_H))


def classify_tile(tile) -> dict:
    gray = cv2.cvtColor(tile, cv2.COLOR_BGR2GRAY)
    roi = gray[:ROI_H]
    faces = _face.detectMultiScale(gray, 1.1, 4, minSize=(28, 28))
    face_light = None
    if len(faces):
        x, y, w, h = max(faces, key=lambda f: f[2] * f[3])
        face_light = float(gray[y:y + h, x:x + w].mean())
    if _REF is None:
        return {"kind": "person_no_bg" if len(faces) else "none", "face_light": face_light}
    m = roi > BRIGHT
    recall = (m & _REF_MASK).sum() / max(_REF_MASK.sum(), 1)
    precision = (m & _REF_MASK).sum() / max(m.sum(), 1)
    overlay = float((np.abs(roi.astype(int) - _REF.astype(int)) > 45).mean())
    logo = recall > 0.45 and precision > 0.6
    if logo and overlay < 0.07 and not len(faces):
        kind = "not_visible"
    elif logo:
        kind = "bg_person"
    elif len(faces):
        kind = "person_no_bg"
    else:
        kind = "none"
    return {"kind": kind, "face_light": face_light, "logo": round(float(recall), 2), "overlay": round(overlay, 2)}


def analyze(video_path: str, times: list[float] | None = None, max_frames: int = 45) -> dict:
    """times: seconds at which the tutor is speaking (from the transcript). Falls back to uniform sampling."""
    cap = cv2.VideoCapture(video_path)
    fps = cap.get(cv2.CAP_PROP_FPS) or 25
    total = cap.get(cv2.CAP_PROP_FRAME_COUNT) / fps
    if not times:
        times = list(np.linspace(30, max(total - 30, 31), max_frames))
    elif len(times) > max_frames:
        times = [times[i] for i in np.linspace(0, len(times) - 1, max_frames).astype(int)]
    counts = {"bg_person": 0, "not_visible": 0, "person_no_bg": 0, "none": 0}
    lights, timeline, off_times = [], [], []
    for t in times:
        cap.set(cv2.CAP_PROP_POS_FRAMES, int(t * fps))
        ok, frame = cap.read()
        if not ok:
            continue
        c = classify_tile(crop_tile(frame))
        counts[c["kind"]] += 1
        if c["face_light"] is not None:
            lights.append(c["face_light"])
        if c["kind"] == "not_visible":
            off_times.append(round(t))
        timeline.append({"t": round(t), "kind": c["kind"]})
    cap.release()
    n = max(sum(counts.values()), 1)
    persons = counts["bg_person"] + counts["person_no_bg"]
    return {
        "frames_sampled": n,
        "counts": counts,
        "background_share": round(counts["bg_person"] / persons, 3) if persons >= MIN_PERSON_FRAMES else None,
        "not_visible_ratio": round(counts["not_visible"] / n, 3),
        "not_visible_times": off_times[:6],
        "face_light_median": round(float(np.median(lights)), 1) if lights else None,
        "low_light_ratio": round(float(np.mean([l < 80 for l in lights])), 3) if lights else None,
        "timeline": timeline,
    }

# ClassLens

Assesses the quality of an 8x8 online class recording (Poor / Average / Good / Excellent) and explains the verdict with timestamped evidence.

**Design:** a Python worker *measures* (transcript, speakers, frames); a Java Spring Boot backend *judges* (rubric, scoring, explanation, UI). The rubric mirrors the criteria reviewers actually use: 8x8 background, tutor visible and well lit, rapport-building intro, new-joiner introductions, individual questions, homework, conclusion. Recording-quality problems are reported separately so a bad connection isn't mistaken for bad teaching.

## Run

    docker compose up --build                        # http://localhost:8080
    APP_PASSWORD=secret docker compose up --build    # password-protect a hosted instance

Upload an mp4 (or paste a link). Adding the Zoom `.vtt` transcript skips speech-to-text and enables speaker-based checks.

Without Docker: `cd worker && pip install -r requirements.txt && uvicorn app.main:app --port 8001`, then `cd backend && mvn package && java -jar target/classlens-0.1.0.jar` (set `DATA_DIR` to a writable folder shared by both).

## Data handling

Recordings are processed locally (Whisper, OpenCV), never sent to third-party services, and deleted after analysis. Media and transcripts are git-ignored. `Explainer` is the single place an LLM could be plugged in, given only extracted evidence.

## Calibration

`python worker/calibrate.py <samples dir>` prints extracted signals per tier (folders: excellent, good, average, weak, quality issue, demo, each with an mp4 and a .vtt). Weights live in `Rubric.java`, thresholds in `application.yml`.

## Calibration results (6 sample recordings)

Findings that shaped the rubric:
- Recordings are screen shares; the tutor is a small top-right tile showing the *active speaker*. Video checks crop that tile and sample it while the tutor is speaking (from the transcript), then compare it with the official 8x8 logo background (`worker/reference/tile_logo.png`, branding only).
- Zoom's "Audio shared by <tutor>" is lesson-video playback, not the tutor speaking. It is excluded from question/homework/intro/closing cues; rates are per interactive minute.
- A mostly non-English transcript (the Malayalam demo; English-stopword ratio 0.26 vs >=0.43) makes wording-based checks unreliable, so they are skipped instead of scored as failures.

| Sample | Reviewer label | Score | App verdict |
|---|---|---|---|
| excellent (B472) | Excellent | 96.4 | Excellent |
| demo (Malayalam) | Excellent | 89.8 | Excellent (text checks skipped) |
| good (B435) | Good | 67.0 | Good |
| average (B435) | Average | 32.6 | Average (low confidence: tutor mostly not visible) |
| weak (B482) | Weak | 57.6 | **Average** (miss) |
| quality issue (B392) | Known quality issues | 44.4 | Average, flagged: no 8x8 background |

Honest limits: thresholds (85 / 62 / 30) were fitted to six recordings, so expect boundary errors. The weak and average samples are not separable with the current features (the weak class's problems - abrupt start, no self-introduction, camera off twice - are subtle), and "Poor" only triggers on a very low score. Tone and energy are not measured. Text cues assume English.

## Whisper path (no transcript supplied)

Tested on a 7-minute clip with no `.vtt`: transcription takes ~0.2x real time on 8 CPU cores with the `small` model (a one-hour class is roughly 12 minutes), so the UI shows progress and `WHISPER_MODEL` can be set smaller. Whisper gives no speaker labels, so the interaction check is reported as *not measured* and the quality notes say why; the intro, homework and conclusion checks still run on the text. Video sampling then follows speech times instead of tutor-only times. A background share needs at least 5 frames showing a face, otherwise it is *not measured* (some stretches of a recording hide the tutor's tile entirely).
Audio is decoded with ffmpeg and passed to Whisper as an array, because current PyAV releases break faster-whisper's own decoder.

## Deployment

The app is deployed via cloudflare tunneling. So while testing the deployed version if you find any issue with connecting, please let me know so that i can provide with new link for reviewing the application. 

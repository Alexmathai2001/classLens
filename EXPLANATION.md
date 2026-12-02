## ClassLens: approach, AI use and limits

**Approach.** I split the problem into measuring and judging. A Python worker extracts evidence: a transcript (the Zoom .vtt if supplied, otherwise local Whisper), speaker turns, and frames from the tutor's top-right tile. A Java Spring Boot backend applies a weighted rubric (8x8 background, tutor visible and lit, rapport-building intro, new-joiner introductions, individual questions, homework, conclusion), maps the score to Poor/Average/Good/Excellent, and writes an explanation citing timestamps. Recording-quality problems are reported separately, so a bad connection isn't mistaken for bad teaching.

**Calibration.** I studied the six samples and the reviewer feedback before choosing checks. Findings that changed the design: the tutor is only a small active-speaker tile, so I crop it instead of analysing the whole screen; "Audio shared by" is lesson-video playback and is excluded from tutor speech; and the Malayalam demo cannot be judged by English wording, so text checks are marked "not measured" rather than failed.

**AI use.** I used Claude Code throughout, for scaffolding, debugging and iteration. Some key moments: OpenCV 5 dropped Haar cascades, PyAV broke Whisper's decoder, Cloudflare's tunnel rejected large uploads (fixed with chunked uploads), and an async bug ran analysis on the request thread. I verified each fix by running it, not by trusting it.

**Privacy.** Recordings are processed only locally, never sent to third-party AI services, and deleted after analysis. No LLM is called; `Explainer` is the single place one could be added once the organiser approves a service.

**Results and limits.** Four of six samples match reviewer labels (excellent, demo, good, average). The weak sample scores Average, a miss: its problems are subtle and the current features can't separate it from average. Thresholds were fitted to six recordings, so expect boundary errors. Tone and energy aren't measured.

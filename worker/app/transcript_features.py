"""Evidence from the transcript. Patterns are deliberately broad: transcripts are noisy
(Malayalam/Hinglish speech comes out garbled), so we look for cues and rates, not exact wording.

Zoom labels the audio of a played lesson video "Audio shared by <tutor>". That is playback, not the tutor
speaking: it is excluded from questions, homework and intro/closing cues and reported as its own share."""
import re
from collections import Counter
from .vtt import Segment

HOMEWORK = re.compile(r"\b(homework|home work|hw|assignment|do (it )?at home)\b", re.I)
PRAISE = re.compile(r"\b(good|great|excellent|well done|very nice|nice|super|perfect|awesome|wonderful|bravo|correct)\b", re.I)
PLAYBACK = re.compile(r"^audio shared by\s+", re.I)
GREETING = re.compile(r"\b(hello|hi|good (morning|evening|afternoon)|welcome|how are you|how was your)\b", re.I)
RAPPORT = re.compile(r"\b(how are you|how was|how's your|did you have|what did you do|tell me about|how is everyone)\b", re.I)
NEW_JOINER = re.compile(r"\b(introduce yourself|tell (me|us) your name|your name|new (joiner|student|friend|member)|self[- ]introduction)\b", re.I)
CLOSING_STRONG = re.compile(r"\b(next (class|week|session|time)|see you|that's (it|all)|that is (it|all)|recap|summar(y|ise|ize)|today we (learn|learnt|learned)|tomorrow)\b", re.I)
CLOSING_WEAK = re.compile(r"\b(bye|good night|thank you|thanks|all the best)\b", re.I)
STOPWORDS = set("the is are you to a and of in it that this we i on for what so okay now can your be have do not with at they he she will but if all me my there here yes no how one then just like".split())
MIN_ENGLISH = 0.33   # below this the transcript is mostly non-English ASR gibberish; text cues are unreliable
AUDIO_ISSUE = re.compile(r"\b(can'?t hear|cannot hear|not audible|voice (is )?(breaking|cutting)|not clear|network|connection|echo|you are muted|unmute)\b", re.I)


def prepare(segs: list[Segment]) -> list[Segment]:
    """Normalise speaker names and flag playback segments (stored on a copy)."""
    out = []
    for s in segs:
        playback = bool(s.speaker and PLAYBACK.match(s.speaker))
        name = PLAYBACK.sub("", s.speaker) if s.speaker else None
        n = Segment(s.start, s.end, name, s.text)
        n.playback = playback  # type: ignore[attr-defined]
        out.append(n)
    return out


def tutor_name(segs: list[Segment]) -> str | None:
    words = Counter()
    for s in segs:
        if s.speaker:
            words[s.speaker] += len(s.text.split())
    return words.most_common(1)[0][0] if words else None


def tutor_times(segs: list[Segment], min_len: float = 4.0) -> list[float]:
    """Mid-points of the tutor's own longer utterances - the moments the tile should show the tutor."""
    tutor = tutor_name(segs)
    return [(s.start + s.end) / 2 for s in segs
            if s.speaker == tutor and not getattr(s, "playback", False) and s.end - s.start >= min_len]


def analyze(raw: list[Segment], duration: float) -> dict:
    segs = prepare(raw)
    speakers_available = any(s.speaker for s in segs)
    tutor = tutor_name(segs)
    out: dict = {"speakers_available": speakers_available, "tutor": tutor}
    if not segs:
        return {**out, "empty": True}

    first_t, last_t = segs[0].start, segs[-1].end
    minutes = max((last_t - first_t) / 60, 1)
    # rates are per *interactive* minute: time the tutor spends playing a lesson video is excluded
    interactive = max(minutes - sum(s.end - s.start for s in segs if s.playback) / 60, minutes * 0.3, 1)
    own = [s for s in segs if s.speaker == tutor and not s.playback]          # tutor's own speech
    play_w = sum(len(s.text.split()) for s in segs if s.playback)
    own_w = sum(len(s.text.split()) for s in own)
    stu = [s for s in segs if s.speaker and s.speaker != tutor]
    stu_w = sum(len(s.text.split()) for s in stu)
    total_w = max(own_w + stu_w + play_w, 1)
    out["talk"] = {
        "minutes": round(minutes, 1),
        "tutor_ratio": round(own_w / max(own_w + stu_w, 1), 3) if speakers_available else None,
        "playback_share": round(play_w / total_w, 3),
        "student_speakers": len({s.speaker for s in stu}),
        "interactive_minutes": round(interactive, 1),
        "student_turns_per_min": round(len(stu) / interactive, 2),
        "student_words_per_turn": round(stu_w / max(len(stu), 1), 1),
        "first_speech_s": round(first_t, 1),
    }

    # interaction: tutor question followed by a student turn within 20s
    asked = answered = 0
    addressed = set()
    for i, s in enumerate(segs):
        if s.speaker != tutor or s.playback or "?" not in s.text:
            continue
        asked += 1
        for n in segs[i + 1:i + 6]:
            if n.start - s.end > 20:
                break
            if n.speaker and n.speaker != tutor:
                answered += 1
                if n.speaker.split()[0].lower() in s.text.lower():
                    addressed.add(n.speaker)
                break
    own_text = " ".join(s.text for s in own)
    out["interaction"] = {
        "tutor_questions": asked, "questions_per_min": round(asked / interactive, 2),
        "questions_answered": answered,
        "answer_rate": round(answered / asked, 2) if asked else None,
        "students_addressed_by_name": len(addressed),
        "praise_per_min": round(len(PRAISE.findall(own_text)) / interactive, 2),
    }

    # intro: tutor's own speech in the first 8 minutes of the class
    w_end = first_t + 480
    early = [s for s in own if s.start <= w_end] if speakers_available else [s for s in segs if s.start <= w_end]
    out["intro"] = {
        "greeting": any(GREETING.search(s.text) for s in early),
        "rapport_phrases": sum(bool(RAPPORT.search(s.text)) for s in early),
        "new_joiner_intro_prompt": [{"t": round(s.start), "text": s.text[:120]} for s in own
                                    if s.start <= w_end + 300 and NEW_JOINER.search(s.text)][:3],
    }
    late = [s for s in own if s.start >= last_t - 300]
    out["conclusion"] = {
        "strong_cues": [{"t": round(s.start), "text": s.text[:120]} for s in late if CLOSING_STRONG.search(s.text)][:4],
        "weak_cues": [{"t": round(s.start), "text": s.text[:120]} for s in late if CLOSING_WEAK.search(s.text)][:4]}
    out["homework"] = {"mentions": [{"t": round(s.start), "text": s.text[:140]} for s in own
                                    if HOMEWORK.search(s.text)][:8]}
    toks = re.findall(r"[a-z']+", " ".join(s.text for s in segs if not s.playback).lower())
    ratio = sum(t in STOPWORDS for t in toks) / max(len(toks), 1)
    out["english_ratio"] = round(ratio, 3)
    out["text_reliable"] = ratio >= MIN_ENGLISH
    out["audio_complaints"] = [{"t": round(s.start), "who": s.speaker, "text": s.text[:100]}
                               for s in segs if not s.playback and AUDIO_ISSUE.search(s.text)][:15]
    return out

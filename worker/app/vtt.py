"""Parse Zoom-style WebVTT ("Speaker: text") into segments."""
import re
from dataclasses import dataclass

_TS = re.compile(r"(\d+):(\d{2}):(\d{2})\.(\d{3})")


@dataclass
class Segment:
    start: float
    end: float
    speaker: str | None
    text: str


def _sec(ts: str) -> float:
    h, m, s, ms = map(int, _TS.match(ts).groups())
    return h * 3600 + m * 60 + s + ms / 1000


def parse_vtt(path: str) -> list[Segment]:
    segs: list[Segment] = []
    with open(path, encoding="utf-8", errors="replace") as f:
        blocks = re.split(r"\n\s*\n", f.read())
    for b in blocks:
        lines = [l.strip() for l in b.strip().splitlines() if l.strip()]
        timing = next((l for l in lines if "-->" in l), None)
        if not timing:
            continue
        a, b_ = [x.strip().split()[0] for x in timing.split("-->")]
        body = " ".join(lines[lines.index(timing) + 1:])
        m = re.match(r"^([^:]{1,40}):\s+(.*)$", body)
        speaker, text = (m.group(1), m.group(2)) if m else (None, body)
        segs.append(Segment(_sec(a), _sec(b_), speaker, text))
    return segs

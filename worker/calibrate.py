"""Run the evidence extractors over the labelled sample folders and print a side-by-side table.
Usage: python calibrate.py /path/to/samples   (folders: excellent/ good/ average/ weak/ quality issue/ demo/)
Output stays on screen / in calibration.json (git-ignored); recordings are never copied."""
import glob, json, os, sys
sys.path.insert(0, os.path.dirname(__file__))
from app import transcript_features, video_features
from app.vtt import parse_vtt
from app.transcript_features import prepare, tutor_times

root = sys.argv[1]
rows = {}
for tier in ["excellent", "good", "average", "weak", "quality issue", "demo"]:
    mp4 = glob.glob(f"{root}/{tier}/*.mp4"); vtt = glob.glob(f"{root}/{tier}/*.vtt")
    if not mp4 or not vtt:
        continue
    segs = parse_vtt(vtt[0])
    dur = segs[-1].end if segs else 0
    t = transcript_features.analyze(segs, dur)
    v = video_features.analyze(mp4[0], tutor_times(prepare(segs)))
    rows[tier] = {"transcript": t, "video": {k: x for k, x in v.items() if k != "timeline"}}
    print("done", tier, file=sys.stderr)

json.dump(rows, open("calibration.json", "w"), indent=1)
def g(d, *p):
    for k in p: d = d.get(k, {}) if isinstance(d, dict) else {}
    return d if d != {} else "-"
cols = [("tutor_ratio","transcript","talk","tutor_ratio"),("playback","transcript","talk","playback_share"),
        ("stu_turn/m","transcript","talk","student_turns_per_min"),("stu_w/turn","transcript","talk","student_words_per_turn"),
        ("q/min","transcript","interaction","questions_per_min"),("ans_rate","transcript","interaction","answer_rate"),
        ("named","transcript","interaction","students_addressed_by_name"),("praise/m","transcript","interaction","praise_per_min"),
        ("greet","transcript","intro","greeting"),("rapport","transcript","intro","rapport_phrases"),
        ("bg_share","video","background_share"),("not_vis","video","not_visible_ratio"),("lowlight","video","low_light_ratio"),
        ("light","video","face_light_median")]
print(f"{'tier':14}" + "".join(f"{c[0]:>11}" for c in cols) + f"{'hw':>4}{'join':>5}{'close':>6}{'audC':>5}")
for tier, r in rows.items():
    print(f"{tier:14}" + "".join(f"{str(g(r, *c[1:])):>11}" for c in cols) +
          f"{len(r['transcript'].get('homework', {}).get('mentions', [])):>4}"
          f"{len(r['transcript'].get('intro', {}).get('new_joiner_intro_prompt', [])):>5}"
          f"{len(r['transcript'].get('conclusion', {}).get('strong_cues', [])):>6}"
          f"{len(r['transcript'].get('audio_complaints', [])):>5}")
print()
for tier, r in rows.items():
    print(f"{tier:14}", r["video"]["counts"], "off@", r["video"]["not_visible_times"])

package com.humaniti.classlens;

import com.fasterxml.jackson.databind.JsonNode;
import com.humaniti.classlens.Assessment.CriterionResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Rubric derived from the reviewers' feedback (feedbacks.pdf) and fitted on the six sample recordings:
 * 8x8 background, tutor visible and well lit, rapport-building intro, new-joiner introductions, individual
 * interaction, homework, conclusion. Each check turns measured evidence into a 0..1 score plus a specific finding.
 * A null score means "could not be measured" (e.g. text cues on a mostly non-English transcript) and is excluded
 * from the total instead of being counted as a failure.
 */
@Component
public class Rubric {

    public List<CriterionResult> evaluate(JsonNode ev) {
        JsonNode t = ev.path("transcript"), v = ev.path("video");
        boolean text = t.path("text_reliable").asBoolean(false);
        String noText = "speech is mostly non-English or has no transcript, so wording-based checks were skipped";
        List<CriterionResult> r = new ArrayList<>();

        // --- 8x8 background: share of frames showing a person where the logo background is used ---
        if (v.path("background_share").isNumber()) {
            double s = v.get("background_share").asDouble();
            r.add(new CriterionResult("background", "8x8 background kept", 15, s,
                    pct(s) + " of tutor frames used the 8x8 background", List.of()));
        } else {
            r.add(unmeasured("background", "8x8 background kept", 15, "tutor's video tile never showed a face"));
        }

        // --- visible and lit ---
        double off = v.path("not_visible_ratio").asDouble(0);
        Double light = v.path("face_light_median").isNumber() ? v.get("face_light_median").asDouble() : null;
        double lightScore = light == null ? 0.5 : clamp((light - 55) / 40);
        double vis = 0.6 * (1 - Math.min(1, off / 0.4)) + 0.4 * lightScore;
        List<String> visEv = new ArrayList<>();
        for (JsonNode ts : v.path("not_visible_times")) visEv.add("Tutor not visible at " + mmss(ts.asInt()));
        r.add(new CriterionResult("visible", "Tutor visible and well lit", 15, clamp(vis),
                "Tutor not visible (camera off or too dark) in " + pct(off) + " of tutor speech"
                        + (light == null ? "" : "; face brightness " + Math.round(light) + "/255"
                        + (light < 80 ? " (dim: sit facing a light)" : "")), cap(visEv, 4)));

        // --- intro / rapport ---
        JsonNode intro = t.path("intro");
        if (text) {
            double iScore = (intro.path("greeting").asBoolean() ? 0.2 : 0) + Math.min(intro.path("rapport_phrases").asInt(), 2) * 0.4;
            int rp = intro.path("rapport_phrases").asInt();
            r.add(new CriterionResult("intro", "Warm intro and rapport building", 15, clamp(iScore),
                    rp == 0 ? "No rapport-building in the opening minutes (class goes straight to content)"
                            : rp + " rapport-building cue(s) in the opening minutes", List.of()));
            List<String> nj = texts(intro.path("new_joiner_intro_prompt"));
            r.add(new CriterionResult("newjoiner", "Time for new joiners to introduce themselves", 5, nj.isEmpty() ? 0.0 : 1.0,
                    nj.isEmpty() ? "No prompt for self-introductions found" : "Self-introduction prompted", nj));
        } else {
            r.add(unmeasured("intro", "Warm intro and rapport building", 15, noText));
            r.add(unmeasured("newjoiner", "Time for new joiners to introduce themselves", 5, noText));
        }

        // --- interaction (rates per interactive minute, so lesson-video playback is not held against the tutor) ---
        JsonNode in = t.path("interaction"), tk = t.path("talk");
        if (t.path("speakers_available").asBoolean()) {
            double turns = tk.path("student_turns_per_min").asDouble(), wpt = tk.path("student_words_per_turn").asDouble(),
                    ans = in.path("answer_rate").asDouble(0), praise = in.path("praise_per_min").asDouble();
            double s = clamp(0.4 * Math.min(turns / 5, 1) + 0.3 * ans + 0.15 * Math.min(wpt / 4, 1) + 0.15 * Math.min(praise / 0.7, 1));
            String playback = tk.path("playback_share").asDouble() > 0.3
                    ? "; " + pct(tk.get("playback_share").asDouble()) + " of the class was lesson-video playback" : "";
            r.add(new CriterionResult("interaction", "Individual interaction with students", 25, s,
                    String.format("%.1f student turns/min, %d%% of tutor questions answered, %.1f praise cues/min, %d student(s) addressed by name%s",
                            turns, Math.round(ans * 100), praise, in.path("students_addressed_by_name").asInt(), playback), List.of()));
        } else {
            r.add(unmeasured("interaction", "Individual interaction with students", 25, "transcript has no speaker labels"));
        }

        // --- homework + conclusion ---
        if (text) {
            List<String> hw = texts(t.path("homework").path("mentions"));
            r.add(new CriterionResult("homework", "Homework given", 10, hw.isEmpty() ? 0.0 : 1.0,
                    hw.isEmpty() ? "No homework mentioned" : hw.size() + " homework mention(s)", cap(hw, 3)));
            List<String> strong = texts(t.path("conclusion").path("strong_cues")), weak = texts(t.path("conclusion").path("weak_cues"));
            r.add(new CriterionResult("conclusion", "Proper conclusion (recap or next-class plan)", 5,
                    !strong.isEmpty() ? 1.0 : !weak.isEmpty() ? 0.4 : 0.0,
                    !strong.isEmpty() ? "Wrapped up with a next-class plan or recap"
                            : !weak.isEmpty() ? "Only a bare goodbye - no recap or plan for next class" : "No closing found in the last 5 minutes",
                    cap(!strong.isEmpty() ? strong : weak, 3)));
        } else {
            r.add(unmeasured("homework", "Homework given", 10, noText));
            r.add(unmeasured("conclusion", "Proper conclusion", 5, noText));
        }
        return r;
    }

    /** Recording problems are reported separately; they must not be mistaken for poor teaching. */
    public List<String> qualityNotes(JsonNode ev) {
        List<String> n = new ArrayList<>();
        JsonNode t = ev.path("transcript"), v = ev.path("video");
        JsonNode complaints = t.path("audio_complaints");
        if (complaints.size() >= 3) n.add(complaints.size() + " audio/connection complaints during the class, first at "
                + mmss(complaints.get(0).path("t").asInt()));
        if (v.path("not_visible_ratio").asDouble() > 0.3) n.add("Tutor was not visible (camera off or too dark) for a large part of the class");
        if (v.path("background_share").isNumber() && v.get("background_share").asDouble() < 0.2)
            n.add("The 8x8 background was not used (virtual background missing or a different one)");
        if (!t.path("text_reliable").asBoolean(false)) n.add("Transcript is mostly non-English or missing: wording-based checks (intro, homework, conclusion) were skipped");
        if ("whisper".equals(ev.path("transcript_source").asText())) n.add("No transcript supplied: speech-to-text was used, so speaker-based checks are limited");
        return n;
    }

    private static CriterionResult unmeasured(String id, String label, double w, String why) {
        return new CriterionResult(id, label, w, null, "Not measured: " + why, List.of());
    }
    private static List<String> texts(JsonNode arr) {
        List<String> o = new ArrayList<>();
        for (JsonNode n : arr) o.add(mmss(n.path("t").asInt()) + " \"" + n.path("text").asText() + "\"");
        return o;
    }
    private static List<String> cap(List<String> l, int n) { return l.size() > n ? l.subList(0, n) : l; }
    private static double clamp(double d) { return Math.max(0, Math.min(1, d)); }
    private static String pct(double d) { return Math.round(d * 100) + "%"; }
    static String mmss(int s) { return String.format("%d:%02d", s / 60, s % 60); }
}

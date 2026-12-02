package com.humaniti.classlens;

import com.fasterxml.jackson.databind.JsonNode;
import com.humaniti.classlens.Assessment.CriterionResult;
import org.springframework.stereotype.Component;

import java.util.List;

/** Weighted score over measured criteria -> Poor / Average / Good / Excellent, plus the explanation. */
@Component
public class Scorer {
    private final Rubric rubric;
    private final Settings.Thresholds th;
    private final Explainer explainer;

    public Scorer(Rubric rubric, Settings settings, Explainer explainer) {
        this.rubric = rubric; this.th = settings.thresholds(); this.explainer = explainer;
    }

    public Assessment assess(JsonNode evidence) {
        List<CriterionResult> cs = rubric.evaluate(evidence);
        double wSum = 0, total = 0;
        for (CriterionResult c : cs) if (c.score() != null) { wSum += c.weight(); total += c.weight() * c.score(); }
        double score = wSum == 0 ? 0 : 100 * total / wSum;
        List<String> quality = rubric.qualityNotes(evidence);
        double measuredShare = wSum / cs.stream().mapToDouble(CriterionResult::weight).sum();
        boolean reliable = measuredShare >= 0.5 && quality.stream().noneMatch(q -> q.contains("complaints") || q.contains("not visible"));
        String verdict = score >= th.excellent() ? "Excellent" : score >= th.good() ? "Good" : score >= th.average() ? "Average" : "Poor";
        return explainer.explain(verdict, score, reliable, cs, quality);
    }
}

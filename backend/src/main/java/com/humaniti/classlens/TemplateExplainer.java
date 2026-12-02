package com.humaniti.classlens;

import com.humaniti.classlens.Assessment.CriterionResult;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class TemplateExplainer implements Explainer {
    @Override
    public Assessment explain(String verdict, double score, boolean reliable, List<CriterionResult> cs, List<String> quality) {
        List<String> strengths = new ArrayList<>(), improvements = new ArrayList<>();
        for (CriterionResult c : cs) {
            if (c.score() == null) continue;
            String line = c.label() + ": " + c.finding();
            (c.score() >= 0.7 ? strengths : improvements).add(line);
        }
        String summary = String.format("Overall %s (score %.0f/100). %d of %d checks are strong; %d need work.%s",
                verdict, score, strengths.size(), strengths.size() + improvements.size(), improvements.size(),
                reliable ? "" : " Confidence is reduced because of recording-quality or missing-data issues, listed below.");
        return new Assessment(verdict, Math.round(score * 10) / 10.0, reliable, cs, quality, strengths, improvements, summary);
    }
}

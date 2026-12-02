package com.humaniti.classlens;

import java.util.List;

/** Final result shown to the user. */
public record Assessment(String verdict, double score, boolean reliable,
                         List<CriterionResult> criteria, List<String> qualityNotes,
                         List<String> strengths, List<String> improvements, String summary) {

    /** One rubric check: score 0..1 (null = could not be measured), with the evidence behind it. */
    public record CriterionResult(String id, String label, double weight, Double score,
                                  String finding, List<String> evidence) {}
}

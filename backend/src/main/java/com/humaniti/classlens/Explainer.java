package com.humaniti.classlens;

import com.humaniti.classlens.Assessment.CriterionResult;
import java.util.List;

/**
 * Turns scored criteria into prose. The default implementation is template-based and fully local.
 * An LLM-backed implementation can replace it once the organiser confirms which services are permitted;
 * it must receive only this evidence (scores, timestamps, short excerpts), never raw media.
 */
public interface Explainer {
    Assessment explain(String verdict, double score, boolean reliable, List<CriterionResult> criteria, List<String> quality);
}

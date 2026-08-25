package com.devgraph.model;

import java.util.List;

/**
 * Everything the AI assistant is allowed to treat as fact about one user, retrieved
 * from CognoDB before the LLM is called. The prompt is built exclusively from this
 * record, which is what makes the assistant's factual claims verifiable.
 */
public record GraphContext(
        JobRole targetRole,
        List<Skill> currentSkills,
        List<Skill> requiredSkills,
        List<Skill> missingSkills,
        List<PrerequisiteEdge> prerequisites,
        List<SkillTechnology> technologies,
        List<SkillResource> resources) {

    public boolean hasTargetRole() {
        return targetRole != null;
    }
}

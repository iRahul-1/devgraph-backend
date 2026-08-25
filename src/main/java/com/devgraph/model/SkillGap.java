package com.devgraph.model;

import java.util.List;

/**
 * Outcome of the skill-gap traversal for one user.
 *
 * @param targetRole    the role the user targets, or {@code null} if none is set
 * @param currentSkills skills the user already HAS_SKILL
 * @param missingSkills skills the role REQUIRES that the user does not have
 */
public record SkillGap(JobRole targetRole, List<Skill> currentSkills, List<Skill> missingSkills) {

    public boolean hasTargetRole() {
        return targetRole != null;
    }
}

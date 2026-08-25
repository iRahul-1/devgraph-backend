package com.devgraph.model;

import java.util.List;

/**
 * Aggregate loaded by a single traversal: the user plus their TARGETS role and
 * every HAS_SKILL edge.
 *
 * @param targetRole null until the user picks one
 */
public record UserProfile(User user, JobRole targetRole, List<Skill> skills) {
}

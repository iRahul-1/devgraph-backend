package com.devgraph.model;

/** Flattened {@code (Skill)-[:USES]->(Technology)} edge, for prompt context. */
public record SkillTechnology(String skillName, String technologyName) {
}

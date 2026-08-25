package com.devgraph.model;

/** Flattened {@code (Resource)-[:TEACHES]->(Skill)} edge, for prompt context. */
public record SkillResource(String skillName, String title, String url, String type) {
}

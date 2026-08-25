package com.devgraph.model;

/** {@code (:Skill)} node. Connected by PREREQUISITE_OF, REQUIRES, USES and TEACHES. */
public record Skill(String id, String name, String category, String description) {
}

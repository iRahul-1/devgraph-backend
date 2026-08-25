package com.devgraph.mapper;

import com.devgraph.dto.graph.GraphNodeResponse;
import com.devgraph.model.Company;
import com.devgraph.model.JobRole;
import com.devgraph.model.Project;
import com.devgraph.model.Resource;
import com.devgraph.model.Skill;
import com.devgraph.model.Technology;
import com.devgraph.model.User;
import org.neo4j.driver.Value;
import org.neo4j.driver.types.Node;

import java.time.Instant;

/**
 * Translates driver-level {@link Node} values into domain records.
 *
 * <p>This is the only place that touches {@code org.neo4j.driver.types}, which keeps
 * the driver from leaking into services, controllers and JSON responses.
 */
public final class NodeMapper {

    private NodeMapper() {
    }

    public static User toUser(Node node) {
        return new User(
                string(node, "id"),
                string(node, "name"),
                string(node, "email"),
                string(node, "passwordHash"),
                instant(node, "createdAt"));
    }

    public static Skill toSkill(Node node) {
        return new Skill(
                string(node, "id"),
                string(node, "name"),
                string(node, "category"),
                string(node, "description"));
    }

    public static JobRole toJobRole(Node node) {
        return new JobRole(
                string(node, "id"),
                string(node, "name"),
                string(node, "description"));
    }

    public static Technology toTechnology(Node node) {
        return new Technology(
                string(node, "id"),
                string(node, "name"),
                string(node, "description"));
    }

    public static Resource toResource(Node node) {
        return new Resource(
                string(node, "id"),
                string(node, "title"),
                string(node, "url"),
                string(node, "type"));
    }

    public static Project toProject(Node node) {
        return new Project(
                string(node, "id"),
                string(node, "name"),
                string(node, "description"));
    }

    public static Company toCompany(Node node) {
        return new Company(string(node, "id"), string(node, "name"));
    }

    /**
     * Generic projection used by the graph explorer. The caption falls back through
     * {@code name} then {@code title} so every node type renders with something useful.
     */
    public static GraphNodeResponse toGraphNode(Node node) {
        String caption = string(node, "name");
        if (caption == null) {
            caption = string(node, "title");
        }
        String id = string(node, "id");
        if (caption == null) {
            caption = id;
        }
        return new GraphNodeResponse(id, caption, primaryLabel(node));
    }

    /** First graph label on the node, e.g. {@code Skill}. */
    public static String primaryLabel(Node node) {
        for (String label : node.labels()) {
            return label;
        }
        return "Node";
    }

    private static String string(Node node, String key) {
        Value value = node.get(key);
        return value == null || value.isNull() ? null : value.asString();
    }

    /**
     * Reads {@code createdAt} whether the database stored it as an ISO-8601 string
     * or as a native temporal type.
     */
    private static Instant instant(Node node, String key) {
        Value value = node.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            return value.asZonedDateTime().toInstant();
        } catch (RuntimeException ignored) {
            try {
                return Instant.parse(value.asString());
            } catch (RuntimeException alsoIgnored) {
                return null;
            }
        }
    }
}

package com.devgraph.service;

import com.devgraph.dto.graph.GraphNodeResponse;
import com.devgraph.dto.graph.GraphRelationshipResponse;
import com.devgraph.dto.graph.GraphResponse;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.model.GraphSnapshot;
import com.devgraph.repository.CognoDbRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns graph traversals into a payload a visualisation library can consume directly.
 *
 * <p>Driver types never reach this layer: the repository has already flattened paths into
 * a {@link GraphSnapshot} keyed by application-level ids, so this service only maps the
 * snapshot onto response DTOs and guarantees referential integrity of the result.
 */
@Service
public class GraphService {

    private final CognoDbRepository repository;

    public GraphService(CognoDbRepository repository) {
        this.repository = repository;
    }

    /**
     * Query G: the neighbourhood around the signed-in user - their skills, their target
     * role, that role's requirements and the prerequisite chains between them.
     */
    public GraphResponse getUserGraph(String userId) {
        if (repository.findUserById(userId).isEmpty()) {
            throw ResourceNotFoundException.of("User", userId);
        }
        // Second enforcement of the same rule the Cypher applies, on purpose: an undirected
        // traversal that reaches a shared Skill can otherwise walk back down another user's
        // HAS_SKILL edge and expose them. Dropping foreign User nodes here means a future
        // edit to the query cannot silently reopen that leak, and the dangling-edge filter
        // below removes their HAS_SKILL and TARGETS edges along with them.
        return toResponse(repository.findUserGraph(userId), userId);
    }

    /**
     * Query C: the multi-hop skill tree reachable from a role, for exploring a career
     * path the user has not committed to yet.
     */
    public GraphResponse getRoleSkillTree(String roleId) {
        if (repository.findRoleById(roleId).isEmpty()) {
            throw ResourceNotFoundException.of("JobRole", roleId);
        }
        // No user data is reachable from a role, so no owner filter is needed.
        return toResponse(repository.findRoleSkillTreeGraph(roleId), null);
    }

    /**
     * Maps a snapshot onto the response, dropping:
     *
     * <ul>
     *   <li>any {@code User} node other than {@code ownUserId}, when one is given; and</li>
     *   <li>any edge whose endpoints are not both present in the surviving node list.</li>
     * </ul>
     *
     * <p>The second rule also cleans up after the first: remove a foreign user and their
     * edges disappear with them. It is needed on its own too, because a depth-capped
     * traversal can return an edge pointing at a node that was never emitted, which makes a
     * frontend renderer throw.
     *
     * @param ownUserId the only User node allowed through, or null to allow none to be filtered
     */
    private GraphResponse toResponse(GraphSnapshot snapshot, String ownUserId) {
        List<GraphNodeResponse> nodes = snapshot.nodes().stream()
                .filter(node -> !isForeignUser(node, ownUserId))
                .map(node -> new GraphNodeResponse(node.id(), node.label(), node.type()))
                .toList();

        Set<String> nodeIds = nodes.stream()
                .map(GraphNodeResponse::id)
                .collect(Collectors.toUnmodifiableSet());

        List<GraphRelationshipResponse> relationships = snapshot.edges().stream()
                .filter(edge -> nodeIds.contains(edge.source()) && nodeIds.contains(edge.target()))
                .map(edge -> new GraphRelationshipResponse(edge.source(), edge.target(), edge.type()))
                .toList();

        return new GraphResponse(nodes, relationships);
    }

    /** True for a {@code User} node belonging to somebody other than the caller. */
    private static boolean isForeignUser(GraphSnapshot.GraphNodeView node, String ownUserId) {
        return ownUserId != null
                && "User".equals(node.type())
                && !ownUserId.equals(node.id());
    }
}

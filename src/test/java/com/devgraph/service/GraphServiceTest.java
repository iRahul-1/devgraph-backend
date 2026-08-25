package com.devgraph.service;

import com.devgraph.dto.graph.GraphNodeResponse;
import com.devgraph.dto.graph.GraphRelationshipResponse;
import com.devgraph.dto.graph.GraphResponse;
import com.devgraph.exception.DatabaseUnavailableException;
import com.devgraph.exception.ResourceNotFoundException;
import com.devgraph.model.GraphSnapshot;
import com.devgraph.model.GraphSnapshot.GraphEdgeView;
import com.devgraph.model.GraphSnapshot.GraphNodeView;
import com.devgraph.model.JobRole;
import com.devgraph.model.User;
import com.devgraph.repository.CognoDbRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Behaviour of the graph explorer projection. */
@ExtendWith(MockitoExtension.class)
class GraphServiceTest {

    private static final String USER_ID = "user-1";
    private static final User USER =
            new User(USER_ID, "Rahul Kewat", "rahul@example.com", "hash", Instant.now());

    @Mock
    private CognoDbRepository repository;

    @InjectMocks
    private GraphService graphService;

    @Test
    @DisplayName("maps the snapshot onto visualisation DTOs, preserving ids, captions and types")
    void mapsSnapshotToResponse() {
        when(repository.findUserById(USER_ID)).thenReturn(Optional.of(USER));
        when(repository.findUserGraph(USER_ID)).thenReturn(new GraphSnapshot(
                List.of(
                        new GraphNodeView(USER_ID, "Rahul Kewat", "User"),
                        new GraphNodeView("skill-java", "Java", "Skill"),
                        new GraphNodeView("role-java-backend", "Java Backend Developer", "JobRole")),
                List.of(
                        new GraphEdgeView(USER_ID, "skill-java", "HAS_SKILL"),
                        new GraphEdgeView(USER_ID, "role-java-backend", "TARGETS"),
                        new GraphEdgeView("role-java-backend", "skill-java", "REQUIRES"))));

        GraphResponse response = graphService.getUserGraph(USER_ID);

        assertThat(response.nodes())
                .containsExactly(
                        new GraphNodeResponse(USER_ID, "Rahul Kewat", "User"),
                        new GraphNodeResponse("skill-java", "Java", "Skill"),
                        new GraphNodeResponse("role-java-backend", "Java Backend Developer", "JobRole"));

        assertThat(response.relationships())
                .containsExactly(
                        new GraphRelationshipResponse(USER_ID, "skill-java", "HAS_SKILL"),
                        new GraphRelationshipResponse(USER_ID, "role-java-backend", "TARGETS"),
                        new GraphRelationshipResponse("role-java-backend", "skill-java", "REQUIRES"));
    }

    @Test
    @DisplayName("drops dangling edges so the payload stays renderable")
    void dropsEdgesWithMissingEndpoints() {
        when(repository.findUserById(USER_ID)).thenReturn(Optional.of(USER));
        // A depth-capped traversal can return an edge whose far endpoint was never emitted.
        when(repository.findUserGraph(USER_ID)).thenReturn(new GraphSnapshot(
                List.of(
                        new GraphNodeView(USER_ID, "Rahul Kewat", "User"),
                        new GraphNodeView("skill-java", "Java", "Skill")),
                List.of(
                        new GraphEdgeView(USER_ID, "skill-java", "HAS_SKILL"),
                        new GraphEdgeView("skill-java", "skill-not-returned", "PREREQUISITE_OF"),
                        new GraphEdgeView("node-missing", USER_ID, "HAS_SKILL"))));

        GraphResponse response = graphService.getUserGraph(USER_ID);

        assertThat(response.nodes()).hasSize(2);
        assertThat(response.relationships())
                .as("only the edge whose both endpoints are present survives")
                .containsExactly(new GraphRelationshipResponse(USER_ID, "skill-java", "HAS_SKILL"));
    }

    /**
     * Regression test for a real privacy leak. The graph-explorer traversal is undirected,
     * so a path could run me -> HAS_SKILL -> shared Skill -> back down another user's
     * HAS_SKILL edge, exposing their id, name, skills and target role to anyone who shared a
     * single skill with them. The Cypher now prunes those paths; this asserts the service
     * enforces it too, so a future edit to the query cannot silently reopen the hole.
     */
    @Test
    @DisplayName("never exposes another user reached through a shared skill")
    void doesNotLeakOtherUsers() {
        when(repository.findUserById(USER_ID)).thenReturn(Optional.of(USER));
        when(repository.findUserGraph(USER_ID)).thenReturn(new GraphSnapshot(
                List.of(
                        new GraphNodeView(USER_ID, "Rahul Kewat", "User"),
                        new GraphNodeView("skill-sql", "SQL", "Skill"),
                        new GraphNodeView("user-someone-else", "Someone Else", "User"),
                        new GraphNodeView("role-devops", "DevOps Engineer", "JobRole")),
                List.of(
                        new GraphEdgeView(USER_ID, "skill-sql", "HAS_SKILL"),
                        new GraphEdgeView("user-someone-else", "skill-sql", "HAS_SKILL"),
                        new GraphEdgeView("user-someone-else", "role-devops", "TARGETS"))));

        GraphResponse response = graphService.getUserGraph(USER_ID);

        assertThat(response.nodes()).extracting(GraphNodeResponse::id)
                .as("the caller's own node stays")
                .contains(USER_ID)
                .as("no other user may appear")
                .doesNotContain("user-someone-else");

        assertThat(response.nodes())
                .filteredOn(node -> node.type().equals("User"))
                .as("exactly one User node: the caller")
                .hasSize(1);

        assertThat(response.relationships())
                .as("the foreign user's edges go with them")
                .containsExactly(new GraphRelationshipResponse(USER_ID, "skill-sql", "HAS_SKILL"));
    }

    @Test
    @DisplayName("keeps non-user nodes belonging to the role skill tree")
    void roleSkillTreeIsNotOwnerFiltered() {
        when(repository.findRoleById("role-devops")).thenReturn(Optional.of(
                new JobRole("role-devops", "DevOps Engineer", "desc")));
        when(repository.findRoleSkillTreeGraph("role-devops")).thenReturn(new GraphSnapshot(
                List.of(
                        new GraphNodeView("role-devops", "DevOps Engineer", "JobRole"),
                        new GraphNodeView("skill-docker", "Docker", "Skill")),
                List.of(new GraphEdgeView("role-devops", "skill-docker", "REQUIRES"))));

        GraphResponse response = graphService.getRoleSkillTree("role-devops");

        assertThat(response.nodes()).hasSize(2);
        assertThat(response.relationships()).hasSize(1);
    }

    @Test
    @DisplayName("returns an empty graph for a user with no edges yet")
    void handlesEmptyGraph() {
        when(repository.findUserById(USER_ID)).thenReturn(Optional.of(USER));
        when(repository.findUserGraph(USER_ID)).thenReturn(GraphSnapshot.empty());

        GraphResponse response = graphService.getUserGraph(USER_ID);

        assertThat(response.nodes()).isEmpty();
        assertThat(response.relationships()).isEmpty();
    }

    @Test
    @DisplayName("404s for an unknown user instead of returning an empty graph")
    void failsForUnknownUser() {
        when(repository.findUserById("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> graphService.getUserGraph("ghost"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("User");
    }

    @Test
    @DisplayName("404s for an unknown role on the skill-tree traversal")
    void failsForUnknownRole() {
        when(repository.findRoleById("role-nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> graphService.getRoleSkillTree("role-nope"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("JobRole");
    }

    @Test
    @DisplayName("maps a role skill tree the same way as the user graph")
    void mapsRoleSkillTree() {
        when(repository.findRoleById("role-java-backend")).thenReturn(Optional.of(
                new JobRole("role-java-backend", "Java Backend Developer", "desc")));
        when(repository.findRoleSkillTreeGraph("role-java-backend")).thenReturn(new GraphSnapshot(
                List.of(
                        new GraphNodeView("role-java-backend", "Java Backend Developer", "JobRole"),
                        new GraphNodeView("skill-java", "Java", "Skill"),
                        new GraphNodeView("skill-spring-boot", "Spring Boot", "Skill")),
                List.of(
                        new GraphEdgeView("role-java-backend", "skill-java", "REQUIRES"),
                        new GraphEdgeView("skill-java", "skill-spring-boot", "PREREQUISITE_OF"))));

        GraphResponse response = graphService.getRoleSkillTree("role-java-backend");

        assertThat(response.nodes()).hasSize(3);
        assertThat(response.relationships()).extracting(GraphRelationshipResponse::type)
                .containsExactly("REQUIRES", "PREREQUISITE_OF");
    }

    @Test
    @DisplayName("lets a database outage propagate so it becomes a 503 rather than an empty graph")
    void propagatesDatabaseOutage() {
        when(repository.findUserById(USER_ID)).thenThrow(
                new DatabaseUnavailableException("CognoDB unreachable", new RuntimeException()));

        assertThatThrownBy(() -> graphService.getUserGraph(USER_ID))
                .isInstanceOf(DatabaseUnavailableException.class);
    }
}

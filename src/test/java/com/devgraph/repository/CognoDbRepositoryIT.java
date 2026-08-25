package com.devgraph.repository;

import com.devgraph.bootstrap.CypherScriptParser;
import com.devgraph.model.GraphContext;
import com.devgraph.model.GraphSnapshot;
import com.devgraph.model.JobRole;
import com.devgraph.model.PrerequisiteEdge;
import com.devgraph.model.Skill;
import com.devgraph.model.SkillGap;
import com.devgraph.model.User;
import com.devgraph.model.UserProfile;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.harness.Neo4j;
import org.neo4j.harness.Neo4jBuilders;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.FileCopyUtils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Executes every statement in {@link CypherQueries} against a real openCypher engine over
 * Bolt, using the same official Neo4j driver the application uses in production.
 *
 * <p>Why this exists: the service-level unit tests mock {@link CognoDbRepository}, so they
 * verify the logic built on top of the graph but never the graph access itself. A typo in a
 * query, a list comprehension that does not do what it reads like, or a path-flattening bug
 * would all pass those tests and fail on first contact with a database. Since graph
 * modelling and graph queries are the substance of this project, that gap is worth closing.
 *
 * <p><b>Caveat.</b> This runs an embedded Neo4j instance, not CognoDB. It proves the queries
 * are valid openCypher and return what the mapping code expects; it cannot prove CognoDB
 * supports every construct used. The queries are deliberately restricted to portable
 * openCypher (no APOC, no vendor procedures, no CALL subqueries) to keep that gap small.
 */
class CognoDbRepositoryIT {

    private static Neo4j embeddedDatabase;
    private static Driver driver;
    private static CognoDbRepository repository;

    private static final String USER_ID = "user-integration-1";

    @BeforeAll
    static void startDatabase() throws IOException {
        embeddedDatabase = Neo4jBuilders.newInProcessBuilder()
                .withDisabledServer()   // Bolt only; no HTTP endpoint needed.
                .build();

        driver = GraphDatabase.driver(embeddedDatabase.boltURI(), AuthTokens.none());
        repository = new CognoDbRepository(driver, SessionConfig.defaultConfig());

        loadSeedScript();
    }

    @AfterAll
    static void stopDatabase() {
        if (driver != null) {
            driver.close();
        }
        if (embeddedDatabase != null) {
            embeddedDatabase.close();
        }
    }

    /**
     * Loads the real {@code seed.cypher} through the real parser. This doubles as proof that
     * the shipped seed data is valid Cypher and that the client-side statement splitting
     * produces runnable statements.
     */
    private static void loadSeedScript() throws IOException {
        String script;
        try (InputStreamReader reader = new InputStreamReader(
                new ClassPathResource("seed.cypher").getInputStream(), StandardCharsets.UTF_8)) {
            script = FileCopyUtils.copyToString(reader);
        }

        List<String> statements = CypherScriptParser.parse(script);
        assertThat(statements).isNotEmpty();

        try (Session session = driver.session()) {
            for (String statement : statements) {
                session.executeWrite(tx -> tx.run(statement).consume());
            }
        }
    }

    @BeforeEach
    void resetTestUser() {
        // Only the test user is touched; the seeded reference graph is left alone.
        try (Session session = driver.session()) {
            session.executeWrite(tx -> tx.run(
                    "MATCH (u:User {id: $userId}) DETACH DELETE u",
                    java.util.Map.of("userId", USER_ID)).consume());
        }
        repository.createUser(new User(USER_ID, "Integration Tester",
                "integration@example.com", "$2a$10$fakehashfakehashfakehashfakehashfakehashfake",
                Instant.parse("2026-01-01T00:00:00Z")));
    }

    // ================================================================== seed

    @Nested
    @DisplayName("seed data")
    class Seeded {

        @Test
        @DisplayName("loads the documented roles, skills and technologies")
        void loadsReferenceData() {
            assertThat(repository.findAllRoles()).extracting(JobRole::name)
                    .contains("Java Backend Developer", "Full Stack Developer",
                            "Data Engineer", "DevOps Engineer");

            assertThat(repository.findAllSkills()).extracting(Skill::name)
                    .contains("Java", "SQL", "Git", "Spring Boot", "REST APIs", "Microservices",
                            "PostgreSQL", "Redis", "Kafka", "Docker", "Kubernetes", "AWS",
                            "React", "TypeScript");
        }

        @Test
        @DisplayName("is idempotent - re-running the script creates no duplicates")
        void reSeedingIsIdempotent() throws IOException {
            int rolesBefore = repository.findAllRoles().size();
            int skillsBefore = repository.findAllSkills().size();

            loadSeedScript();

            assertThat(repository.findAllRoles()).hasSize(rolesBefore);
            assertThat(repository.findAllSkills()).hasSize(skillsBefore);
        }

        @Test
        @DisplayName("every skill carries the properties the mapper reads")
        void skillsAreFullyPopulated() {
            assertThat(repository.findAllSkills()).allSatisfy(skill -> {
                assertThat(skill.id()).isNotBlank();
                assertThat(skill.name()).isNotBlank();
                assertThat(skill.category()).isNotBlank();
                assertThat(skill.description()).isNotBlank();
            });
        }
    }

    // ================================================================= users

    @Nested
    @DisplayName("user writes")
    class Users {

        @Test
        @DisplayName("finds the created user by id and by email")
        void findsUser() {
            assertThat(repository.findUserById(USER_ID))
                    .isPresent()
                    .get()
                    .extracting(User::email).isEqualTo("integration@example.com");

            assertThat(repository.findUserByEmail("integration@example.com"))
                    .isPresent()
                    .get()
                    .extracting(User::id).isEqualTo(USER_ID);

            assertThat(repository.findUserByEmail("nobody@example.com")).isEmpty();
        }

        @Test
        @DisplayName("round-trips createdAt through the ISO-8601 string property")
        void preservesCreatedAt() {
            assertThat(repository.findUserById(USER_ID)).get()
                    .extracting(User::createdAt)
                    .isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
        }

        @Test
        @DisplayName("HAS_SKILL is created, is idempotent, and can be removed")
        void managesSkillEdges() {
            assertThat(repository.addSkillToUser(USER_ID, "skill-java")).isTrue();
            assertThat(repository.addSkillToUser(USER_ID, "skill-java"))
                    .as("MERGE makes a repeat add a no-op, not an error")
                    .isTrue();

            assertThat(repository.findUserSkills(USER_ID))
                    .extracting(Skill::name)
                    .as("a duplicate add must not produce a second edge")
                    .containsExactly("Java");

            assertThat(repository.removeSkillFromUser(USER_ID, "skill-java")).isTrue();
            assertThat(repository.findUserSkills(USER_ID)).isEmpty();

            assertThat(repository.removeSkillFromUser(USER_ID, "skill-java"))
                    .as("removing an edge that is not there reports false")
                    .isFalse();
        }

        @Test
        @DisplayName("reports false when the user or skill node does not exist")
        void reportsMissingNodes() {
            assertThat(repository.addSkillToUser(USER_ID, "skill-does-not-exist")).isFalse();
            assertThat(repository.addSkillToUser("user-does-not-exist", "skill-java")).isFalse();
        }

        @Test
        @DisplayName("TARGETS is replaced, never accumulated")
        void replacesTargetRole() {
            assertThat(repository.setUserTargetRole(USER_ID, "role-java-backend"))
                    .isPresent().get().extracting(JobRole::name).isEqualTo("Java Backend Developer");

            assertThat(repository.setUserTargetRole(USER_ID, "role-devops"))
                    .isPresent().get().extracting(JobRole::name).isEqualTo("DevOps Engineer");

            UserProfile profile = repository.findUserProfile(USER_ID).orElseThrow();
            assertThat(profile.targetRole().id())
                    .as("a user targets exactly one role")
                    .isEqualTo("role-devops");

            assertThat(countTargetsEdges())
                    .as("the previous TARGETS edge must be deleted, not left behind")
                    .isEqualTo(1L);
        }

        @Test
        @DisplayName("returns empty for an unknown role")
        void rejectsUnknownRole() {
            assertThat(repository.setUserTargetRole(USER_ID, "role-nope")).isEmpty();
        }

        @Test
        @DisplayName("loads a brand-new user's profile with a null role and no skills")
        void loadsEmptyProfile() {
            UserProfile profile = repository.findUserProfile(USER_ID).orElseThrow();

            assertThat(profile.user().name()).isEqualTo("Integration Tester");
            assertThat(profile.targetRole()).isNull();
            assertThat(profile.skills()).isEmpty();
        }

        private long countTargetsEdges() {
            try (Session session = driver.session()) {
                return session.executeRead(tx -> tx.run(
                                "MATCH (:User {id: $userId})-[r:TARGETS]->() RETURN count(r) AS c",
                                java.util.Map.of("userId", USER_ID))
                        .single().get("c").asLong());
            }
        }
    }

    // ============================================================ skill gap

    @Nested
    @DisplayName("skill gap")
    class Gap {

        @Test
        @DisplayName("subtracts held skills from the role's requirements inside the database")
        void calculatesGap() {
            repository.setUserTargetRole(USER_ID, "role-java-backend");
            repository.addSkillToUser(USER_ID, "skill-java");
            repository.addSkillToUser(USER_ID, "skill-sql");
            repository.addSkillToUser(USER_ID, "skill-git");

            SkillGap gap = repository.calculateSkillGap(USER_ID).orElseThrow();

            assertThat(gap.targetRole().name()).isEqualTo("Java Backend Developer");
            assertThat(gap.currentSkills()).extracting(Skill::name)
                    .containsExactlyInAnyOrder("Java", "SQL", "Git");

            assertThat(gap.missingSkills()).extracting(Skill::name)
                    .containsExactlyInAnyOrder("Spring Boot", "REST APIs", "Microservices",
                            "PostgreSQL", "Kafka", "Docker");

            assertThat(gap.missingSkills()).extracting(Skill::name)
                    .as("held skills must never appear as gaps")
                    .doesNotContain("Java", "SQL", "Git");
        }

        @Test
        @DisplayName("returns a row with a null role for a user who has not chosen one")
        void handlesNoTargetRole() {
            SkillGap gap = repository.calculateSkillGap(USER_ID).orElseThrow();

            assertThat(gap.hasTargetRole()).isFalse();
            assertThat(gap.currentSkills()).isEmpty();
            assertThat(gap.missingSkills()).isEmpty();
        }

        @Test
        @DisplayName("collect() over an OPTIONAL MATCH yields an empty list, not a list of nulls")
        void handlesRoleWithNoHeldSkills() {
            repository.setUserTargetRole(USER_ID, "role-devops");

            SkillGap gap = repository.calculateSkillGap(USER_ID).orElseThrow();

            assertThat(gap.currentSkills()).isEmpty();
            assertThat(gap.missingSkills())
                    .as("with nothing held, every requirement is a gap")
                    .hasSize(repository.findRequiredSkills("role-devops").size());
        }

        @Test
        @DisplayName("reports an empty gap once every requirement is held")
        void reportsNoGapWhenComplete() {
            repository.setUserTargetRole(USER_ID, "role-devops");
            repository.findRequiredSkills("role-devops")
                    .forEach(skill -> repository.addSkillToUser(USER_ID, skill.id()));

            assertThat(repository.calculateSkillGap(USER_ID).orElseThrow().missingSkills()).isEmpty();
        }

        @Test
        @DisplayName("returns empty for a user node that does not exist")
        void returnsEmptyForUnknownUser() {
            assertThat(repository.calculateSkillGap("user-ghost")).isEmpty();
        }
    }

    // =========================================================== traversals

    @Nested
    @DisplayName("graph traversals")
    class Traversals {

        @Test
        @DisplayName("query B returns the skills a role requires")
        void findsRequiredSkills() {
            assertThat(repository.findRequiredSkills("role-java-backend"))
                    .extracting(Skill::name)
                    .contains("Java", "Spring Boot", "REST APIs", "Microservices", "Kafka", "Docker");

            assertThat(repository.findRequiredSkills("role-nope")).isEmpty();
        }

        @Test
        @DisplayName("query D finds the shortest prerequisite chain Java -> Microservices")
        void findsLearningPath() {
            List<Skill> path = repository.findLearningPath("skill-java", "skill-microservices");

            assertThat(path).extracting(Skill::name)
                    .containsExactly("Java", "Spring Boot", "REST APIs", "Microservices");
        }

        @Test
        @DisplayName("query D returns an empty path for unconnected skills")
        void returnsEmptyPathWhenUnconnected() {
            assertThat(repository.findLearningPath("skill-react", "skill-kafka")).isEmpty();
        }

        @Test
        @DisplayName("query E returns the technologies a skill uses")
        void findsTechnologies() {
            assertThat(repository.findSkillTechnologies("skill-spring-boot"))
                    .extracting("name")
                    .containsExactlyInAnyOrder("Java", "Spring Boot");
        }

        @Test
        @DisplayName("query F returns resources that teach a skill, with usable URLs")
        void findsResources() {
            assertThat(repository.findSkillResources("skill-kafka"))
                    .isNotEmpty()
                    .allSatisfy(resource -> {
                        assertThat(resource.title()).isNotBlank();
                        assertThat(resource.url()).startsWith("https://");
                        assertThat(resource.type()).isNotBlank();
                    });
        }

        @Test
        @DisplayName("direct prerequisites and unlocks resolve in both directions")
        void findsPrerequisitesAndUnlocks() {
            assertThat(repository.findSkillPrerequisites("skill-spring-boot"))
                    .extracting(Skill::name).containsExactly("Java");

            assertThat(repository.findSkillUnlocks("skill-java"))
                    .extracting(Skill::name).contains("Spring Boot");
        }

        @Test
        @DisplayName("multi-hop prerequisite edges for a role point in learning order")
        void findsPrerequisiteEdges() {
            List<PrerequisiteEdge> edges =
                    repository.findPrerequisiteEdgesForRole("role-java-backend");

            assertThat(edges).isNotEmpty();
            assertThat(edges)
                    .as("Java comes before Spring Boot, per the PREREQUISITE_OF direction")
                    .anySatisfy(edge -> {
                        assertThat(edge.fromSkillName()).isEqualTo("Java");
                        assertThat(edge.toSkillName()).isEqualTo("Spring Boot");
                    });
            assertThat(edges).noneSatisfy(edge ->
                    assertThat(edge.fromSkillId()).isEqualTo(edge.toSkillId()));
        }

        @Test
        @DisplayName("companies hiring for a role resolve through HIRES_FOR")
        void findsHiringCompanies() {
            assertThat(repository.findHiringCompanies("role-java-backend"))
                    .isNotEmpty()
                    .allSatisfy(name -> assertThat(name).isNotBlank());
        }

        /**
         * The role node and its REQUIRES edges are asserted explicitly because that is
         * exactly what went missing against a live CognoDB instance: a path bound across a
         * fixed and a variable-length segment came back truncated to the variable-length
         * part, silently dropping the tree's root. A looser assertion that merely checked
         * "some edges exist" passed while the endpoint was returning a rootless graph.
         */
        @Test
        @DisplayName("query C returns the role as the root, with one REQUIRES edge per required skill")
        void buildsRoleSkillTree() {
            GraphSnapshot snapshot = repository.findRoleSkillTreeGraph("role-java-backend");

            assertThat(snapshot.nodes()).isNotEmpty();
            assertThat(snapshot.edges()).isNotEmpty();
            assertRefentiallyConsistent(snapshot);

            assertThat(snapshot.nodes())
                    .as("the JobRole must be present as the root of the tree")
                    .anySatisfy(node -> {
                        assertThat(node.id()).isEqualTo("role-java-backend");
                        assertThat(node.type()).isEqualTo("JobRole");
                    });

            List<GraphSnapshot.GraphEdgeView> requires = snapshot.edges().stream()
                    .filter(edge -> edge.type().equals("REQUIRES"))
                    .toList();

            assertThat(requires)
                    .as("every REQUIRES edge must originate at the role")
                    .isNotEmpty()
                    .allSatisfy(edge -> assertThat(edge.source()).isEqualTo("role-java-backend"));

            assertThat(requires)
                    .as("one REQUIRES edge per skill the role requires")
                    .hasSize(repository.findRequiredSkills("role-java-backend").size());

            assertThat(snapshot.edges()).extracting(GraphSnapshot.GraphEdgeView::type)
                    .contains("REQUIRES", "PREREQUISITE_OF");
        }

        @Test
        @DisplayName("query C keeps a required skill that unlocks nothing further")
        void keepsLeafRequiredSkills() {
            GraphSnapshot snapshot = repository.findRoleSkillTreeGraph("role-java-backend");

            // Kafka is required by the role and has no outgoing PREREQUISITE_OF edge, so
            // its OPTIONAL MATCH yields a null path. It must still appear in the tree.
            assertThat(snapshot.nodes()).extracting(GraphSnapshot.GraphNodeView::id)
                    .contains("skill-kafka");
            assertThat(snapshot.edges())
                    .contains(new GraphSnapshot.GraphEdgeView(
                            "role-java-backend", "skill-kafka", "REQUIRES"));
        }

        @Test
        @DisplayName("query G returns the user's neighbourhood with correct edge direction")
        void buildsUserGraph() {
            repository.setUserTargetRole(USER_ID, "role-java-backend");
            repository.addSkillToUser(USER_ID, "skill-java");

            GraphSnapshot snapshot = repository.findUserGraph(USER_ID);

            assertThat(snapshot.nodes()).extracting(GraphSnapshot.GraphNodeView::id)
                    .contains(USER_ID, "skill-java", "role-java-backend");
            assertThat(snapshot.nodes()).extracting(GraphSnapshot.GraphNodeView::type)
                    .contains("User", "Skill", "JobRole");

            assertRefentiallyConsistent(snapshot);

            // The pattern is matched undirected, so direction has to be recovered from the
            // relationship itself. HAS_SKILL must still read User -> Skill.
            assertThat(snapshot.edges())
                    .contains(new GraphSnapshot.GraphEdgeView(USER_ID, "skill-java", "HAS_SKILL"))
                    .contains(new GraphSnapshot.GraphEdgeView(
                            USER_ID, "role-java-backend", "TARGETS"));

            assertThat(snapshot.edges())
                    .as("no edge may point back at the user from a skill")
                    .noneMatch(edge -> edge.target().equals(USER_ID));
        }

        @Test
        @DisplayName("query G returns nothing for a user with no edges")
        void userGraphIsEmptyForIsolatedUser() {
            assertThat(repository.findUserGraph(USER_ID).edges()).isEmpty();
        }

        /**
         * Regression test at the query level for the privacy leak described on
         * {@link CypherQueries#FIND_USER_GRAPH}. Two users deliberately share a skill, which
         * is exactly the shape that let an undirected traversal walk from one to the other.
         */
        @Test
        @DisplayName("query G never traverses into another user through a shared skill")
        void userGraphExcludesOtherUsers() {
            String otherId = "user-integration-other";
            try (Session session = driver.session()) {
                session.executeWrite(tx -> tx.run(
                        "MATCH (u:User {id: $id}) DETACH DELETE u",
                        java.util.Map.of("id", otherId)).consume());
            }
            repository.createUser(new User(otherId, "Someone Else", "other@example.com",
                    "$2a$10$fakehashfakehashfakehashfakehashfakehashfake", Instant.now()));

            // Both users hold Java and both target the same role - maximum overlap.
            repository.addSkillToUser(USER_ID, "skill-java");
            repository.addSkillToUser(otherId, "skill-java");
            repository.setUserTargetRole(USER_ID, "role-java-backend");
            repository.setUserTargetRole(otherId, "role-java-backend");

            GraphSnapshot snapshot = repository.findUserGraph(USER_ID);

            assertThat(snapshot.nodes()).extracting(GraphSnapshot.GraphNodeView::id)
                    .as("the other user must not be reachable")
                    .doesNotContain(otherId);

            assertThat(snapshot.nodes())
                    .filteredOn(node -> node.type().equals("User"))
                    .as("only the caller's own User node")
                    .extracting(GraphSnapshot.GraphNodeView::id)
                    .containsExactly(USER_ID);

            assertThat(snapshot.edges())
                    .as("no edge may reference the other user")
                    .noneMatch(edge -> edge.source().equals(otherId) || edge.target().equals(otherId));

            // The caller's own edges must survive the filter.
            assertThat(snapshot.edges())
                    .contains(new GraphSnapshot.GraphEdgeView(USER_ID, "skill-java", "HAS_SKILL"));

            try (Session session = driver.session()) {
                session.executeWrite(tx -> tx.run(
                        "MATCH (u:User {id: $id}) DETACH DELETE u",
                        java.util.Map.of("id", otherId)).consume());
            }
        }

        @Test
        @DisplayName("de-duplicates nodes reached by more than one path")
        void deduplicatesNodes() {
            repository.setUserTargetRole(USER_ID, "role-java-backend");
            repository.addSkillToUser(USER_ID, "skill-java");

            GraphSnapshot snapshot = repository.findUserGraph(USER_ID);

            assertThat(snapshot.nodes()).extracting(GraphSnapshot.GraphNodeView::id)
                    .doesNotHaveDuplicates();
            assertThat(snapshot.edges()).doesNotHaveDuplicates();
        }

        private void assertRefentiallyConsistent(GraphSnapshot snapshot) {
            List<String> ids = snapshot.nodes().stream()
                    .map(GraphSnapshot.GraphNodeView::id).toList();

            assertThat(snapshot.edges()).allSatisfy(edge -> {
                assertThat(ids).as("edge source must be an emitted node").contains(edge.source());
                assertThat(ids).as("edge target must be an emitted node").contains(edge.target());
            });
        }
    }

    // ========================================================== AI context

    @Nested
    @DisplayName("AI context")
    class Context {

        @Test
        @DisplayName("assembles the full grounding context from the graph")
        void loadsFullContext() {
            repository.setUserTargetRole(USER_ID, "role-java-backend");
            repository.addSkillToUser(USER_ID, "skill-java");
            repository.addSkillToUser(USER_ID, "skill-sql");

            GraphContext context = repository.loadGraphContext(USER_ID);

            assertThat(context.targetRole().name()).isEqualTo("Java Backend Developer");
            assertThat(context.currentSkills()).extracting(Skill::name)
                    .containsExactlyInAnyOrder("Java", "SQL");
            assertThat(context.requiredSkills()).isNotEmpty();
            assertThat(context.missingSkills()).extracting(Skill::name).contains("Spring Boot");
            assertThat(context.prerequisites()).isNotEmpty();

            assertThat(context.technologies())
                    .as("technologies are fetched for the missing skills")
                    .isNotEmpty();
            assertThat(context.resources()).isNotEmpty();
        }

        @Test
        @DisplayName("returns only held skills when no role is chosen, without querying further")
        void loadsPartialContextWithoutRole() {
            repository.addSkillToUser(USER_ID, "skill-java");

            GraphContext context = repository.loadGraphContext(USER_ID);

            assertThat(context.hasTargetRole()).isFalse();
            assertThat(context.currentSkills()).extracting(Skill::name).containsExactly("Java");
            assertThat(context.requiredSkills()).isEmpty();
            assertThat(context.missingSkills()).isEmpty();
            assertThat(context.prerequisites()).isEmpty();
        }

        @Test
        @DisplayName("returns an empty context for an unknown user rather than failing")
        void loadsEmptyContextForUnknownUser() {
            GraphContext context = repository.loadGraphContext("user-ghost");

            assertThat(context.hasTargetRole()).isFalse();
            assertThat(context.currentSkills()).isEmpty();
        }

        @Test
        @DisplayName("batch lookups tolerate an empty id list without a round trip")
        void handlesEmptyBatches() {
            assertThat(repository.findTechnologiesForSkills(List.of())).isEmpty();
            assertThat(repository.findResourcesForSkills(List.of())).isEmpty();
        }
    }

    // =============================================================== health

    @Test
    @DisplayName("the health probe round-trips against a live database")
    void healthProbeSucceeds() {
        assertThat(repository.isReachable()).isTrue();
    }

    /**
     * Pins the worked example in the README. Running the real service against the real
     * seed data means the documented output cannot drift away from the code.
     */
    @Test
    @DisplayName("the documented walkthrough produces exactly the documented skill gap")
    void matchesTheDocumentedWalkthrough() {
        repository.setUserTargetRole(USER_ID, "role-java-backend");
        repository.addSkillToUser(USER_ID, "skill-java");
        repository.addSkillToUser(USER_ID, "skill-sql");
        repository.addSkillToUser(USER_ID, "skill-git");

        var response = new com.devgraph.service.SkillService(repository).getSkillGap(USER_ID);

        assertThat(response.targetRole()).isEqualTo("Java Backend Developer");
        assertThat(response.currentSkills()).containsExactlyInAnyOrder("Java", "SQL", "Git");
        assertThat(response.missingSkills()).containsExactly(
                "PostgreSQL", "Spring Boot", "REST APIs", "Microservices", "Docker", "Kafka");
    }

    @Test
    @DisplayName("the seed graph has the documented node counts")
    void seedCountsMatchTheReadme() {
        assertThat(repository.findAllSkills()).hasSize(21);
        assertThat(repository.findAllRoles()).hasSize(4);
        assertThat(countNodes("Technology")).isEqualTo(15L);
        assertThat(countNodes("Resource")).isEqualTo(22L);
        assertThat(countNodes("Company")).isEqualTo(4L);
        assertThat(countNodes("Project")).isEqualTo(4L);
    }

    private static long countNodes(String label) {
        try (Session session = driver.session()) {
            return session.executeRead(tx -> tx.run(
                    "MATCH (n:" + label + ") RETURN count(n) AS c").single().get("c").asLong());
        }
    }

    @Test
    @DisplayName("lookups for unknown ids return empty rather than throwing")
    void unknownIdsReturnEmpty() {
        assertThat(repository.findSkillById("skill-ghost")).isEmpty();
        assertThat(repository.findRoleById("role-ghost")).isEmpty();
        assertThat(repository.findUserById("user-ghost")).isEmpty();

        Optional<Skill> known = repository.findSkillById("skill-java");
        assertThat(known).isPresent();
    }
}

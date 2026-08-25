package com.devgraph.repository;

import com.devgraph.exception.DatabaseUnavailableException;
import com.devgraph.mapper.NodeMapper;
import com.devgraph.model.GraphContext;
import com.devgraph.model.GraphSnapshot;
import com.devgraph.model.JobRole;
import com.devgraph.model.PrerequisiteEdge;
import com.devgraph.model.Resource;
import com.devgraph.model.Skill;
import com.devgraph.model.SkillGap;
import com.devgraph.model.SkillResource;
import com.devgraph.model.SkillTechnology;
import com.devgraph.model.Technology;
import com.devgraph.model.User;
import com.devgraph.model.UserProfile;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Record;
import org.neo4j.driver.Result;
import org.neo4j.driver.Session;
import org.neo4j.driver.SessionConfig;
import org.neo4j.driver.Value;
import org.neo4j.driver.exceptions.AuthenticationException;
import org.neo4j.driver.exceptions.DiscoveryException;
import org.neo4j.driver.exceptions.Neo4jException;
import org.neo4j.driver.exceptions.ServiceUnavailableException;
import org.neo4j.driver.exceptions.SessionExpiredException;
import org.neo4j.driver.exceptions.TransientException;
import org.neo4j.driver.types.Node;
import org.neo4j.driver.types.Path;
import org.neo4j.driver.types.Relationship;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * The only class that talks to CognoDB.
 *
 * <p>Access goes through the official Neo4j Java driver over Bolt. Every statement lives
 * in {@link CypherQueries} and receives its inputs as named parameters, so nothing a
 * caller supplies is ever spliced into a query string.
 *
 * <p>Driver exceptions are translated here rather than in the services: connectivity,
 * auth and transient failures become {@link DatabaseUnavailableException} (surfaced as
 * HTTP 503), while a malformed statement is a programming error and is re-thrown as an
 * {@link IllegalStateException} so it shows up as a 500 instead of being disguised as an
 * outage. Either way the original message never reaches the client.
 */
@Repository
public class CognoDbRepository {

    private static final Logger log = LoggerFactory.getLogger(CognoDbRepository.class);

    /** Row caps for traversals that could otherwise return an unbounded result. */
    private static final long GRAPH_PATH_LIMIT = 100L;
    private static final long PREREQUISITE_EDGE_LIMIT = 200L;
    private static final long CONTEXT_LIMIT = 40L;

    private final Driver driver;
    private final SessionConfig sessionConfig;

    public CognoDbRepository(Driver driver, SessionConfig sessionConfig) {
        this.driver = driver;
        this.sessionConfig = sessionConfig;
    }

    // ================================================================ health

    /** Round-trips a trivial query. Returns false instead of throwing. */
    public boolean isReachable() {
        try {
            return read("ping", CypherQueries.PING, Map.of(),
                    result -> result.single().get("ok").asInt() == 1);
        } catch (RuntimeException ex) {
            log.warn("CognoDB health probe failed: {}", ex.getMessage());
            return false;
        }
    }

    // ================================================================= users

    public Optional<User> findUserByEmail(String email) {
        return read("findUserByEmail", CypherQueries.FIND_USER_BY_EMAIL,
                Map.of("email", email),
                result -> singleNode(result, "user").map(NodeMapper::toUser));
    }

    public Optional<User> findUserById(String userId) {
        return read("findUserById", CypherQueries.FIND_USER_BY_ID,
                Map.of("userId", userId),
                result -> singleNode(result, "user").map(NodeMapper::toUser));
    }

    /**
     * Creates the {@code (:User)} node. {@code createdAt} is written as an ISO-8601
     * string so no server-side temporal function is required.
     */
    public User createUser(User user) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("id", user.id());
        params.put("name", user.name());
        params.put("email", user.email());
        params.put("passwordHash", user.passwordHash());
        params.put("createdAt", (user.createdAt() == null ? Instant.now() : user.createdAt()).toString());

        return write("createUser", CypherQueries.CREATE_USER, params,
                result -> singleNode(result, "user").map(NodeMapper::toUser)
                        .orElseThrow(() -> new IllegalStateException("User creation returned no node.")));
    }

    public Optional<UserProfile> findUserProfile(String userId) {
        return read("findUserProfile", CypherQueries.FIND_USER_PROFILE,
                Map.of("userId", userId),
                result -> {
                    if (!result.hasNext()) {
                        return Optional.empty();
                    }
                    Record record = result.next();
                    User user = NodeMapper.toUser(record.get("user").asNode());
                    JobRole role = optionalNode(record.get("role")).map(NodeMapper::toJobRole).orElse(null);
                    List<Skill> skills = nodeList(record.get("skills"), NodeMapper::toSkill);
                    return Optional.of(new UserProfile(user, role, skills));
                });
    }

    /** Query A. */
    public List<Skill> findUserSkills(String userId) {
        return read("findUserSkills", CypherQueries.FIND_USER_SKILLS,
                Map.of("userId", userId),
                result -> mapRecords(result, record -> NodeMapper.toSkill(record.get("skill").asNode())));
    }

    /**
     * @return false when either the user or the skill does not exist, so the caller can
     *         report a precise 404 without paying for an existence check up front
     */
    public boolean addSkillToUser(String userId, String skillId) {
        return write("addSkillToUser", CypherQueries.ADD_USER_SKILL,
                Map.of("userId", userId, "skillId", skillId),
                Result::hasNext);
    }

    /** @return false when the user did not have that skill */
    public boolean removeSkillFromUser(String userId, String skillId) {
        return writeWithSession("removeSkillFromUser", session ->
                session.executeWrite(tx -> tx
                        .run(CypherQueries.REMOVE_USER_SKILL,
                                Map.of("userId", userId, "skillId", skillId))
                        .consume()
                        .counters()
                        .relationshipsDeleted() > 0));
    }

    /** Replaces any existing TARGETS edge. Empty when the user or role does not exist. */
    public Optional<JobRole> setUserTargetRole(String userId, String roleId) {
        return write("setUserTargetRole", CypherQueries.SET_USER_TARGET_ROLE,
                Map.of("userId", userId, "roleId", roleId),
                result -> singleNode(result, "role").map(NodeMapper::toJobRole));
    }

    // ============================================================= job roles

    public List<JobRole> findAllRoles() {
        return read("findAllRoles", CypherQueries.FIND_ALL_ROLES, Map.of(),
                result -> mapRecords(result, record -> NodeMapper.toJobRole(record.get("role").asNode())));
    }

    public Optional<JobRole> findRoleById(String roleId) {
        return read("findRoleById", CypherQueries.FIND_ROLE_BY_ID,
                Map.of("roleId", roleId),
                result -> singleNode(result, "role").map(NodeMapper::toJobRole));
    }

    /** Query B. */
    public List<Skill> findRequiredSkills(String roleId) {
        return read("findRequiredSkills", CypherQueries.FIND_ROLE_REQUIRED_SKILLS,
                Map.of("roleId", roleId),
                result -> mapRecords(result, record -> NodeMapper.toSkill(record.get("skill").asNode())));
    }

    public List<String> findHiringCompanies(String roleId) {
        return read("findHiringCompanies", CypherQueries.FIND_ROLE_HIRING_COMPANIES,
                Map.of("roleId", roleId),
                result -> mapRecords(result, record -> record.get("companyName").asString()));
    }

    // ============================================================ skill gap

    /**
     * Runs the gap analysis in the database. Empty only when the user node itself is
     * missing; a user with no target role yields a {@link SkillGap} whose role is null.
     */
    public Optional<SkillGap> calculateSkillGap(String userId) {
        return read("calculateSkillGap", CypherQueries.CALCULATE_SKILL_GAP,
                Map.of("userId", userId),
                result -> {
                    if (!result.hasNext()) {
                        return Optional.empty();
                    }
                    Record record = result.next();
                    JobRole role = optionalNode(record.get("role")).map(NodeMapper::toJobRole).orElse(null);
                    return Optional.of(new SkillGap(
                            role,
                            nodeList(record.get("currentSkills"), NodeMapper::toSkill),
                            nodeList(record.get("missingSkills"), NodeMapper::toSkill)));
                });
    }

    // =============================================================== skills

    public List<Skill> findAllSkills() {
        return read("findAllSkills", CypherQueries.FIND_ALL_SKILLS, Map.of(),
                result -> mapRecords(result, record -> NodeMapper.toSkill(record.get("skill").asNode())));
    }

    public Optional<Skill> findSkillById(String skillId) {
        return read("findSkillById", CypherQueries.FIND_SKILL_BY_ID,
                Map.of("skillId", skillId),
                result -> singleNode(result, "skill").map(NodeMapper::toSkill));
    }

    public List<Skill> findSkillPrerequisites(String skillId) {
        return read("findSkillPrerequisites", CypherQueries.FIND_SKILL_PREREQUISITES,
                Map.of("skillId", skillId),
                result -> mapRecords(result, record -> NodeMapper.toSkill(record.get("skill").asNode())));
    }

    public List<Skill> findSkillUnlocks(String skillId) {
        return read("findSkillUnlocks", CypherQueries.FIND_SKILL_UNLOCKS,
                Map.of("skillId", skillId),
                result -> mapRecords(result, record -> NodeMapper.toSkill(record.get("skill").asNode())));
    }

    /** Query E. */
    public List<Technology> findSkillTechnologies(String skillId) {
        return read("findSkillTechnologies", CypherQueries.FIND_SKILL_TECHNOLOGIES,
                Map.of("skillId", skillId),
                result -> mapRecords(result,
                        record -> NodeMapper.toTechnology(record.get("technology").asNode())));
    }

    /** Query F. */
    public List<Resource> findSkillResources(String skillId) {
        return read("findSkillResources", CypherQueries.FIND_SKILL_RESOURCES,
                Map.of("skillId", skillId),
                result -> mapRecords(result,
                        record -> NodeMapper.toResource(record.get("resource").asNode())));
    }

    /**
     * Query D. Ordered skills from {@code startSkillId} to {@code endSkillId} along the
     * shortest PREREQUISITE_OF chain, or an empty list when the two are unconnected.
     */
    public List<Skill> findLearningPath(String startSkillId, String endSkillId) {
        return read("findLearningPath", CypherQueries.FIND_LEARNING_PATH,
                Map.of("startSkillId", startSkillId, "endSkillId", endSkillId),
                result -> {
                    if (!result.hasNext()) {
                        return List.of();
                    }
                    return nodeList(result.next().get("steps"), NodeMapper::toSkill);
                });
    }

    // =========================================================== traversals

    /** Query G, flattened into a node/edge snapshot. */
    public GraphSnapshot findUserGraph(String userId) {
        return read("findUserGraph", CypherQueries.FIND_USER_GRAPH,
                Map.of("userId", userId, "limit", GRAPH_PATH_LIMIT),
                this::flattenPaths);
    }

    /** Query C, flattened into a node/edge snapshot. */
    public GraphSnapshot findRoleSkillTreeGraph(String roleId) {
        return read("findRoleSkillTreeGraph", CypherQueries.FIND_ROLE_PREREQUISITE_PATHS,
                Map.of("roleId", roleId, "limit", GRAPH_PATH_LIMIT),
                this::flattenRoleSkillTree);
    }

    public List<PrerequisiteEdge> findPrerequisiteEdgesForRole(String roleId) {
        return read("findPrerequisiteEdgesForRole", CypherQueries.FIND_PREREQUISITE_EDGES_FOR_ROLE,
                Map.of("roleId", roleId, "limit", PREREQUISITE_EDGE_LIMIT),
                result -> mapRecords(result, record -> new PrerequisiteEdge(
                        record.get("fromSkillId").asString(),
                        record.get("fromSkillName").asString(),
                        record.get("toSkillId").asString(),
                        record.get("toSkillName").asString())));
    }

    // ==================================================== AI context helpers

    public List<SkillTechnology> findTechnologiesForSkills(List<String> skillIds) {
        if (skillIds.isEmpty()) {
            return List.of();
        }
        return read("findTechnologiesForSkills", CypherQueries.FIND_TECHNOLOGIES_FOR_SKILLS,
                Map.of("skillIds", skillIds, "limit", CONTEXT_LIMIT),
                result -> mapRecords(result, record -> new SkillTechnology(
                        record.get("skillName").asString(),
                        record.get("technologyName").asString())));
    }

    public List<SkillResource> findResourcesForSkills(List<String> skillIds) {
        if (skillIds.isEmpty()) {
            return List.of();
        }
        return read("findResourcesForSkills", CypherQueries.FIND_RESOURCES_FOR_SKILLS,
                Map.of("skillIds", skillIds, "limit", CONTEXT_LIMIT),
                result -> mapRecords(result, record -> new SkillResource(
                        record.get("skillName").asString(),
                        record.get("title").asString(),
                        record.get("url").asString(),
                        record.get("type").asString())));
    }

    /**
     * Assembles the full grounding context for the AI assistant. Kept in the repository
     * so the whole context is gathered with a predictable, fixed number of round trips.
     */
    public GraphContext loadGraphContext(String userId) {
        SkillGap gap = calculateSkillGap(userId).orElse(null);
        if (gap == null) {
            return new GraphContext(null, List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        }
        if (!gap.hasTargetRole()) {
            // No role chosen yet: the only facts available are the skills the user holds.
            return new GraphContext(null, gap.currentSkills(), List.of(), List.of(),
                    List.of(), List.of(), List.of());
        }

        String roleId = gap.targetRole().id();
        List<Skill> requiredSkills = findRequiredSkills(roleId);
        List<PrerequisiteEdge> prerequisites = findPrerequisiteEdgesForRole(roleId);
        List<String> missingIds = gap.missingSkills().stream().map(Skill::id).toList();

        return new GraphContext(
                gap.targetRole(),
                gap.currentSkills(),
                requiredSkills,
                gap.missingSkills(),
                prerequisites,
                findTechnologiesForSkills(missingIds),
                findResourcesForSkills(missingIds));
    }

    // ======================================================= infrastructure

    private <T> T read(String queryName, String cypher, Map<String, Object> params,
                       Function<Result, T> mapper) {
        return execute(queryName, session -> session.executeRead(tx -> mapper.apply(tx.run(cypher, params))));
    }

    private <T> T write(String queryName, String cypher, Map<String, Object> params,
                        Function<Result, T> mapper) {
        return execute(queryName, session -> session.executeWrite(tx -> mapper.apply(tx.run(cypher, params))));
    }

    private <T> T writeWithSession(String queryName, Function<Session, T> work) {
        return execute(queryName, work);
    }

    /**
     * Opens a session, runs the unit of work and translates driver failures.
     *
     * <p>The distinction matters operationally: a retryable outage should tell the client
     * to come back later (503), whereas a broken statement is our defect and should not
     * be mistaken for a database problem (500).
     */
    private <T> T execute(String queryName, Function<Session, T> work) {
        try (Session session = driver.session(sessionConfig)) {
            return work.apply(session);
        } catch (ServiceUnavailableException | SessionExpiredException | DiscoveryException
                 | TransientException | AuthenticationException ex) {
            throw new DatabaseUnavailableException(
                    "CognoDB is not reachable while running '" + queryName + "'.", ex);
        } catch (IllegalStateException ex) {
            // Driver already closed, e.g. a request arriving during shutdown.
            throw new DatabaseUnavailableException(
                    "CognoDB driver is not usable while running '" + queryName + "'.", ex);
        } catch (Neo4jException ex) {
            throw new IllegalStateException(
                    "Cypher execution failed for '" + queryName + "': " + ex.code(), ex);
        }
    }

    // ------------------------------------------------------------- mapping

    private static Optional<Node> singleNode(Result result, String key) {
        if (!result.hasNext()) {
            return Optional.empty();
        }
        return optionalNode(result.next().get(key));
    }

    private static Optional<Node> optionalNode(Value value) {
        return value == null || value.isNull() ? Optional.empty() : Optional.of(value.asNode());
    }

    private static <T> List<T> mapRecords(Result result, Function<Record, T> mapper) {
        List<T> mapped = new ArrayList<>();
        while (result.hasNext()) {
            mapped.add(mapper.apply(result.next()));
        }
        return List.copyOf(mapped);
    }

    private static <T> List<T> nodeList(Value value, Function<Node, T> mapper) {
        if (value == null || value.isNull()) {
            return List.of();
        }
        List<T> mapped = new ArrayList<>();
        for (Value element : value.values()) {
            if (!element.isNull()) {
                mapped.add(mapper.apply(element.asNode()));
            }
        }
        return List.copyOf(mapped);
    }

    /**
     * Collapses a stream of paths into a distinct node/edge snapshot.
     *
     * <p>Identity is the application-level {@code id} property rather than the driver's
     * internal element id, so the frontend gets stable, meaningful keys. Nodes without an
     * {@code id} are skipped along with any edge touching them, which keeps the response
     * referentially consistent.
     */
    private GraphSnapshot flattenPaths(Result result) {
        Map<String, GraphSnapshot.GraphNodeView> nodes = new LinkedHashMap<>();
        LinkedHashSet<GraphSnapshot.GraphEdgeView> edges = new LinkedHashSet<>();

        while (result.hasNext()) {
            collectPath(result.next().get("path").asPath(), nodes, edges);
        }

        return new GraphSnapshot(List.copyOf(nodes.values()), List.copyOf(edges));
    }

    /** Adds every node and segment of one path to the accumulating snapshot. */
    private static void collectPath(Path path,
                                    Map<String, GraphSnapshot.GraphNodeView> nodes,
                                    LinkedHashSet<GraphSnapshot.GraphEdgeView> edges) {

        for (Node node : path.nodes()) {
            addNode(nodes, node);
        }

        for (Path.Segment segment : path) {
            String source = idOf(segment.start());
            String target = idOf(segment.end());
            if (source == null || target == null) {
                continue;
            }
            Relationship relationship = segment.relationship();
            // A segment is always traversed start -> end, but the stored relationship may
            // point the other way when the pattern was matched undirected.
            boolean reversed =
                    !relationship.startNodeElementId().equals(segment.start().elementId());
            edges.add(new GraphSnapshot.GraphEdgeView(
                    reversed ? target : source,
                    reversed ? source : target,
                    relationship.type()));
        }
    }

    /**
     * Flattens query C, whose rows carry the fixed {@code (JobRole)-[:REQUIRES]->(Skill)}
     * hop as two node columns and the prerequisite chain as a separate path.
     *
     * <p>Reassembling the REQUIRES edge here is what keeps the response identical to the
     * single-path formulation, which cannot be used because CognoDB truncates a path that
     * mixes fixed and variable-length segments - see
     * {@link CypherQueries#FIND_ROLE_PREREQUISITE_PATHS}.
     *
     * <p>{@code path} is null for a required skill that unlocks nothing further; that skill
     * still belongs in the tree, so the row is kept.
     */
    private GraphSnapshot flattenRoleSkillTree(Result result) {
        Map<String, GraphSnapshot.GraphNodeView> nodes = new LinkedHashMap<>();
        LinkedHashSet<GraphSnapshot.GraphEdgeView> edges = new LinkedHashSet<>();

        while (result.hasNext()) {
            Record record = result.next();

            Node roleNode = record.get("role").asNode();
            Node requiredNode = record.get("required").asNode();
            String roleId = addNode(nodes, roleNode);
            String requiredId = addNode(nodes, requiredNode);

            if (roleId != null && requiredId != null) {
                edges.add(new GraphSnapshot.GraphEdgeView(roleId, requiredId, "REQUIRES"));
            }

            Value pathValue = record.get("path");
            if (pathValue != null && !pathValue.isNull()) {
                collectPath(pathValue.asPath(), nodes, edges);
            }
        }

        return new GraphSnapshot(List.copyOf(nodes.values()), List.copyOf(edges));
    }

    /** @return the node's application-level id, or null if it has none */
    private static String addNode(Map<String, GraphSnapshot.GraphNodeView> nodes, Node node) {
        GraphSnapshot.GraphNodeView view = toNodeView(node);
        if (view == null) {
            return null;
        }
        nodes.putIfAbsent(view.id(), view);
        return view.id();
    }

    private static GraphSnapshot.GraphNodeView toNodeView(Node node) {
        var dto = NodeMapper.toGraphNode(node);
        return dto.id() == null
                ? null
                : new GraphSnapshot.GraphNodeView(dto.id(), dto.label(), dto.type());
    }

    private static String idOf(Node node) {
        Value id = node.get("id");
        return id == null || id.isNull() ? null : id.asString();
    }
}

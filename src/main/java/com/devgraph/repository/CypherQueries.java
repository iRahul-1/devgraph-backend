package com.devgraph.repository;

/**
 * Every Cypher statement the application executes, in one place.
 *
 * <p>Two invariants hold for all of them:
 * <ul>
 *   <li><b>Fully parameterised.</b> No caller-supplied value is ever concatenated into a
 *       query string, so the queries are immune to Cypher injection and stay plan-cacheable.</li>
 *   <li><b>Plain openCypher.</b> No APOC, no vendor procedures, no CALL subqueries, and
 *       timestamps are passed in as ISO-8601 strings rather than relying on server-side
 *       temporal functions. That keeps the statements portable across CognoDB and Neo4j.</li>
 * </ul>
 */
public final class CypherQueries {

    private CypherQueries() {
    }

    /** Cheap liveness probe used by the health endpoint. */
    public static final String PING = "RETURN 1 AS ok";

    // ================================================================= users

    public static final String FIND_USER_BY_EMAIL = """
            MATCH (u:User {email: $email})
            RETURN u AS user
            LIMIT 1
            """;

    public static final String FIND_USER_BY_ID = """
            MATCH (u:User {id: $userId})
            RETURN u AS user
            LIMIT 1
            """;

    public static final String CREATE_USER = """
            CREATE (u:User {
              id: $id,
              name: $name,
              email: $email,
              passwordHash: $passwordHash,
              createdAt: $createdAt
            })
            RETURN u AS user
            """;

    /**
     * Whole profile in a single round trip: the user, the role they target and every
     * skill they hold. OPTIONAL MATCH keeps the row present for a brand-new user who
     * has neither a target role nor any skills yet.
     */
    public static final String FIND_USER_PROFILE = """
            MATCH (u:User {id: $userId})
            OPTIONAL MATCH (u)-[:TARGETS]->(role:JobRole)
            OPTIONAL MATCH (u)-[:HAS_SKILL]->(s:Skill)
            RETURN u AS user, role AS role, collect(DISTINCT s) AS skills
            """;

    /** Query A - the skills a user already has. */
    public static final String FIND_USER_SKILLS = """
            MATCH (u:User {id: $userId})
            MATCH (u)-[:HAS_SKILL]->(s:Skill)
            RETURN s AS skill
            ORDER BY s.category, s.name
            """;

    /** Idempotent: re-adding a skill the user already has is a no-op. */
    public static final String ADD_USER_SKILL = """
            MATCH (u:User {id: $userId})
            MATCH (s:Skill {id: $skillId})
            MERGE (u)-[:HAS_SKILL]->(s)
            RETURN s AS skill
            """;

    public static final String REMOVE_USER_SKILL = """
            MATCH (:User {id: $userId})-[rel:HAS_SKILL]->(:Skill {id: $skillId})
            DELETE rel
            """;

    /**
     * A user targets exactly one role, so any previous TARGETS edge is dropped first.
     * The intermediate WITH forces the delete to complete before the MERGE runs.
     */
    public static final String SET_USER_TARGET_ROLE = """
            MATCH (u:User {id: $userId})
            MATCH (role:JobRole {id: $roleId})
            OPTIONAL MATCH (u)-[existing:TARGETS]->(:JobRole)
            DELETE existing
            WITH u, role
            MERGE (u)-[:TARGETS]->(role)
            RETURN role AS role
            """;

    // ============================================================= job roles

    public static final String FIND_ALL_ROLES = """
            MATCH (r:JobRole)
            RETURN r AS role
            ORDER BY r.name
            """;

    public static final String FIND_ROLE_BY_ID = """
            MATCH (r:JobRole {id: $roleId})
            RETURN r AS role
            LIMIT 1
            """;

    /** Query B - the skills a role requires. */
    public static final String FIND_ROLE_REQUIRED_SKILLS = """
            MATCH (r:JobRole {id: $roleId})
            MATCH (r)-[:REQUIRES]->(s:Skill)
            RETURN s AS skill
            ORDER BY s.category, s.name
            """;

    public static final String FIND_ROLE_HIRING_COMPANIES = """
            MATCH (c:Company)-[:HIRES_FOR]->(:JobRole {id: $roleId})
            RETURN c.name AS companyName
            ORDER BY companyName
            """;

    // ============================================================ skill gap

    /**
     * The gap analysis itself. The set difference between required and held skills is
     * computed inside the database with a list comprehension, so the application never
     * pulls down data only to subtract it in memory.
     *
     * <p>Returns exactly one row for any existing user, with a null role and empty
     * lists when nothing has been set up yet.
     */
    public static final String CALCULATE_SKILL_GAP = """
            MATCH (u:User {id: $userId})
            OPTIONAL MATCH (u)-[:TARGETS]->(role:JobRole)
            OPTIONAL MATCH (u)-[:HAS_SKILL]->(own:Skill)
            WITH role, collect(DISTINCT own) AS ownSkills
            OPTIONAL MATCH (role)-[:REQUIRES]->(req:Skill)
            WITH role,
                 ownSkills,
                 collect(DISTINCT req) AS requiredSkills,
                 [s IN ownSkills | s.id] AS ownIds
            RETURN role AS role,
                   ownSkills AS currentSkills,
                   [s IN requiredSkills WHERE NOT s.id IN ownIds] AS missingSkills
            """;

    // =============================================================== skills

    public static final String FIND_ALL_SKILLS = """
            MATCH (s:Skill)
            RETURN s AS skill
            ORDER BY s.category, s.name
            """;

    public static final String FIND_SKILL_BY_ID = """
            MATCH (s:Skill {id: $skillId})
            RETURN s AS skill
            LIMIT 1
            """;

    /** Direct predecessors: what to learn before this skill. */
    public static final String FIND_SKILL_PREREQUISITES = """
            MATCH (p:Skill)-[:PREREQUISITE_OF]->(:Skill {id: $skillId})
            RETURN p AS skill
            ORDER BY p.name
            """;

    /** Direct successors: what this skill unlocks. */
    public static final String FIND_SKILL_UNLOCKS = """
            MATCH (:Skill {id: $skillId})-[:PREREQUISITE_OF]->(n:Skill)
            RETURN n AS skill
            ORDER BY n.name
            """;

    /** Query E - the technologies a skill is practised through. */
    public static final String FIND_SKILL_TECHNOLOGIES = """
            MATCH (s:Skill {id: $skillId})
            MATCH (s)-[:USES]->(t:Technology)
            RETURN t AS technology
            ORDER BY t.name
            """;

    /** Query F - learning resources for a skill. */
    public static final String FIND_SKILL_RESOURCES = """
            MATCH (s:Skill {id: $skillId})
            MATCH (r:Resource)-[:TEACHES]->(s)
            RETURN r AS resource
            ORDER BY r.title
            """;

    /**
     * Query D - the shortest prerequisite chain between two skills. Ordering by path
     * length and taking the first row yields the cheapest learning route rather than
     * an arbitrary one.
     */
    public static final String FIND_LEARNING_PATH = """
            MATCH path = (start:Skill {id: $startSkillId})
                         -[:PREREQUISITE_OF*1..5]->
                         (end:Skill {id: $endSkillId})
            RETURN nodes(path) AS steps, length(path) AS hops
            ORDER BY hops ASC
            LIMIT 1
            """;

    // =========================================================== traversals

    /**
     * Query C - multi-hop traversal outward from a role: every skill the role requires
     * and, transitively, the skills those unlock via PREREQUISITE_OF. Because
     * PREREQUISITE_OF points in learning order, following it forwards yields the full
     * downstream learning tree reachable from a role.
     *
     * <p><b>Portability note.</b> The obvious formulation binds one path across both hops:
     * <pre>
     *   MATCH path = (r:JobRole)-[:REQUIRES]->(s:Skill)-[:PREREQUISITE_OF*1..3]->(p:Skill)
     * </pre>
     * Neo4j returns the whole path for that pattern, but CognoDB returns <em>only the
     * variable-length portion</em> - the {@code REQUIRES} hop and the JobRole node are
     * silently dropped, so the graph explorer lost its root node. Verified directly against
     * a live instance: the same pattern split into fixed-only and variable-only halves
     * returns correct results, only the mixed form truncates.
     *
     * <p>Binding the path to the variable-length segment alone and returning the fixed hop
     * as plain node columns sidesteps the difference and behaves identically on both
     * engines. The same rule is applied throughout this file: never bind a single named
     * path across a fixed and a variable-length segment.
     */
    public static final String FIND_ROLE_PREREQUISITE_PATHS = """
            MATCH (role:JobRole {id: $roleId})-[:REQUIRES]->(required:Skill)
            OPTIONAL MATCH path = (required)-[:PREREQUISITE_OF*1..3]->(:Skill)
            RETURN role, required, path
            LIMIT $limit
            """;

    /**
     * The inverse direction of query C: which skills must come <em>before</em> the ones a
     * role requires. Flattened to edges so the service can topologically order a
     * recommended learning sequence.
     */
    public static final String FIND_PREREQUISITE_EDGES_FOR_ROLE = """
            MATCH (:JobRole {id: $roleId})-[:REQUIRES]->(target:Skill)
            MATCH path = (earlier:Skill)-[:PREREQUISITE_OF*1..3]->(target)
            UNWIND relationships(path) AS rel
            WITH startNode(rel) AS before, endNode(rel) AS after
            RETURN DISTINCT before.id   AS fromSkillId,
                            before.name AS fromSkillName,
                            after.id    AS toSkillId,
                            after.name  AS toSkillName
            ORDER BY fromSkillName, toSkillName
            LIMIT $limit
            """;

    /**
     * Query G - the neighbourhood around one user, used by the graph explorer.
     * Bounded in both depth and row count so a dense graph can never produce an
     * unbounded response.
     *
     * <p><b>The {@code none(...)} guard is a privacy control, not an optimisation.</b> The
     * traversal is undirected, which is what makes the neighbourhood rich enough to be worth
     * visualising - it picks up the skills that are prerequisites <em>of</em> the user's
     * skills, not just the ones they unlock. But undirected also means a path can leave the
     * user, reach a shared Skill, and then walk <em>back down another user's</em> HAS_SKILL
     * edge. Without the guard, any authenticated user could enumerate the id, name, skills
     * and target role of everyone who shares a single skill with them.
     *
     * <p>Pruning whole paths that pass through a foreign User node keeps the traversal
     * undirected while confining it to this user's own sub-graph.
     * {@link com.devgraph.service.GraphService} applies the same rule again on the way out,
     * so the leak stays closed even if this predicate is ever edited.
     */
    public static final String FIND_USER_GRAPH = """
            MATCH path = (u:User {id: $userId})
                         -[:HAS_SKILL|TARGETS|REQUIRES|PREREQUISITE_OF|USES*1..4]-()
            WHERE none(visited IN nodes(path)
                       WHERE visited:User AND visited.id <> $userId)
            RETURN path
            LIMIT $limit
            """;

    // ==================================================== AI context helpers

    /** Technology context for a batch of skills, used to ground the LLM prompt. */
    public static final String FIND_TECHNOLOGIES_FOR_SKILLS = """
            MATCH (s:Skill)-[:USES]->(t:Technology)
            WHERE s.id IN $skillIds
            RETURN s.name AS skillName, t.name AS technologyName
            ORDER BY skillName, technologyName
            LIMIT $limit
            """;

    /** Resource context for a batch of skills, used to ground the LLM prompt. */
    public static final String FIND_RESOURCES_FOR_SKILLS = """
            MATCH (r:Resource)-[:TEACHES]->(s:Skill)
            WHERE s.id IN $skillIds
            RETURN s.name AS skillName,
                   r.title AS title,
                   r.url AS url,
                   r.type AS type
            ORDER BY skillName, title
            LIMIT $limit
            """;
}

# DevGraph AI

An AI-assisted developer career and learning-path API, built on **CognoDB** — a managed
graph database reached with openCypher over Bolt using the official Neo4j Java driver.

---

## Overview

DevGraph AI answers one question well: *given what a developer already knows and the role
they want, what should they learn next, and in what order?*

A user registers, picks a target role such as **Java Backend Developer**, records the
skills they already have, and the API derives the rest from the graph:

- the skills that role requires,
- which of those they are missing,
- the prerequisite chains that dictate a sensible learning order,
- the technologies and learning resources attached to each gap,
- and a natural-language answer from an AI assistant that is grounded in exactly that data.

Everything is a REST API. The frontend is built separately.

## Problem

Career planning tools usually model this as tables: a `skills` table, a `roles` table, a
`role_skills` join table. That works until the interesting questions start.

> *"I know Java and SQL. What's the shortest route to Microservices, and what do I have to
> learn first?"*

In SQL that is a recursive CTE over a self-referencing join table, and the query gets
harder every time the question gains a hop. The real shape of the domain is a network:

- a role **requires** skills,
- skills are **prerequisites of** other skills, transitively and with branches,
- skills are practised through **technologies**,
- resources **teach** skills,
- companies **hire for** roles.

The valuable queries are all traversals — *reachability*, *shortest path*, *neighbourhood*.
That is what a graph database is for, and it is why this project uses one.

## Features

| Area | What it does |
|---|---|
| **Authentication** | Registration and login, BCrypt password hashing, stateless JWT |
| **Profile** | Read own profile, add/remove skills, set a target role |
| **Job roles** | Browse roles with their required skills and hiring companies |
| **Skill graph** | Skill catalogue, prerequisites, unlocked skills, technologies, resources |
| **Skill-gap analysis** | Set difference computed *inside* CognoDB, then ordered by prerequisite |
| **Learning path** | Shortest multi-hop `PREREQUISITE_OF` chain between any two skills |
| **Graph explorer** | Traversal results flattened into a `nodes` / `relationships` payload for visualisation |
| **AI assistant** | Retrieval-augmented advice grounded in the user's own sub-graph |
| **Ops** | Liveness + database-readiness probes, uniform error envelope, OpenAPI docs, Docker image |

## Technology Stack

| Layer | Choice |
|---|---|
| Language / runtime | Java 17 |
| Framework | Spring Boot 3.5, Spring Web, Spring Security, Spring Validation |
| Database | **CognoDB Cloud** (openCypher over Bolt) — the only datastore |
| Database access | Official Neo4j Java Driver 5.28 |
| AI | Spring AI 1.0 (`ChatClient`) against any OpenAI-compatible provider (OpenAI, Gemini) |
| Auth | JJWT 0.12 (HS256), BCrypt |
| Docs | springdoc-openapi (Swagger UI) |
| Testing | JUnit 5, Mockito, AssertJ, embedded openCypher server (test scope) |
| Build | Maven (wrapper included) |
| Packaging | Multi-stage Dockerfile, Java 17 JRE runtime |

No PostgreSQL, MySQL or MongoDB. No Redis, Kafka, RabbitMQ, Kubernetes or microservices.
One modular-monolith process plus a managed graph database.

## Why CognoDB?

Developer career planning is relationship-heavy. A target role is connected to required
skills, skills have prerequisites, skills map to technologies, and resources teach skills.
Queries such as finding a multi-hop learning path from Java to Microservices are naturally
expressed as graph traversals.

Concretely, three things get much easier:

**1. Variable-depth traversal is a first-class operation.** The learning path from Java to
Microservices is:

```cypher
MATCH path = (start:Skill {id: $startSkillId})
             -[:PREREQUISITE_OF*1..5]->
             (end:Skill {id: $endSkillId})
RETURN nodes(path) AS steps, length(path) AS hops
ORDER BY hops ASC
LIMIT 1
```

The `*1..5` is the whole feature. The relational equivalent is a recursive CTE that has to
be rewritten as the graph grows new shapes, and it gets slower with each hop because every
level is another join.

**2. Set operations happen where the data is.** The skill gap is computed in the database,
so the application never downloads two lists in order to subtract them:

```cypher
MATCH (u:User {id: $userId})
OPTIONAL MATCH (u)-[:TARGETS]->(role:JobRole)
OPTIONAL MATCH (u)-[:HAS_SKILL]->(own:Skill)
WITH role, collect(DISTINCT own) AS ownSkills
OPTIONAL MATCH (role)-[:REQUIRES]->(req:Skill)
WITH role, ownSkills, collect(DISTINCT req) AS requiredSkills,
     [s IN ownSkills | s.id] AS ownIds
RETURN role,
       ownSkills AS currentSkills,
       [s IN requiredSkills WHERE NOT s.id IN ownIds] AS missingSkills
```

**3. The retrieval step for the AI is a neighbourhood query.** Grounding the LLM means
"fetch everything within a few hops of this user". In a graph that is one traversal; in a
relational schema it is half a dozen joins that must be maintained in lockstep with the
prompt.

The model is also *meaningfully* a graph rather than tables in disguise: `PREREQUISITE_OF`
is a genuine edge between two rows of the same entity, and the direction carries semantics
(it points in learning order). That relationship is what all the interesting queries walk.

## Graph Data Model

```mermaid
graph TD
    User[User]
    JobRole[JobRole]
    Skill[Skill]
    Technology[Technology]
    Resource[Resource]
    Project[Project]
    Company[Company]

    User -->|HAS_SKILL| Skill
    User -->|TARGETS| JobRole
    JobRole -->|REQUIRES| Skill
    Skill -->|PREREQUISITE_OF| Skill
    Skill -->|USES| Technology
    Resource -->|TEACHES| Skill
    Project -->|BUILT_WITH| Technology
    Company -->|HIRES_FOR| JobRole
```

A concrete slice of the seeded graph:

```mermaid
graph LR
    U((Rahul)) -->|HAS_SKILL| JAVA[Java]
    U -->|TARGETS| ROLE[Java Backend Developer]
    ROLE -->|REQUIRES| SB[Spring Boot]
    ROLE -->|REQUIRES| MS[Microservices]
    JAVA -->|PREREQUISITE_OF| SB
    SB -->|PREREQUISITE_OF| REST[REST APIs]
    REST -->|PREREQUISITE_OF| MS
    MS -->|PREREQUISITE_OF| KAFKA[Kafka]
    SB -->|USES| TSB{{Spring Boot}}
    DOC[/Spring Boot Docs/] -->|TEACHES| SB
    CO[Northwind Systems] -->|HIRES_FOR| ROLE
```

### Node properties

| Node | Properties |
|---|---|
| `User` | `id`, `name`, `email`, `passwordHash`, `createdAt` |
| `JobRole` | `id`, `name`, `description` |
| `Skill` | `id`, `name`, `category`, `description` |
| `Technology` | `id`, `name`, `description` |
| `Resource` | `id`, `title`, `url`, `type` |
| `Project` | `id`, `name`, `description` |
| `Company` | `id`, `name` |

`PREREQUISITE_OF` points **in learning order**: `(Java)-[:PREREQUISITE_OF]->(Spring Boot)`
reads as *"Java comes before Spring Boot"*. Every traversal in the codebase depends on that
convention, so it is worth stating once.

## Architecture

A modular monolith with one dependency direction: `controller → service → repository → CognoDB`.

```
src/main/java/com/devgraph/
├── config/          CognoDbConfig, SecurityConfig, AiConfig, OpenApiConfig
├── controller/      Auth, User, JobRole, Skill, Graph, Ai, Health — HTTP mapping only
├── service/         Auth, User, JobRole, Skill, Graph, Ai — all business logic
├── repository/      CognoDbRepository + CypherQueries — every Cypher statement
├── security/        JwtService, JwtAuthenticationFilter, AuthenticatedUser
├── dto/             auth/ user/ role/ skill/ graph/ ai/ — the wire contract
├── model/           Domain records mapped from graph nodes
├── mapper/          NodeMapper (driver → domain), DtoMapper (domain → DTO)
├── exception/       GlobalExceptionHandler + typed exceptions
├── bootstrap/       GraphSchemaInitializer, SeedDataRunner, CypherScriptParser
└── DevGraphApplication
```

Three boundaries are enforced deliberately:

- **Controllers hold no logic.** They read the principal, delegate, and return a DTO.
- **Driver types never escape the repository.** `org.neo4j.driver.types.Node`, `Path` and
  `Relationship` are converted by `NodeMapper` and `CognoDbRepository#flattenPaths`. No
  driver object is ever serialised to a client.
- **All Cypher lives in `CypherQueries`.** One file to review for injection safety, query
  shape and portability.

### Cypher safety

Every statement is **fully parameterised** — `$userId`, `$roleId`, `$skillId`, `$limit`.
No caller-supplied value is ever concatenated into a query string, which makes the queries
immune to Cypher injection and keeps them plan-cacheable.

The statements also stay within portable openCypher: no APOC, no vendor procedures, no
`CALL` subqueries, and timestamps are passed in as ISO-8601 strings rather than relying on
server-side temporal functions.

### The AI flow

```
question ─▶ fixed, parameterised Cypher ─▶ graph context ─▶ prompt ─▶ ChatClient ─▶ answer
```

Two decisions matter here:

**The LLM never touches Cypher.** There is no text-to-Cypher agent. Retrieval is a fixed
set of reviewed queries keyed on the caller's own user id, so no prompt can widen the data
the assistant is able to read.

**Only the prose is generated.** `recommendedSkills` and `reasoning` are computed from the
graph — a topological sort of the missing skills over their prerequisite edges. Even if the
model hallucinates in its prose, the structured part of the response cannot contain a skill
or a prerequisite that CognoDB does not actually hold.

The user id always comes from the verified JWT. `AiAdviceRequest` has no user field at all,
so advice cannot be requested "as" somebody else.

---

## Getting started

### Prerequisites

- Java 17+
- A CognoDB Cloud instance (Bolt URI, username, password)
- An OpenAI API key — **optional**, see below

### 1. Configure

Two ways to supply configuration. Both keep secrets out of git.

**Option A — a local config file (easiest for IDE runs).** The packaged `application.yml`
sets `spring.profiles.default: local`, and Spring Boot searches `./config/`, so a file there
is picked up automatically. The application then runs with no environment variables set at
all — just hit **Run** in IntelliJ.

```bash
cp config/application-local.yml.example config/application-local.yml   # fill in real values
```

`config/` is git-ignored except for the template, so real credentials cannot be committed
even by accident. Put them *there*, never in `src/main/resources/application.yml` — that
file is committed.

The filename matters. A plain `config/application.yml` would also be on the config search
path during `mvn test` and would silently override the test configuration, pointing the
suite at the live database with a real API key. Because `application-local.yml` is
profile-specific it loads only when the `local` profile is active, and the test
configuration pins `spring.profiles.active: test`, so the suite stays hermetic.

**Option B — environment variables (for containers and CI).**

```bash
cp .env.example .env       # then fill in real values
```

| Variable | Required | Purpose |
|---|---|---|
| `COGNODB_URI` | yes | e.g. `bolt+s://<instance-id>.databases.cognodb.cloud` |
| `COGNODB_USERNAME` | yes | CognoDB user |
| `COGNODB_PASSWORD` | yes | CognoDB password |
| `COGNODB_DATABASE` | no | Blank uses the instance default |
| `JWT_SECRET` | yes | **≥ 32 characters.** `openssl rand -base64 48` |
| `JWT_EXPIRATION` | no | Token lifetime in ms (default `86400000`) |
| `OPENAI_API_KEY` | no | Omit to run without an LLM (see below) |
| `OPENAI_BASE_URL` | no | Default `https://api.openai.com`. Point at any OpenAI-compatible provider |
| `OPENAI_COMPLETIONS_PATH` | no | Default `/v1/chat/completions` |
| `OPENAI_MODEL` | no | Default `gpt-4o-mini` |
| `FRONTEND_URL` | no | Comma-separated CORS origins (default `http://localhost:5173`) |
| `SEED_DATA_ENABLED` | no | `true` for one run to load reference data (default `false`) |
| `SCHEMA_INIT_ENABLED` | no | Best-effort uniqueness constraints (default `true`) |
| `PORT` | no | Default `8080` |

Values resolve in Spring Boot's normal precedence order, highest first: **environment
variables** → **`./config/application.yml`** → the packaged defaults in
`src/main/resources/application.yml`. So Option B wins where both are present, and a
container can always override a stray local file. Relaxed binding means `COGNODB_URI` and
`cognodb.uri` are the same property.

No secret is committed, and no credential has a working default. `JWT_SECRET` is validated
at startup — too short and the application refuses to boot rather than issuing weakly
signed tokens.

### 2. Load the seed data (once)

```bash
SEED_DATA_ENABLED=true ./mvnw spring-boot:run
```

This loads `src/main/resources/seed.cypher`: 4 job roles, 21 skills, 15 technologies,
22 resources, 4 companies, 4 projects, and the relationships between them.

Seeding is **idempotent and non-destructive**. Every statement is a `MERGE`, so re-running
converges on the same graph rather than duplicating it, and nothing is ever deleted —
users registered through the API and their `HAS_SKILL` / `TARGETS` edges are untouched.
Stop the app, set `SEED_DATA_ENABLED=false`, and restart for normal operation.

### 3. Run

```bash
./mvnw spring-boot:run
```

Then:

- Health: <http://localhost:8080/api/health>
- Swagger UI: <http://localhost:8080/swagger-ui.html>

### Choosing a chat model

Spring AI's OpenAI client speaks the OpenAI chat-completions protocol, which several
providers implement. The endpoint is therefore configuration, not code — the assistant runs
against OpenAI, Google Gemini, or any compatible gateway without a change to the source.

To use **Gemini** (it has a free tier — get a key from
[aistudio.google.com/apikey](https://aistudio.google.com/apikey)):

```bash
OPENAI_API_KEY=<your-gemini-api-key>
OPENAI_BASE_URL=https://generativelanguage.googleapis.com
OPENAI_COMPLETIONS_PATH=/v1beta/openai/chat/completions
OPENAI_MODEL=gemini-3.6-flash
```

The resolved endpoint and model are logged at startup (never the key), so a misconfigured
base URL is visible immediately rather than surfacing as an opaque URI error on the first
request.

### Running without any key

The graph half of this application is the substance, and it stays fully usable without an
LLM. With `OPENAI_API_KEY` unset, no `ChatClient` bean is created and `POST /api/ai/advice`
still returns a real answer — one computed deterministically from the graph, clearly
labelled as such. `GET /api/health/db` reports `"aiAssistant": "NOT_CONFIGURED"`.

## API reference

Public: `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/health*`.
Everything else needs `Authorization: Bearer <token>`.

> **Building the frontend?** [`FRONTEND_INTEGRATION.md`](FRONTEND_INTEGRATION.md) is the full
> contract — every request and response body captured from the running API, plus the
> integration gotchas (skill-gap returns names not ids, `204` with an empty body, nullable
> `targetRole`, empty-path-is-a-success). [`FRONTEND_PROMPT.md`](FRONTEND_PROMPT.md) is a
> paste-ready brief for an AI coding agent or a new developer.

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/auth/register` | Create an account |
| `POST` | `/api/auth/login` | Exchange credentials for a JWT |
| `GET` | `/api/users/me` | Own profile with target role and skills |
| `POST` | `/api/users/me/skills/{skillId}` | Add `HAS_SKILL` (idempotent) |
| `DELETE` | `/api/users/me/skills/{skillId}` | Remove `HAS_SKILL` |
| `PUT` | `/api/users/me/target-role/{roleId}` | Set `TARGETS` (replaces any previous) |
| `GET` | `/api/users/me/skill-gap` | Gap analysis, ordered by prerequisite |
| `GET` | `/api/roles` | All job roles |
| `GET` | `/api/roles/{roleId}` | Role with required skills and hiring companies |
| `GET` | `/api/skills` | Skill catalogue |
| `GET` | `/api/skills/{skillId}` | Skill with prerequisites, unlocks, tech, resources |
| `GET` | `/api/skills/{skillId}/technologies` | Query E |
| `GET` | `/api/skills/{skillId}/resources` | Query F |
| `GET` | `/api/skills/learning-path?from=&to=` | Query D — shortest prerequisite chain |
| `GET` | `/api/graph/me` | Query G — the user's neighbourhood, for visualisation |
| `GET` | `/api/graph/roles/{roleId}/skill-tree` | Query C — a role's multi-hop skill tree |
| `POST` | `/api/ai/advice` | Graph-grounded career advice |
| `GET` | `/api/health` | Liveness (never touches the database) |
| `GET` | `/api/health/db` | Readiness — CognoDB connectivity |

### Walkthrough

```bash
# 1. Register
curl -X POST localhost:8080/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"name":"Rahul Kewat","email":"rahul@example.com","password":"Password@123"}'
# 201 {"message":"Registration successful"}

# 2. Log in and keep the token
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"rahul@example.com","password":"Password@123"}' \
  | sed -E 's/.*"token":"([^"]+)".*/\1/')

# 3. Aim at a role and declare what you already know
curl -X PUT  localhost:8080/api/users/me/target-role/role-java-backend -H "Authorization: Bearer $TOKEN"
for s in skill-java skill-sql skill-git; do
  curl -X POST localhost:8080/api/users/me/skills/$s -H "Authorization: Bearer $TOKEN"
done

# 4. What's missing, in learning order
curl localhost:8080/api/users/me/skill-gap -H "Authorization: Bearer $TOKEN"

# 5. Ask the assistant
curl -X POST localhost:8080/api/ai/advice \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"question":"I know Java and SQL. What should I learn next?"}'
```

Step 4 returns the missing skills already topologically sorted:

```json
{
  "targetRole": "Java Backend Developer",
  "currentSkills": ["Java", "SQL", "Git"],
  "missingSkills": ["PostgreSQL", "Spring Boot", "REST APIs", "Microservices", "Docker", "Kafka"]
}
```

## Error handling

Every failure uses one envelope, with a stable machine-readable code:

```json
{
  "error": "DATABASE_UNAVAILABLE",
  "message": "The graph database is temporarily unavailable.",
  "timestamp": "2026-08-24T12:23:19.919Z"
}
```

| Status | `error` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | Bean-validation failure; includes a per-field `details` map |
| 400 | `MALFORMED_REQUEST` / `BAD_REQUEST` | Unparseable body, or a semantically invalid request |
| 401 | `UNAUTHORIZED` | Missing, expired, tampered or wrongly-signed token |
| 403 | `FORBIDDEN` | Authenticated but not permitted |
| 404 | `NOT_FOUND` | No such node |
| 409 | `CONFLICT` | Email already registered |
| 500 | `INTERNAL_ERROR` | Unexpected fault |
| 503 | `DATABASE_UNAVAILABLE` | CognoDB unreachable |
| 503 | `AI_UNAVAILABLE` | Chat model call failed |

Connection strings, credentials, Cypher text and stack traces never reach a client. The
full technical detail is logged server-side instead.

A retryable outage (503) is distinguished from a broken statement (500) rather than
collapsing both into "database problem" — the first means *come back later*, the second
means *this is our bug*.

## Security

- **BCrypt** password hashing; plaintext never leaves `AuthService` and is never logged.
- **Stateless JWT**, HS256, carrying only user id, email, issuer and expiry. The secret is
  required from the environment and must be ≥ 256 bits.
- **Deny by default**: `anyRequest().authenticated()` covers every route added later.
- **CSRF disabled** — safe precisely *because* auth travels in an `Authorization` header
  rather than an ambient cookie, so a cross-site form post cannot authenticate itself.
- **Explicit CORS origins** from `FRONTEND_URL`; `*` is filtered out and never honoured.
- **No user-addressable ids.** Every mutating route is `/api/users/me/...` and reads the
  actor from the token, so there is no `/api/users/{id}` to tamper with.
- **The graph explorer is scoped to one user.** `/api/graph/me` traverses undirected, which
  is what makes the neighbourhood worth visualising — but an undirected walk can leave the
  user, reach a shared `Skill`, and come back down *another* user's `HAS_SKILL` edge. Left
  alone, any authenticated user could enumerate the id, name, skills and target role of
  everyone sharing a single skill with them. The query prunes paths that pass through a
  foreign `User` node, and `GraphService` applies the same rule again on the way out so a
  future edit to the Cypher cannot silently reopen it. Covered by regression tests at both
  layers.
- **Login does not leak account existence.** An unknown email and a wrong password return
  the same message, and the unknown-email branch still performs a hash comparison so
  response time does not reveal the difference either.
- Spring Boot's default in-memory user is explicitly excluded, so no generated password is
  created or printed at startup.

## Testing

```bash
./mvnw test      # 61 unit tests
./mvnw verify    # + 37 integration tests against a real openCypher engine
```

**Unit tests** (Mockito) cover `AuthService`, `JwtService`, `SkillService`, `GraphService`
and `AiService`: registration, duplicate email, login success and failure, token
generation and every rejection path, skill-gap calculation, prerequisite ordering
(including cycles), graph projection, and AI context assembly. `AuthServiceTest` uses a
real `BCryptPasswordEncoder` rather than a mock, so hashing is genuinely exercised.

**`CognoDbRepositoryIT`** executes *every* statement in `CypherQueries` against an embedded
openCypher server over Bolt, with the same official driver used in production. It loads the
real `seed.cypher` through the real parser, so the shipped data and the client-side
statement splitting are verified too.

That integration test exists because mock-based tests cannot catch the failures that matter
most here: a typo in a query, a list comprehension that does not mean what it reads like, a
path-flattening bug. Graph queries are the substance of this project, so they are executed
in CI rather than only asserted against stubs.

> **Caveat, stated plainly:** the integration test runs an embedded Neo4j instance, not
> CognoDB. It proves the queries are valid openCypher and that the mapping code agrees with
> what they return. It cannot prove CognoDB behaves identically. The queries are
> deliberately restricted to portable openCypher to keep that gap small, and the harness is
> test-scoped so it has no effect on the deployed artefact.
>
> That caveat is not theoretical — it caught something real. Every endpoint was also
> exercised against a live CognoDB Cloud instance, which surfaced one genuine divergence in
> path handling that the embedded engine did not reproduce. See *Named paths never mix fixed
> and variable-length segments* under **Design decisions**.

### Verified against a live instance

Beyond the automated suite, the full flow was run end to end against a real CognoDB Cloud
instance and a real chat model:

- connection over `bolt+s://`, all 8 uniqueness constraints applied;
- seeding loaded 70 nodes and 120 relationships, and re-running created nothing new;
- register → login → set target role → add skills → skill-gap → learning path → graph
  explorer → AI advice, all returning correct data;
- the skill gap matched the documented output exactly;
- error paths confirmed: 409 on duplicate email, 401 on bad password, 404 on unknown ids,
  400 on an invalid learning-path request, 503 with no internal detail when the database is
  unreachable;
- the AI assistant, asked whether to learn Rust or Elixir and whether COBOL is a
  prerequisite of Kafka, correctly refused all three and cited the actual graph edges —
  the grounding works.

## Docker

```bash
docker build -t devgraph-ai .

docker run --rm -p 8080:8080 \
  -e COGNODB_URI="bolt+s://<instance-id>.databases.cognodb.cloud" \
  -e COGNODB_USERNAME="cognodb" \
  -e COGNODB_PASSWORD="..." \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e OPENAI_API_KEY="..." \
  -e FRONTEND_URL="http://localhost:5173" \
  devgraph-ai
```

Multi-stage build: a JDK image compiles the jar, an Alpine JRE image runs it as a
non-root user. CognoDB is a managed service and is deliberately **not** containerised —
the application dials out to it over Bolt.

`--env-file .env` also works if you prefer.

## Design decisions

Things a reviewer might reasonably ask about:

**Records instead of Lombok.** Domain types and DTOs are all immutable value carriers,
which is exactly what Java 17 records are for. That made the Lombok dependency and its
annotation-processor configuration dead weight, so it was dropped.

**Skill gap ordered, not just listed.** A depth-bounded traversal returns the same skill
via several paths and in no useful order. `SkillService#orderByPrerequisites` runs a Kahn
topological sort over the sub-graph induced by the missing skills — edges to skills the
user already holds are ignored, ties break alphabetically for determinism, and skills
caught in a data cycle are appended rather than silently dropped.

**An undirected traversal needed an explicit privacy guard.** Query G walks
`HAS_SKILL|TARGETS|REQUIRES|PREREQUISITE_OF|USES` undirected up to four hops. Undirected is
the right call — it surfaces the skills that are prerequisites *of* the user's skills, not
only the ones they unlock — but it also means a path can go
`me → HAS_SKILL → shared Skill → ← HAS_SKILL ← someone else`. Testing with two accounts that
shared one skill confirmed the endpoint was returning the other user's id and name. Adding
`WHERE none(visited IN nodes(path) WHERE visited:User AND visited.id <> $userId)` prunes
those paths while keeping the traversal undirected. Both regression tests were written from
the observed failure, not from the fix.

**Named paths never mix fixed and variable-length segments.** This one came out of testing
against a live CognoDB instance. The natural way to express query C is a single path across
both hops:

```cypher
MATCH path = (r:JobRole)-[:REQUIRES]->(s:Skill)-[:PREREQUISITE_OF*1..3]->(p:Skill)
```

Neo4j returns the whole path for that pattern. **CognoDB returns only the variable-length
portion** — the `REQUIRES` hop and the `JobRole` node are silently dropped, so
`/api/graph/roles/{roleId}/skill-tree` came back as a rootless forest of skills. Isolating
it confirmed the cause: fixed-length-only patterns are fine, variable-length-only patterns
are fine, only the mixed form truncates.

The fix binds the path to the variable-length segment alone and returns the fixed hop as
plain node columns, reassembling the edge in the mapper:

```cypher
MATCH (role:JobRole {id: $roleId})-[:REQUIRES]->(required:Skill)
OPTIONAL MATCH path = (required)-[:PREREQUISITE_OF*1..3]->(:Skill)
RETURN role, required, path
```

That behaves identically on both engines, and the rule is applied throughout
`CypherQueries`. Worth noting *how* this was caught: the integration test asserted only that
some `REQUIRES` edge existed, which passed on Neo4j while the live endpoint was broken. The
test now asserts the role is present as the root and that there is exactly one `REQUIRES`
edge per required skill.

**Query C's direction.** `PREREQUISITE_OF` points in learning order, so
`(JobRole)-[:REQUIRES]->(Skill)-[:PREREQUISITE_OF*1..3]->(Skill)` walks *forward* and
yields the downstream skill tree reachable from a role — exposed as
`/api/graph/roles/{roleId}/skill-tree`. The opposite question ("what must come *before* the
skills this role requires?") is a separate query, `FIND_PREREQUISITE_EDGES_FOR_ROLE`, which
is what feeds the learning-order sort. Both are useful; they are not the same traversal.

**Health split in two.** `/api/health` is pure liveness and never touches the database, so
a database blip cannot make an orchestrator kill a healthy container. `/api/health/db` is
the readiness probe that actually round-trips to CognoDB.

**Startup does not verify connectivity.** The driver connects lazily on purpose: the
application boots and serves `/api/health` even while CognoDB is briefly unreachable.
`GraphSchemaInitializer` probes once with `verifyConnectivity()` and skips itself if that
fails — without that single probe, an unreachable database would make each constraint
statement exhaust the driver's retry budget in turn and turn a missing database into a
multi-minute startup hang.

**`swagger-annotations-jakarta` is pinned.** Spring AI transitively brings 2.2.25 while
springdoc ships swagger-core 2.2.30. Maven's nearest-definition rule put the older
annotations JAR on the classpath, and `/v3/api-docs` failed at runtime with
`NoSuchMethodError: Parameter.validationGroups()`. The pin in `dependencyManagement`
aligns them; the comment there explains why so nobody "cleans it up".

**`OPENAI_API_KEY` has a placeholder default.** Spring AI's OpenAI auto-configuration
asserts the key is non-blank, so an empty value fails the entire application context — not
just the AI feature. The property therefore defaults to a sentinel, and `AiConfig` treats
that sentinel as "not configured" when deciding whether to create the `ChatClient`.

## Known limitations

Honest scope notes for a two-day build:

- **Email uniqueness relies on a database constraint.** `AuthService` checks for an existing
  email before writing, which is two round trips and therefore racy on its own.
  `GraphSchemaInitializer` closes that window with a uniqueness constraint on
  `(:User).email`. Verified against a live CognoDB instance: all 8 constraints apply
  cleanly (`Graph constraints verified (8 in place)`). Constraint DDL is still the most
  divergent part of openCypher across implementations, so the initializer degrades to a
  warning rather than failing startup if an instance rejects it — check the startup log.
- **No refresh tokens.** A single access token with a configurable lifetime. Adding refresh
  and revocation would mean persisting token state, which is out of scope here.
- **No pagination.** The skill and role catalogues are small reference data. Graph traversals
  *are* bounded — depth caps plus server-side `LIMIT` — so no response is unbounded.
- **Rate limiting is absent**, including on `/api/ai/advice`, which costs money per call. In
  a real deployment that endpoint would sit behind a per-user quota.
- **Swagger UI is publicly reachable** for ease of review. It would be disabled or moved
  behind an internal route in production.
- **The AI answer is not cached.** Identical questions re-query the graph and re-call the
  model.

## Project layout

```
.
├── Dockerfile                     Multi-stage build, non-root runtime
├── pom.xml                        Maven build
├── mvnw / mvnw.cmd                Maven wrapper — no local Maven needed
├── .env.example                   Placeholders only; never real secrets
├── config/
│   └── application-local.yml.example  Template for local overrides (config/ git-ignored)
├── src/main/java/com/devgraph/    Application code (see Architecture)
├── src/main/resources/
│   ├── application.yml            Committed defaults — env placeholders only, no secrets
│   └── seed.cypher                Idempotent MERGE-only reference data
└── src/test/java/com/devgraph/    Unit tests + CognoDbRepositoryIT
```

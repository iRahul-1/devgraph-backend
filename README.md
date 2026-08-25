# DevGraph AI

**An AI-assisted developer career and learning-path API, built on a graph database.**

Java 17 · Spring Boot 3.5 · CognoDB (openCypher over Bolt) · Spring AI · 98 tests

---

## Contents

| | |
|---|---|
| [Overview](#overview) | What it does and who it's for |
| [The problem](#the-problem) | Why tables are the wrong shape for this |
| [Why a graph database](#why-a-graph-database) | Three concrete wins, with the queries |
| [Graph data model](#graph-data-model) | Nodes, relationships, properties |
| [Architecture](#architecture) | Layers, request lifecycle, dependency rules |
| **[Features in detail](#features-in-detail)** | **One section per feature — start here** |
| [Getting started](#getting-started) | Configure, seed, run |
| [API reference](#api-reference) | Every endpoint, grouped by feature |
| [Error handling](#error-handling) | The envelope and the status-code policy |
| [Security](#security) | What is defended and how |
| [Testing](#testing) | 61 unit + 37 integration, and what they prove |
| [Docker & deployment](#docker--deployment) | Image, env vars, probes |
| [Design decisions](#design-decisions) | The non-obvious calls, with reasoning |
| [Known limitations](#known-limitations) | Honest scope notes |

---

## Overview

DevGraph AI answers one question well:

> *Given what a developer already knows and the role they want — what should they learn next, and in what order?*

A user registers, picks a target role such as **Java Backend Developer**, records the skills
they already have, and the API derives everything else from the graph:

```mermaid
flowchart LR
    A["I know Java, SQL, Git"] --> B{{"Graph traversal"}}
    C["I want: Java Backend Developer"] --> B
    B --> D["Missing: PostgreSQL, Spring Boot,<br/>REST APIs, Microservices, Docker, Kafka"]
    B --> E["Learn in this order<br/>(prerequisites first)"]
    B --> F["Resources for each gap"]
    B --> G["Grounded AI advice"]

    style B fill:#2d3748,color:#fff
    style D fill:#4a5568,color:#fff
    style E fill:#4a5568,color:#fff
```

Everything is a REST API returning JSON. The frontend is a separate project — see
[`FRONTEND_INTEGRATION.md`](FRONTEND_INTEGRATION.md) for the full contract.

### Features at a glance

| # | Feature | Endpoint(s) | What makes it interesting |
|---|---|---|---|
| 1 | [Authentication](#1-authentication) | `/api/auth/*` | BCrypt + stateless JWT, no account enumeration |
| 2 | [Profile & skills](#2-profile-and-skills) | `/api/users/me/**` | Idempotent edge writes, exactly-one target role |
| 3 | [Job roles](#3-job-roles) | `/api/roles/**` | Two hops of context in one response |
| 4 | [Skill graph](#4-skill-graph) | `/api/skills/**` | A skill's full neighbourhood in one call |
| 5 | **[Skill-gap analysis](#5-skill-gap-analysis)** | `/api/users/me/skill-gap` | Set difference computed *inside* the database, then topologically sorted |
| 6 | **[Learning path](#6-learning-path)** | `/api/skills/learning-path` | Shortest multi-hop chain between any two skills |
| 7 | **[Graph explorer](#7-graph-explorer)** | `/api/graph/**` | Traversals flattened for visualisation, scoped to one user |
| 8 | **[AI assistant](#8-ai-assistant)** | `/api/ai/advice` | Retrieval-augmented, provider-agnostic, structurally ungrounded-proof |
| 9 | [Seeding & schema](#9-seeding-and-schema) | startup | Idempotent, non-destructive, opt-in |
| 10 | [Health probes](#10-health-probes) | `/api/health/**` | Liveness split from readiness on purpose |

---

## The problem

Career-planning tools usually model this domain as tables: a `skills` table, a `roles` table,
a `role_skills` join table. That works until the interesting questions start.

> *"I know Java and SQL. What's the shortest route to Microservices, and what do I have to
> learn first?"*

In SQL that's a recursive CTE over a self-referencing join table, and it gets harder every
time the question gains a hop. The real shape of the domain is a **network**:

```mermaid
flowchart TD
    R["JobRole<br/>Java Backend Developer"] -->|REQUIRES| S1["Skill<br/>Microservices"]
    S2["Skill<br/>Java"] -->|PREREQUISITE_OF| S3["Skill<br/>Spring Boot"]
    S3 -->|PREREQUISITE_OF| S4["Skill<br/>REST APIs"]
    S4 -->|PREREQUISITE_OF| S1
    S3 -->|USES| T["Technology<br/>Spring Boot"]
    Res["Resource<br/>Spring Boot Docs"] -->|TEACHES| S3
    C["Company<br/>Northwind Systems"] -->|HIRES_FOR| R

    style R fill:#2b6cb0,color:#fff
    style C fill:#276749,color:#fff
    style T fill:#975a16,color:#fff
    style Res fill:#553c9a,color:#fff
```

Every valuable query here is a **traversal** — reachability, shortest path, neighbourhood.
That's what a graph database is for.

---

## Why a graph database

Developer career planning is relationship-heavy. A target role connects to required skills,
skills have prerequisites, skills map to technologies, resources teach skills. Queries such
as *"find a multi-hop learning path from Java to Microservices"* are naturally expressed as
graph traversals.

Three things get concretely easier:

### 1. Variable-depth traversal is a first-class operation

```cypher
MATCH path = (start:Skill {id: $startSkillId})
             -[:PREREQUISITE_OF*1..5]->
             (end:Skill {id: $endSkillId})
RETURN nodes(path) AS steps, length(path) AS hops
ORDER BY hops ASC
LIMIT 1
```

The `*1..5` **is** the feature. The relational equivalent is a recursive CTE that must be
rewritten as the graph grows new shapes, and it slows down with each hop because every level
is another join.

### 2. Set operations happen where the data is

The skill gap is computed in the database — the application never downloads two lists in
order to subtract them:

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

### 3. The AI's retrieval step is just a neighbourhood query

Grounding an LLM means *"fetch everything within a few hops of this user"*. In a graph that's
one traversal; in a relational schema it's half a dozen joins that must be maintained in
lockstep with the prompt.

The model is also **meaningfully** a graph rather than tables in disguise: `PREREQUISITE_OF`
is a genuine edge between two rows of the same entity, and its direction carries semantics.
That single relationship is what all the interesting queries walk.

---

## Graph data model

```mermaid
flowchart TD
    User[("User")]
    JobRole["JobRole"]
    Skill["Skill"]
    Technology["Technology"]
    Resource["Resource"]
    Project["Project"]
    Company["Company"]

    User -->|HAS_SKILL| Skill
    User -->|TARGETS| JobRole
    JobRole -->|REQUIRES| Skill
    Skill -->|PREREQUISITE_OF| Skill
    Skill -->|USES| Technology
    Resource -->|TEACHES| Skill
    Project -->|BUILT_WITH| Technology
    Company -->|HIRES_FOR| JobRole

    style User fill:#2b6cb0,color:#fff
    style Skill fill:#2d3748,color:#fff
    style JobRole fill:#276749,color:#fff
```

### Node properties

| Node | Properties | Seeded |
|---|---|---|
| `User` | `id`, `name`, `email`, `passwordHash`, `createdAt` | — (created via API) |
| `JobRole` | `id`, `name`, `description` | 4 |
| `Skill` | `id`, `name`, `category`, `description` | 21 |
| `Technology` | `id`, `name`, `description` | 15 |
| `Resource` | `id`, `title`, `url`, `type` | 22 |
| `Project` | `id`, `name`, `description` | 4 |
| `Company` | `id`, `name` | 4 |

**70 nodes, 120 relationships** in the seed set.

### The one convention that matters

`PREREQUISITE_OF` points **in learning order**:

```
(Java) -[:PREREQUISITE_OF]-> (Spring Boot)
  ↑                              ↑
  learn this first          then this
```

Every traversal in the codebase depends on that direction. Reading it backwards inverts the
meaning of the learning path, so it's stated once here and referenced from the code.

---

## Architecture

A modular monolith with a single dependency direction.

```mermaid
flowchart TD
    subgraph HTTP
        C["controller/<br/>HTTP mapping only, no logic"]
    end
    subgraph Domain
        S["service/<br/>all business logic"]
    end
    subgraph Data
        R["repository/<br/>CognoDbRepository + CypherQueries"]
    end
    subgraph External
        DB[("CognoDB<br/>openCypher / Bolt")]
        AI["Chat model<br/>OpenAI-compatible"]
    end

    C --> S
    S --> R
    S -.-> AI
    R --> DB

    style C fill:#2b6cb0,color:#fff
    style S fill:#276749,color:#fff
    style R fill:#975a16,color:#fff
    style DB fill:#2d3748,color:#fff
```

```
src/main/java/com/devgraph/
├── config/          CognoDbConfig, SecurityConfig, AiConfig, OpenApiConfig
├── controller/      Auth, User, JobRole, Skill, Graph, Ai, Health
├── service/         Auth, User, JobRole, Skill, Graph, Ai
├── repository/      CognoDbRepository + CypherQueries  ← all Cypher lives here
├── security/        JwtService, JwtAuthenticationFilter, AuthenticatedUser
├── dto/             auth/ user/ role/ skill/ graph/ ai/  ← the wire contract
├── model/           domain records mapped from graph nodes
├── mapper/          NodeMapper (driver → domain), DtoMapper (domain → DTO)
├── exception/       GlobalExceptionHandler + typed exceptions
├── bootstrap/       GraphSchemaInitializer, SeedDataRunner, CypherScriptParser
└── DevGraphApplication
```

### Request lifecycle

Every authenticated request follows the same path:

```mermaid
sequenceDiagram
    participant Client
    participant Filter as JwtAuthenticationFilter
    participant Sec as Spring Security
    participant Ctl as Controller
    participant Svc as Service
    participant Repo as CognoDbRepository
    participant DB as CognoDB

    Client->>Filter: Authorization: Bearer <token>
    Filter->>Filter: verify signature, issuer, expiry
    Filter->>Sec: set AuthenticatedUser(id, email)
    Sec->>Ctl: authorised, or 401 via entry point
    Ctl->>Svc: delegate with principal.id()
    Svc->>Repo: parameterised query
    Repo->>DB: Cypher over Bolt
    DB-->>Repo: nodes / paths
    Repo-->>Svc: domain records (no driver types)
    Svc-->>Ctl: DTO
    Ctl-->>Client: JSON
```

### Three boundaries that are enforced

| Rule | Why it matters |
|---|---|
| **Controllers hold no logic** | They read the principal, delegate, return a DTO. Business rules stay testable without HTTP. |
| **Driver types never escape the repository** | `Node`, `Path`, `Relationship` are converted by `NodeMapper`. No driver object is ever serialised to a client. |
| **All Cypher lives in `CypherQueries`** | One file to review for injection safety, query shape and portability. |

### Cypher safety

Every statement is **fully parameterised** — `$userId`, `$roleId`, `$skillId`, `$limit`. No
caller-supplied value is ever concatenated into a query string, which makes the queries
immune to Cypher injection and keeps them plan-cacheable.

Statements also stay within **portable openCypher**: no APOC, no vendor procedures, no `CALL`
subqueries, and timestamps are passed in as ISO-8601 strings rather than relying on
server-side temporal functions.

---

# Features in detail

## 1. Authentication

Two public endpoints; everything else requires a bearer token.

```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthService
    participant DB as CognoDB

    Note over C,DB: Registration
    C->>A: POST /api/auth/register {name, email, password}
    A->>A: validate, lowercase+trim email
    A->>DB: MATCH (u:User {email}) — already taken?
    DB-->>A: none
    A->>A: BCrypt.encode(password)
    A->>DB: CREATE (:User {id, name, email, passwordHash, createdAt})
    A-->>C: 201 {"message": "Registration successful"}

    Note over C,DB: Login
    C->>A: POST /api/auth/login {email, password}
    A->>DB: MATCH (u:User {email})
    DB-->>A: user + passwordHash
    A->>A: BCrypt.matches(password, hash)
    A->>A: sign HS256 JWT
    A-->>C: 200 {token, user}
```

### Validation rules

| Field | Constraint |
|---|---|
| `name` | not blank, 2–100 chars |
| `email` | not blank, valid address, ≤ 255 chars |
| `password` | not blank, 8–128 chars |

A validation failure returns **400** with a per-field map:

```json
{
  "error": "VALIDATION_FAILED",
  "message": "One or more fields are invalid.",
  "details": {
    "password": "Password must be between 8 and 128 characters.",
    "name": "Name must be between 2 and 100 characters.",
    "email": "Email must be a valid address."
  }
}
```

### The token

HS256, signed with `JWT_SECRET`. Decoded payload:

```json
{
  "iss": "devgraph-ai",
  "sub": "user-433409cc-8485-49cd-a2b9-ca395890ed36",
  "email": "rahul@example.com",
  "iat": 1787585791,
  "exp": 1787672191
}
```

Only the identifier, the email, the issuer and the expiry. **No password hash, no
authorities, no personal data** — a leaked token exposes as little as possible. The payload is
merely base64-encoded, never encrypted, so anything placed in a claim is readable by the
holder; a test asserts the hash never appears there.

### What is defended, and how

| Concern | Mitigation |
|---|---|
| Password at rest | BCrypt (strength 10). Plaintext never leaves `AuthService`, never logged |
| Weak signing key | `JwtService` **refuses to start** if `JWT_SECRET` is missing or < 256 bits |
| Duplicate accounts | Application check **plus** a uniqueness constraint on `(:User).email` |
| Account enumeration | Unknown email and wrong password return the identical message |
| Timing side-channel | The unknown-email branch still runs a BCrypt comparison against a dummy hash, so response time doesn't reveal which case occurred |
| Token tampering | Signature, issuer and expiry all verified; any failure ⇒ empty principal ⇒ 401 |

**Email casing is normalised.** `  RAHUL@Example.COM ` and `rahul@example.com` are the same
account — the email is trimmed and lowercased before both the uniqueness check and the login
lookup, so casing cannot be used to register a duplicate.

---

## 2. Profile and skills

Everything a signed-in user can do to their own node. There is deliberately **no
`/api/users/{id}` route** — every path is `/me` and the actor comes from the token, so one
user can never address another's node.

```mermaid
flowchart LR
    U[("User<br/>Rahul")] -->|HAS_SKILL| J["Java"]
    U -->|HAS_SKILL| S["SQL"]
    U -->|HAS_SKILL| G["Git"]
    U -->|TARGETS| R["Java Backend Developer"]

    style U fill:#2b6cb0,color:#fff
    style R fill:#276749,color:#fff
```

### `GET /api/users/me`

The user, their target role and every skill they hold — **one traversal, one round trip**.
`OPTIONAL MATCH` keeps the row present for a brand-new user who has neither yet.

```json
{
  "id": "user-433409cc-8485-49cd-a2b9-ca395890ed36",
  "name": "Rahul Kewat",
  "email": "rahul@example.com",
  "targetRole": {
    "id": "role-java-backend",
    "name": "Java Backend Developer",
    "description": "Backend developer specializing in Java and Spring, building and operating HTTP and event-driven services."
  },
  "skills": [
    { "id": "skill-java", "name": "Java", "category": "Language", "description": "..." },
    { "id": "skill-sql",  "name": "SQL",  "category": "Data",     "description": "..." },
    { "id": "skill-git",  "name": "Git",  "category": "Tooling",  "description": "..." }
  ]
}
```

> `targetRole` is **`null`** until the user picks one. `skills` is `[]`, never null.

### Managing skills

| Operation | Endpoint | Semantics |
|---|---|---|
| Add | `POST /api/users/me/skills/{skillId}` | `MERGE` — **idempotent**. Adding twice leaves one edge, returns `200` both times |
| Remove | `DELETE /api/users/me/skills/{skillId}` | `204` with an empty body. `404` if the edge wasn't there |
| Set target | `PUT /api/users/me/target-role/{roleId}` | Replaces any previous `TARGETS`. A user always has **exactly one** |

The `Skill` nodes are shared reference data — removing a skill deletes only the `HAS_SKILL`
edge, never the node.

**Setting a target role** deletes the old edge and creates the new one in a single statement,
with an intermediate `WITH` forcing the delete to complete first:

```cypher
MATCH (u:User {id: $userId})
MATCH (role:JobRole {id: $roleId})
OPTIONAL MATCH (u)-[existing:TARGETS]->(:JobRole)
DELETE existing
WITH u, role
MERGE (u)-[:TARGETS]->(role)
RETURN role AS role
```

An integration test counts the `TARGETS` edges afterwards to prove the old one is really gone
rather than accumulating.

### Precise 404s without a cost on the happy path

A write that matches nothing means one of the two nodes is absent. Rather than pay for an
existence check on every request, the repository returns a boolean and the service only
investigates **on the error path**:

```
addSkillToUser → false
                   ├─ skill missing? → 404 "Skill 'skill-nope' was not found."
                   └─ user missing?  → 404 "User '...' was not found."
```

---

## 3. Job roles

The career targets a user can aim at.

| Endpoint | Returns |
|---|---|
| `GET /api/roles` | All roles, ordered by name |
| `GET /api/roles/{roleId}` | One role **plus** its required skills **plus** the companies hiring for it |

The detail endpoint resolves two hops in opposite directions —
`(role)-[:REQUIRES]->(Skill)` forwards and `(Company)-[:HIRES_FOR]->(role)` backwards:

```json
{
  "id": "role-java-backend",
  "name": "Java Backend Developer",
  "description": "Backend developer specializing in Java and Spring, ...",
  "requiredSkills": [
    { "id": "skill-microservices", "name": "Microservices", "category": "Architecture", "description": "..." },
    { "id": "skill-rest-apis",     "name": "REST APIs",     "category": "Architecture", "description": "..." }
  ],
  "hiringCompanies": ["DataCore Analytics", "Northwind Systems"]
}
```

The four seeded roles — **Java Backend Developer**, **Full Stack Developer**, **Data
Engineer**, **DevOps Engineer** — deliberately share skills (`Git`, `SQL`, `Docker`), because
overlapping requirements are what make the graph interesting rather than four disjoint lists.

---

## 4. Skill graph

### `GET /api/skills/{skillId}` — a skill's whole neighbourhood

One call returns four different relationship directions around a skill:

```mermaid
flowchart LR
    J["Java"] -->|PREREQUISITE_OF| SB["Spring Boot"]
    SB -->|PREREQUISITE_OF| RA["REST APIs"]
    SB -->|USES| T1["Technology: Spring Boot"]
    SB -->|USES| T2["Technology: Java"]
    R1["Resource: Spring Boot Docs"] -->|TEACHES| SB
    R2["Resource: Building a RESTful Web Service"] -->|TEACHES| SB

    style SB fill:#2b6cb0,color:#fff
    style J fill:#4a5568,color:#fff
    style RA fill:#4a5568,color:#fff
```

```json
{
  "id": "skill-spring-boot",
  "name": "Spring Boot",
  "category": "Framework",
  "description": "Opinionated Spring framework for building production Java services.",
  "prerequisites": [{ "id": "skill-java", "name": "Java", "...": "..." }],
  "unlocks":       [{ "id": "skill-rest-apis", "name": "REST APIs", "...": "..." }],
  "technologies":  [{ "id": "tech-java", "name": "Java", "..." : "..." },
                    { "id": "tech-spring-boot", "name": "Spring Boot", "...": "..." }],
  "resources":     [{ "id": "res-spring-rest-guide",
                      "title": "Building a RESTful Web Service",
                      "url": "https://spring.io/guides/gs/rest-service/",
                      "type": "GUIDE" }]
}
```

`prerequisites` and `unlocks` are the **same relationship read in opposite directions** —
which is exactly the kind of thing a graph makes trivial and a join table makes tedious.

Two narrower endpoints exist for when that's all you need:
`GET /api/skills/{skillId}/technologies` and `GET /api/skills/{skillId}/resources`.

All 22 seeded resources are **official documentation or first-party guides** with real URLs —
`docs.oracle.com`, `spring.io`, `kafka.apache.org`, `kubernetes.io`, `react.dev`,
`developer.mozilla.org`. An integration test asserts every one starts with `https://`.

---

## 5. Skill-gap analysis

**`GET /api/users/me/skill-gap`** — the flagship feature.

```mermaid
flowchart TD
    A["MATCH the user"] --> B["OPTIONAL MATCH their TARGETS role"]
    B --> C["OPTIONAL MATCH their HAS_SKILL edges"]
    C --> D["collect held skills"]
    D --> E["OPTIONAL MATCH role's REQUIRES edges"]
    E --> F["list comprehension:<br/>required MINUS held"]
    F --> G["topological sort<br/>by PREREQUISITE_OF"]
    G --> H["ordered gap"]

    style F fill:#975a16,color:#fff
    style G fill:#276749,color:#fff
    style H fill:#2b6cb0,color:#fff
```

Steps 1–6 happen **inside CognoDB** in a single query. Only step 7 is application code.

### Worked example

Rahul holds `Java`, `SQL`, `Git` and targets Java Backend Developer, which requires nine
skills:

```
requires:  Java  SQL  Git  Spring Boot  REST APIs  Microservices  PostgreSQL  Kafka  Docker
holds:     Java  SQL  Git
           ────  ───  ───
gap:                       Spring Boot  REST APIs  Microservices  PostgreSQL  Kafka  Docker
```

A raw set difference gives those six in arbitrary order — not actionable. Applying the
prerequisite edges:

```mermaid
flowchart LR
    PG["1 · PostgreSQL"]
    SB["2 · Spring Boot"] --> RA["3 · REST APIs"]
    RA --> MS["4 · Microservices"]
    MS --> DK["5 · Docker"]
    MS --> KF["6 · Kafka"]

    style PG fill:#276749,color:#fff
    style SB fill:#276749,color:#fff
```

```json
{
  "targetRole": "Java Backend Developer",
  "currentSkills": ["Java", "SQL", "Git"],
  "missingSkills": ["PostgreSQL", "Spring Boot", "REST APIs",
                    "Microservices", "Docker", "Kafka"]
}
```

`PostgreSQL` and `Spring Boot` come first because both of *their* prerequisites (`SQL`,
`Java`) are already held — they are learnable **today**. Ties break alphabetically.

> Note the response returns skill **names**, not ids — matching the specified contract. If you
> need ids, resolve them against `GET /api/skills`.

### The ordering algorithm

`SkillService#orderByPrerequisites` is a Kahn topological sort over the sub-graph induced by
the missing skills. Three deliberate properties:

| Property | Reason |
|---|---|
| Edges to skills **outside** the set are ignored | A prerequisite the user already holds must not delay anything |
| Ties break **alphabetically** | The output is deterministic, so it's testable and stable across calls |
| Skills caught in a **cycle** are appended, not dropped | Bad data degrades the ordering; it never loses a recommendation |

### Edge cases

| Situation | Response |
|---|---|
| No target role set | `200`, `targetRole: null`, `missingSkills: []` |
| Every requirement held | `200`, `missingSkills: []` |
| User node missing | `404` |
| CognoDB unreachable | `503 DATABASE_UNAVAILABLE` |

---

## 6. Learning path

**`GET /api/skills/learning-path?from=skill-java&to=skill-microservices`**

The shortest `PREREQUISITE_OF` chain between any two skills, up to five hops. Ordering by
path length and taking the first row yields the *cheapest* route rather than an arbitrary one.

```mermaid
flowchart LR
    A["Java"] --> B["Spring Boot"] --> C["REST APIs"] --> D["Microservices"]
    style A fill:#276749,color:#fff
    style D fill:#2b6cb0,color:#fff
```

```json
{
  "fromSkillId": "skill-java",
  "toSkillId": "skill-microservices",
  "length": 3,
  "steps": [
    { "id": "skill-java",          "name": "Java",          "category": "Language",     "description": "..." },
    { "id": "skill-spring-boot",   "name": "Spring Boot",   "category": "Framework",    "description": "..." },
    { "id": "skill-rest-apis",     "name": "REST APIs",     "category": "Architecture", "description": "..." },
    { "id": "skill-microservices", "name": "Microservices", "category": "Architecture", "description": "..." }
  ]
}
```

`length` is the **hop count**, so four nodes ⇒ `3`.

### Three distinct outcomes

| Case | Status | Body |
|---|---|---|
| Path found | `200` | `steps` populated, `length ≥ 1` |
| Skills genuinely unconnected | `200` | `steps: []`, `length: 0` — **success, not an error** |
| Either skill id unknown | `404` | Error envelope naming the bad id |
| `from` == `to` | `400` | `BAD_REQUEST` |

That third row matters: both endpoints are validated **before** the traversal runs,
specifically so an unknown id can't masquerade as "these skills aren't related".

---

## 7. Graph explorer

Returns node/edge lists a visualisation library can consume directly. **No driver object is
ever serialised** — paths are flattened into flat DTOs keyed by application-level ids.

### `GET /api/graph/me` — the user's neighbourhood

Walks `HAS_SKILL`, `TARGETS`, `REQUIRES`, `PREREQUISITE_OF` and `USES` up to four hops,
undirected, then de-duplicates.

```json
{
  "nodes": [
    { "id": "user-433409cc-...", "label": "Rahul Kewat", "type": "User" },
    { "id": "skill-java",        "label": "Java",        "type": "Skill" },
    { "id": "role-java-backend", "label": "Java Backend Developer", "type": "JobRole" }
  ],
  "relationships": [
    { "source": "user-433409cc-...", "target": "skill-java",        "type": "HAS_SKILL" },
    { "source": "user-433409cc-...", "target": "role-java-backend", "type": "TARGETS" },
    { "source": "role-java-backend", "target": "skill-java",        "type": "REQUIRES" }
  ]
}
```

Four correctness properties, each with a test:

| Property | Why it's needed |
|---|---|
| **Nodes de-duplicated by `id`** | A node reachable by several paths must appear once. Identity is the business `id`, not the driver's internal element id, so the frontend gets stable keys |
| **Direction recovered per segment** | The pattern is matched *undirected*, so a segment's traversal order may differ from the stored relationship's. `HAS_SKILL` must still read `User → Skill` |
| **Dangling edges dropped** | A depth-capped traversal can return an edge pointing at a node that was never emitted — which makes a renderer throw |
| **Scoped to one user** | See below |

### The privacy guard

An undirected walk can leave the user, reach a **shared** `Skill`, and come back down
*another user's* `HAS_SKILL` edge:

```mermaid
flowchart LR
    Me[("me")] -->|HAS_SKILL| SQL["SQL"]
    Other[("someone else")] -->|HAS_SKILL| SQL
    Other -->|TARGETS| Role["DevOps Engineer"]

    style Me fill:#2b6cb0,color:#fff
    style Other fill:#c53030,color:#fff
    style Role fill:#c53030,color:#fff
```

Left alone, any authenticated user could enumerate the id, name, skills and target role of
everyone sharing a single skill with them. **This was found by testing with two accounts
against the live database, not by reading the code.** The fix prunes any path that passes
through a foreign `User` node:

```cypher
WHERE none(visited IN nodes(path)
           WHERE visited:User AND visited.id <> $userId)
```

`GraphService` applies the same rule again on the way out, so a future edit to the Cypher
can't silently reopen it. Regression tests sit at both layers.

### `GET /api/graph/roles/{roleId}/skill-tree`

The multi-hop skill tree for a role — lets a user explore a career path *before* committing
to it as their target. Returns the role as the root, one `REQUIRES` edge per required skill,
and the `PREREQUISITE_OF` chains hanging off them.

Both traversals are bounded: depth caps in the pattern plus a server-side `LIMIT`, so no
response is unbounded.

---

## 8. AI assistant

**`POST /api/ai/advice`** — retrieval-augmented career advice.

```mermaid
sequenceDiagram
    participant C as Client
    participant Ctl as AiController
    participant Svc as AiService
    participant DB as CognoDB
    participant LLM as Chat model

    C->>Ctl: {"question": "What should I learn next?"}
    Note over Ctl: userId comes from the JWT,<br/>never from the body
    Ctl->>Svc: getAdvice(principal.id(), request)
    Svc->>DB: fixed, parameterised queries
    DB-->>Svc: role, skills, gap, prerequisites,<br/>technologies, resources
    Svc->>Svc: render graph context as text
    Svc->>Svc: compute recommendedSkills + reasoning<br/>from the graph
    Svc->>LLM: system prompt + graph context + question
    LLM-->>Svc: prose answer
    Svc-->>C: {answer, recommendedSkills, reasoning}
```

### Two design decisions that define this feature

**1. The LLM never touches Cypher.** There is no text-to-Cypher agent. Retrieval is a fixed
set of reviewed, parameterised queries keyed on the caller's own user id, so no prompt can
widen the data the assistant is able to read. That rules out the entire class of
prompt-injection-into-query problems an autonomous agent would introduce.

**2. Only the prose is generated.** `recommendedSkills` and `reasoning` are computed from the
graph — the topological sort from feature 5, plus justifications built from real
`PREREQUISITE_OF` edges. Even if the model hallucinates in its prose, the **structured part of
the response cannot contain a skill or prerequisite the graph does not hold.**

### What gets retrieved

| Context | Source |
|---|---|
| Target role + description | `(User)-[:TARGETS]->(JobRole)` |
| Current skills | `(User)-[:HAS_SKILL]->(Skill)` |
| Required skills | `(JobRole)-[:REQUIRES]->(Skill)` |
| Missing skills | the in-database set difference |
| Prerequisite edges | multi-hop `PREREQUISITE_OF` around the role's requirements |
| Technologies | `(Skill)-[:USES]->(Technology)` for the gaps |
| Resources | `(Resource)-[:TEACHES]->(Skill)` for the gaps |

Rendered as a plain-text block where **every line corresponds to nodes and edges an actual
query returned** — which is what makes the model's factual claims auditable against the
database:

```
Target role:
Java Backend Developer

Current skills:
Java
SQL
Git

Missing skills:
Spring Boot
REST APIs
Microservices
Kafka
Docker

Prerequisite relationships:
Java -> Spring Boot
Spring Boot -> REST APIs
REST APIs -> Microservices
Microservices -> Kafka

Relevant technologies:
Spring Boot uses Spring Boot
Kafka uses Kafka

Relevant learning resources:
Spring Boot: Spring Boot Project Documentation (https://spring.io/projects/spring-boot)
```

### The system prompt

> You are DevGraph AI, a developer career assistant.
>
> Use ONLY the provided graph context when making factual claims about the user's skills,
> target role, prerequisites, technologies and learning path.
>
> Do not invent skills or relationships that are not present in the context.
>
> Explain recommendations clearly.
>
> When recommending a learning order, respect prerequisite relationships.

### Response

```json
{
  "answer": "Based on your target role as a Java Backend Developer and your current knowledge of Java and SQL, here is the recommended learning order...",
  "recommendedSkills": ["PostgreSQL", "Spring Boot", "REST APIs", "Microservices", "Docker"],
  "reasoning": [
    "PostgreSQL builds directly on SQL, which you already have.",
    "Spring Boot builds directly on Java, which you already have.",
    "Spring Boot is a prerequisite of REST APIs, so learn it in that order.",
    "REST APIs is a prerequisite of Microservices, so learn it in that order.",
    "Microservices is a prerequisite of Docker, so learn it in that order."
  ]
}
```

### Does the grounding actually work?

Tested against the live database and a real model. Asked whether to learn **Rust** and
**Elixir**, and whether **COBOL** is a prerequisite of Kafka — none of which exist in the
graph:

> "No, you do not need to learn Rust or Elixir for the Java Backend Developer role. Neither
> language is required by your target role or present in your skill graph. [...] No, COBOL is
> not a prerequisite for Kafka. Based on your graph context, the prerequisite for **Kafka** is
> **Microservices**."

It refused all three and cited the actual graph edges.

### Provider-agnostic

Spring AI's OpenAI client speaks the OpenAI chat-completions protocol, which several providers
implement. Base URL, path and model are all configuration, so the assistant runs against
**OpenAI**, **Google Gemini** or any compatible gateway with no code change. The resolved
endpoint and model are logged at startup (never the key).

### Graceful degradation

With no API key configured, no `ChatClient` bean is created and the endpoint **still works** —
returning a deterministic answer computed from the graph and clearly labelled as such:

> "To reach Java Backend Developer, the graph shows 6 missing skill(s). Respecting the
> prerequisite edges, learn them in this order: PostgreSQL, then Spring Boot, then REST APIs...
> (The AI assistant is not configured, so this answer is derived directly from the graph
> rather than from a language model.)"

The graph features are the substance of this project; they don't become unusable because an
optional dependency is absent.

### Input limits

`question` is `@NotBlank` and `@Size(max = 1000)`. Context lists are capped
(≤ 12 items per section, ≤ 5 recommendations) to keep prompt size and cost bounded.

---

## 9. Seeding and schema

### Seed data

`src/main/resources/seed.cypher` — 4 roles, 21 skills, 15 technologies, 22 resources,
4 companies, 4 projects, and the relationships between them.

```mermaid
flowchart LR
    A["SEED_DATA_ENABLED=true"] --> B["read seed.cypher"]
    B --> C["CypherScriptParser<br/>split on statement boundaries"]
    C --> D["one transaction per statement"]
    D --> E["70 nodes, 120 relationships"]

    style A fill:#975a16,color:#fff
    style E fill:#276749,color:#fff
```

Three safety properties:

| Property | How |
|---|---|
| **Opt-in** | The bean doesn't exist unless `SEED_DATA_ENABLED=true`. The default path costs nothing and can't write by accident |
| **Idempotent** | Every statement is a `MERGE`. Re-running converges on the same graph instead of duplicating it |
| **Non-destructive** | Nothing is deleted. Users registered via the API and their `HAS_SKILL` / `TARGETS` edges are untouched |

A test parses the real shipped `seed.cypher` and asserts every statement contains `MERGE` and
none contains `DELETE`, `DETACH` or `REMOVE` — so those properties can't silently regress.

Each statement runs in its **own transaction**, so a later failure can't roll back reference
data that already loaded correctly. A seeding failure is logged and swallowed rather than
preventing a healthy application from starting.

### Schema constraints

`GraphSchemaInitializer` creates uniqueness constraints on every business id plus
`(:User).email` on startup. This is a **correctness** control, not just an index: the email
check in `AuthService` and the subsequent write are two round trips, so two simultaneous
registrations could both pass it. The constraint closes that window at the database level.

Verified against a live CognoDB instance: all 8 constraints apply cleanly. Because constraint
DDL is the most divergent part of openCypher across implementations, each is attempted
independently and a rejection is logged rather than propagated.

One `verifyConnectivity()` probe runs first. Without it, an unreachable database would make
every statement exhaust the driver's retry budget in turn — turning a missing database into a
multi-minute startup hang.

---

## 10. Health probes

Two endpoints, split deliberately:

| Endpoint | Touches CognoDB? | Use as |
|---|---|---|
| `GET /api/health` | **No** | Liveness probe |
| `GET /api/health/db` | Yes | Readiness probe |

```json
// GET /api/health          → 200
{ "status": "UP" }

// GET /api/health/db       → 200 when reachable, 503 when not
{ "status": "UP", "graphDatabase": "REACHABLE", "aiAssistant": "CONFIGURED" }
```

Liveness never queries the database, so a CognoDB blip can't make an orchestrator kill an
otherwise healthy container. Neither response contains a URI, username or any configuration
detail — only booleans and enums.

---

## Getting started

### Prerequisites

- Java 17+
- A CognoDB Cloud instance (Bolt URI, username, password)
- An OpenAI-compatible API key — **optional**

### 1. Configure

Credentials come from the environment. Nothing is committed and no credential has a working
default.

```bash
cp .env.example .env       # then fill in real values
```

| Variable | Required | Purpose |
|---|---|---|
| `COGNODB_URI` | ✅ | `bolt+s://<instance-id>.databases.cognodb.com` |
| `COGNODB_USERNAME` | ✅ | CognoDB user |
| `COGNODB_PASSWORD` | ✅ | CognoDB password |
| `COGNODB_DATABASE` | | Blank uses the instance default |
| `JWT_SECRET` | ✅ | **≥ 32 chars.** `openssl rand -base64 48` |
| `JWT_EXPIRATION` | | Token lifetime in ms (default `86400000`) |
| `OPENAI_API_KEY` | | Omit to run without an LLM |
| `OPENAI_BASE_URL` | | Default `https://api.openai.com` |
| `OPENAI_COMPLETIONS_PATH` | | Default `/v1/chat/completions` |
| `OPENAI_MODEL` | | Default `gpt-4o-mini` |
| `FRONTEND_URL` | | Comma-separated CORS origins (default `http://localhost:5173`) |
| `SEED_DATA_ENABLED` | | `true` for one run to load reference data (default `false`) |
| `SCHEMA_INIT_ENABLED` | | Best-effort uniqueness constraints (default `true`) |
| `PORT` | | Default `8080` |

`JWT_SECRET` is validated at startup — too short and the application refuses to boot rather
than issuing weakly signed tokens.

For local development you can instead drop a git-ignored `config/application-local.yml`
(see `config/application-local.yml.example`); Spring Boot picks it up automatically.
Precedence, highest first: **env vars → `config/application-local.yml` → packaged defaults.**

### 2. Load the seed data (once)

```bash
SEED_DATA_ENABLED=true ./mvnw spring-boot:run
```

Watch for:

```
Graph constraints verified (8 in place).
Seeding complete: 12 statements, 70 nodes created, 120 relationships created,
                  249 properties set. Existing data was preserved (MERGE only).
```

Then stop, set `SEED_DATA_ENABLED=false`, and restart.

### 3. Run

```bash
./mvnw spring-boot:run
```

- Health → <http://localhost:8080/api/health>
- Swagger UI → <http://localhost:8080/swagger-ui.html>

### Using Gemini instead of OpenAI

Gemini has a free tier and implements the OpenAI protocol. Get a key from
[aistudio.google.com/apikey](https://aistudio.google.com/apikey):

```bash
OPENAI_API_KEY=<your-gemini-api-key>
OPENAI_BASE_URL=https://generativelanguage.googleapis.com
OPENAI_COMPLETIONS_PATH=/v1beta/openai/chat/completions
OPENAI_MODEL=gemini-3.6-flash
```

---

## API reference

Public: `POST /api/auth/register`, `POST /api/auth/login`, `GET /api/health*`.
Everything else needs `Authorization: Bearer <token>`.

> **Building the frontend?** [`FRONTEND_INTEGRATION.md`](FRONTEND_INTEGRATION.md) is the full
> contract — every request and response body captured from the running API, plus the
> integration gotchas (skill-gap returns names not ids, `204` with an empty body, nullable
> `targetRole`, empty-path-is-a-success). [`FRONTEND_PROMPT.md`](FRONTEND_PROMPT.md) is a
> paste-ready brief for an AI coding agent or a new developer.

| Method | Path | Feature |
|---|---|---|
| `POST` | `/api/auth/register` | [1](#1-authentication) |
| `POST` | `/api/auth/login` | [1](#1-authentication) |
| `GET` | `/api/users/me` | [2](#2-profile-and-skills) |
| `POST` | `/api/users/me/skills/{skillId}` | [2](#2-profile-and-skills) |
| `DELETE` | `/api/users/me/skills/{skillId}` | [2](#2-profile-and-skills) |
| `PUT` | `/api/users/me/target-role/{roleId}` | [2](#2-profile-and-skills) |
| `GET` | `/api/users/me/skill-gap` | [5](#5-skill-gap-analysis) |
| `GET` | `/api/roles` | [3](#3-job-roles) |
| `GET` | `/api/roles/{roleId}` | [3](#3-job-roles) |
| `GET` | `/api/skills` | [4](#4-skill-graph) |
| `GET` | `/api/skills/{skillId}` | [4](#4-skill-graph) |
| `GET` | `/api/skills/{skillId}/technologies` | [4](#4-skill-graph) |
| `GET` | `/api/skills/{skillId}/resources` | [4](#4-skill-graph) |
| `GET` | `/api/skills/learning-path?from=&to=` | [6](#6-learning-path) |
| `GET` | `/api/graph/me` | [7](#7-graph-explorer) |
| `GET` | `/api/graph/roles/{roleId}/skill-tree` | [7](#7-graph-explorer) |
| `POST` | `/api/ai/advice` | [8](#8-ai-assistant) |
| `GET` | `/api/health` | [10](#10-health-probes) |
| `GET` | `/api/health/db` | [10](#10-health-probes) |

### End-to-end walkthrough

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
curl -X PUT localhost:8080/api/users/me/target-role/role-java-backend \
  -H "Authorization: Bearer $TOKEN"
for s in skill-java skill-sql skill-git; do
  curl -X POST localhost:8080/api/users/me/skills/$s -H "Authorization: Bearer $TOKEN"
done

# 4. What's missing, in learning order
curl localhost:8080/api/users/me/skill-gap -H "Authorization: Bearer $TOKEN"

# 5. The shortest route between two skills
curl "localhost:8080/api/skills/learning-path?from=skill-java&to=skill-microservices" \
  -H "Authorization: Bearer $TOKEN"

# 6. The graph, ready to render
curl localhost:8080/api/graph/me -H "Authorization: Bearer $TOKEN"

# 7. Ask the assistant
curl -X POST localhost:8080/api/ai/advice \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"question":"I know Java and SQL. What should I learn next?"}'
```

---

## Error handling

Every failure uses one envelope with a stable machine-readable code:

```json
{
  "error": "DATABASE_UNAVAILABLE",
  "message": "The graph database is temporarily unavailable.",
  "timestamp": "2026-08-24T12:23:19.919Z"
}
```

| Status | `error` | When |
|---|---|---|
| `400` | `VALIDATION_FAILED` | Bean-validation failure; adds a per-field `details` map |
| `400` | `MALFORMED_REQUEST` / `BAD_REQUEST` | Unparseable body, or a semantically invalid request |
| `401` | `UNAUTHORIZED` | Missing, expired, tampered or wrongly-signed token |
| `403` | `FORBIDDEN` | Authenticated but not permitted |
| `404` | `NOT_FOUND` | No such node |
| `409` | `CONFLICT` | Email already registered |
| `500` | `INTERNAL_ERROR` | Unexpected fault |
| `503` | `DATABASE_UNAVAILABLE` | CognoDB unreachable |
| `503` | `AI_UNAVAILABLE` | Chat model call failed |

### The 500-vs-503 distinction

```mermaid
flowchart TD
    A["Driver exception"] --> B{"What kind?"}
    B -->|"ServiceUnavailable, SessionExpired,<br/>Discovery, Transient, Authentication"| C["503 DATABASE_UNAVAILABLE<br/><i>come back later</i>"]
    B -->|"ClientException, DatabaseException<br/>(malformed statement)"| D["500 INTERNAL_ERROR<br/><i>this is our bug</i>"]

    style C fill:#975a16,color:#fff
    style D fill:#c53030,color:#fff
```

Collapsing both into "database problem" would hide our own defects behind an outage message.
Either way the client sees a generic message — connection strings, credentials, Cypher text
and stack traces never leave the server. Full technical detail goes to the log.

---

## Security

| Control | Detail |
|---|---|
| **Password hashing** | BCrypt strength 10; plaintext never leaves `AuthService` and is never logged |
| **Stateless JWT** | HS256; only id, email, issuer, expiry. Secret required from env, ≥ 256 bits, validated at startup |
| **Deny by default** | `anyRequest().authenticated()` — covers every route added later |
| **CSRF disabled** | Safe *because* auth travels in a header, not an ambient cookie, so a cross-site form post can't authenticate itself |
| **Explicit CORS** | Origins from `FRONTEND_URL`; `*` is filtered out and never honoured, which is what makes `allowCredentials(true)` safe |
| **No user-addressable ids** | Every mutating route is `/api/users/me/...`; there is no `/api/users/{id}` to tamper with |
| **Graph explorer scoped** | Paths through a foreign `User` node are pruned in Cypher *and* filtered in the service — see [feature 7](#the-privacy-guard) |
| **No account enumeration** | Unknown email and wrong password give the same message, and the same response time |
| **No default credentials** | Spring Boot's in-memory user auto-configuration is explicitly excluded, so no generated password is created or printed |
| **No Cypher injection** | Every statement fully parameterised; the LLM cannot emit or influence a query |

---

## Testing

```bash
./mvnw test      # 61 unit tests
./mvnw verify    # + 37 integration tests against a real openCypher engine
```

```mermaid
flowchart LR
    A["61 unit tests<br/>Mockito, no I/O"] --> C["mvn test<br/>~10s"]
    B["37 integration tests<br/>embedded openCypher over Bolt"] --> D["mvn verify<br/>~60s"]
    C --> D

    style A fill:#2b6cb0,color:#fff
    style B fill:#276749,color:#fff
```

**Unit tests** cover `AuthService`, `JwtService`, `SkillService`, `GraphService` and
`AiService`: registration, duplicate email, login success and failure, token generation and
every rejection path, skill-gap calculation, prerequisite ordering including cycles, the graph
projection and privacy filter, and AI context assembly. `AuthServiceTest` uses a real
`BCryptPasswordEncoder` rather than a mock, so hashing is genuinely exercised.

**`CognoDbRepositoryIT`** executes *every* statement in `CypherQueries` against an embedded
openCypher server over Bolt, with the same official driver used in production. It loads the
real `seed.cypher` through the real parser, so the shipped data and the client-side statement
splitting are verified too.

That integration test exists because mock-based tests cannot catch the failures that matter
most here: a typo in a query, a list comprehension that doesn't mean what it reads like, a
path-flattening bug. Graph queries are the substance of this project, so they're executed in
CI rather than only asserted against stubs.

> **Caveat, stated plainly:** the integration test runs an embedded Neo4j instance, not
> CognoDB. It proves the queries are valid openCypher and that the mapping code agrees with
> what they return. It cannot prove CognoDB behaves identically.
>
> That caveat is not theoretical — it caught something real. See *Named paths never mix fixed
> and variable-length segments* under [Design decisions](#design-decisions).

### Verified against a live instance

Beyond the automated suite, the full flow was run end to end against a real CognoDB Cloud
instance and a real chat model:

- ✅ connection over `bolt+s://`, all 8 uniqueness constraints applied
- ✅ seeding loaded 70 nodes / 120 relationships; re-running created nothing new
- ✅ register → login → target role → skills → skill-gap → learning path → graph explorer → AI advice
- ✅ the skill gap matched the documented output exactly
- ✅ `409` duplicate email, `401` bad password, `404` unknown ids, `400` invalid path request, `503` with no internal detail when the DB is down
- ✅ CORS accepted `localhost:5173` and rejected other origins with `403`
- ✅ the assistant refused to invent Rust, Elixir and a COBOL→Kafka prerequisite
- ⚠️ **two real bugs found this way** — see [Design decisions](#design-decisions)

---

## Docker & deployment

```bash
docker build -t devgraph-ai .

docker run --rm -p 8080:8080 \
  -e COGNODB_URI="bolt+s://<instance-id>.databases.cognodb.com" \
  -e COGNODB_USERNAME="cognodb" \
  -e COGNODB_PASSWORD="..." \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e OPENAI_API_KEY="..." \
  -e FRONTEND_URL="https://your-frontend.example.com" \
  -e SPRING_PROFILES_ACTIVE="prod" \
  devgraph-ai
```

Multi-stage build: a JDK image compiles the jar, an Alpine JRE image runs it as a **non-root
user**. Dependencies resolve in their own layer so a source-only change doesn't re-download
everything.

CognoDB is a managed service and is deliberately **not** containerised — the application
dials out to it over Bolt.

**The artifact contains no credentials.** The packaged `application.yml` holds only `${...}`
placeholders, and `config/` is both git-ignored and excluded from the build context. Env vars
outrank everything, so the same image runs in every environment.

Point **liveness** at `/api/health` and **readiness** at `/api/health/db`.

---

## Design decisions

The non-obvious calls, and why.

### Records instead of Lombok

Domain types and DTOs are all immutable value carriers — exactly what Java 17 records are for.
That made the Lombok dependency and its annotation-processor configuration dead weight, so it
was dropped.

### Named paths never mix fixed and variable-length segments

**Found by testing against a live CognoDB instance.** The natural way to express the role
skill tree is a single path across both hops:

```cypher
MATCH path = (r:JobRole)-[:REQUIRES]->(s:Skill)-[:PREREQUISITE_OF*1..3]->(p:Skill)
```

Neo4j returns the whole path. **CognoDB returns only the variable-length portion** — the
`REQUIRES` hop and the `JobRole` node are silently dropped, so
`/api/graph/roles/{roleId}/skill-tree` came back as a rootless forest of skills. Isolating it
confirmed the cause: fixed-only patterns are fine, variable-only patterns are fine, only the
mixed form truncates.

The fix binds the path to the variable-length segment alone and returns the fixed hop as plain
node columns, reassembling the edge in the mapper:

```cypher
MATCH (role:JobRole {id: $roleId})-[:REQUIRES]->(required:Skill)
OPTIONAL MATCH path = (required)-[:PREREQUISITE_OF*1..3]->(:Skill)
RETURN role, required, path
```

That behaves identically on both engines, and the rule is applied throughout `CypherQueries`.
Worth noting *how* this was caught: the integration test asserted only that *some* `REQUIRES`
edge existed, which passed on Neo4j while the live endpoint was broken. The test now asserts
the role is present as the root and that there's exactly one `REQUIRES` edge per required
skill.

### An undirected traversal needed an explicit privacy guard

Also found against the live instance, with two accounts sharing one skill. Details in
[feature 7](#the-privacy-guard). Both regression tests were written from the observed failure,
not from the fix.

### Skill gap ordered, not just listed

A depth-bounded traversal returns the same skill via several paths and in no useful order.
The Kahn sort in `SkillService#orderByPrerequisites` is what turns a set of gaps into a study
plan. Details in [feature 5](#the-ordering-algorithm).

### Query C's direction

`PREREQUISITE_OF` points in learning order, so
`(JobRole)-[:REQUIRES]->(Skill)-[:PREREQUISITE_OF*1..3]->(Skill)` walks *forward* and yields
the downstream skill tree reachable from a role. The opposite question — *"what must come
before the skills this role requires?"* — is a separate query that feeds the learning-order
sort. Both are useful; they are not the same traversal.

### Health split in two

`/api/health` is pure liveness and never touches the database, so a database blip can't make
an orchestrator kill a healthy container. `/api/health/db` is the readiness probe.

### Startup does not verify connectivity

The driver connects lazily on purpose: the application boots and serves `/api/health` even
while CognoDB is briefly unreachable. `GraphSchemaInitializer` probes once and skips itself if
that fails — without that single probe, an unreachable database would make each constraint
statement exhaust the retry budget in turn, turning a missing database into a multi-minute
startup hang.

### `swagger-annotations-jakarta` is pinned

Spring AI transitively brings 2.2.25 while springdoc ships swagger-core 2.2.30. Maven's
nearest-definition rule put the older annotations JAR on the classpath, and `/v3/api-docs`
failed at runtime with `NoSuchMethodError: Parameter.validationGroups()`. The pin in
`dependencyManagement` aligns them; the comment there explains why so nobody "cleans it up".

### `OPENAI_API_KEY` has a placeholder default

Spring AI's OpenAI auto-configuration asserts the key is non-blank, so an empty value fails
the entire application context — not just the AI feature. The property therefore defaults to a
sentinel, and `AiConfig` treats that sentinel as "not configured" when deciding whether to
create the `ChatClient`.

---

## Known limitations

Honest scope notes for a two-day build.

- **Email uniqueness relies on a database constraint.** The check in `AuthService` and the
  write are two round trips, so it's racy on its own. `GraphSchemaInitializer` closes the
  window with a uniqueness constraint — verified applying cleanly on CognoDB. Constraint DDL
  is still the most divergent part of openCypher, so the initializer degrades to a warning
  rather than failing startup if an instance rejects it. Check the startup log.
- **No refresh tokens.** A single access token with a configurable lifetime. Adding refresh
  and revocation would mean persisting token state.
- **No pagination.** The skill and role catalogues are small reference data. Graph traversals
  *are* bounded — depth caps plus server-side `LIMIT` — so no response is unbounded.
- **No rate limiting**, including on `/api/ai/advice`, which costs money per call. In a real
  deployment that endpoint would sit behind a per-user quota.
- **Swagger UI is publicly reachable** for ease of review. It would be disabled or moved
  behind an internal route in production.
- **AI answers are not cached.** Identical questions re-query the graph and re-call the model.
- **The `Redis` skill is reachable but not required by any role.** Deliberate: it demonstrates
  that the skill graph is larger than any single role's requirements.

---

## Project layout

```
.
├── Dockerfile                     Multi-stage build, non-root runtime
├── pom.xml                        Maven build
├── mvnw / mvnw.cmd                Maven wrapper — no local Maven needed
├── .env.example                   Placeholders only; never real secrets
├── config/                        Git-ignored local overrides (+ .example template)
├── FRONTEND_INTEGRATION.md        Full HTTP contract for the frontend
├── FRONTEND_PROMPT.md             Paste-ready brief for building the frontend
├── src/main/java/com/devgraph/    Application code (see Architecture)
├── src/main/resources/
│   ├── application.yml            All config via environment variables
│   └── seed.cypher                Idempotent MERGE-only reference data
└── src/test/java/com/devgraph/    Unit tests + CognoDbRepositoryIT
```

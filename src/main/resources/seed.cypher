// ===========================================================================
// DevGraph AI - reference graph data.
//
// Loaded by SeedDataRunner when SEED_DATA_ENABLED=true.
//
// Every statement uses MERGE, so running this file repeatedly converges on the
// same graph instead of duplicating it. Nothing here deletes data: User nodes and
// their HAS_SKILL / TARGETS edges created through the API are never touched.
//
// Conventions:
//   - MERGE matches on the stable business id only, then SET fills in the
//     remaining properties, so re-seeding also refreshes descriptions.
//   - PREREQUISITE_OF points in learning order: (Java)-[:PREREQUISITE_OF]->(Spring Boot)
//     reads as "Java comes before Spring Boot".
//   - Statements are separated by a semicolon at the end of a line, and no
//     property value contains a semicolon.
// ===========================================================================


// ----------------------------------------------------------------- Skills
UNWIND [
  {id: 'skill-java',          name: 'Java',              category: 'Language',     description: 'General-purpose object-oriented language and the JVM ecosystem.'},
  {id: 'skill-python',        name: 'Python',             category: 'Language',     description: 'Scripting and data-processing language widely used in data engineering.'},
  {id: 'skill-typescript',    name: 'TypeScript',         category: 'Language',     description: 'Statically typed superset of JavaScript used for large frontends.'},
  {id: 'skill-sql',           name: 'SQL',                category: 'Data',         description: 'Relational query language for reading and shaping tabular data.'},
  {id: 'skill-git',           name: 'Git',                category: 'Tooling',      description: 'Distributed version control and collaborative branching workflows.'},
  {id: 'skill-linux',         name: 'Linux',              category: 'Tooling',      description: 'Shell, filesystem, processes and permissions on Unix-like systems.'},
  {id: 'skill-html-css',      name: 'HTML and CSS',       category: 'Frontend',     description: 'Document structure, layout and styling for the web platform.'},
  {id: 'skill-spring-boot',   name: 'Spring Boot',        category: 'Framework',    description: 'Opinionated Spring framework for building production Java services.'},
  {id: 'skill-rest-apis',     name: 'REST APIs',          category: 'Architecture', description: 'Designing resource-oriented HTTP interfaces, status codes and versioning.'},
  {id: 'skill-microservices', name: 'Microservices',      category: 'Architecture', description: 'Decomposing a system into independently deployable services.'},
  {id: 'skill-postgresql',    name: 'PostgreSQL',         category: 'Database',     description: 'Relational database administration, indexing and query tuning.'},
  {id: 'skill-redis',         name: 'Redis',              category: 'Database',     description: 'In-memory data store used for caching and ephemeral state.'},
  {id: 'skill-kafka',         name: 'Kafka',              category: 'Messaging',    description: 'Distributed event streaming, topics, partitions and consumer groups.'},
  {id: 'skill-docker',        name: 'Docker',             category: 'DevOps',       description: 'Containerising applications and building reproducible images.'},
  {id: 'skill-kubernetes',    name: 'Kubernetes',         category: 'DevOps',       description: 'Orchestrating containers, deployments, services and scaling.'},
  {id: 'skill-terraform',     name: 'Terraform',          category: 'DevOps',       description: 'Declarative infrastructure as code across cloud providers.'},
  {id: 'skill-cicd',          name: 'CI/CD',              category: 'DevOps',       description: 'Automated build, test and deployment pipelines.'},
  {id: 'skill-aws',           name: 'AWS',                category: 'Cloud',        description: 'Core AWS compute, storage, networking and managed services.'},
  {id: 'skill-react',         name: 'React',              category: 'Frontend',     description: 'Component-based UI library with hooks and unidirectional data flow.'},
  {id: 'skill-apache-spark',  name: 'Apache Spark',       category: 'Data',         description: 'Distributed batch and streaming data processing engine.'},
  {id: 'skill-airflow',       name: 'Apache Airflow',     category: 'Data',         description: 'Authoring, scheduling and monitoring data pipelines as DAGs.'}
] AS row
MERGE (s:Skill {id: row.id})
SET s.name = row.name,
    s.category = row.category,
    s.description = row.description;


// ----------------------------------------------------------- Technologies
UNWIND [
  {id: 'tech-java',        name: 'Java',           description: 'The Java language, JDK and JVM runtime.'},
  {id: 'tech-spring-boot', name: 'Spring Boot',    description: 'Application framework for JVM services.'},
  {id: 'tech-kafka',       name: 'Kafka',          description: 'Apache Kafka event streaming platform.'},
  {id: 'tech-redis',       name: 'Redis',          description: 'In-memory key-value data store.'},
  {id: 'tech-docker',      name: 'Docker',         description: 'Container runtime and image tooling.'},
  {id: 'tech-kubernetes',  name: 'Kubernetes',     description: 'Container orchestration platform.'},
  {id: 'tech-aws',         name: 'AWS',            description: 'Amazon Web Services cloud platform.'},
  {id: 'tech-react',       name: 'React',          description: 'Declarative user interface library.'},
  {id: 'tech-postgresql',  name: 'PostgreSQL',     description: 'Open-source relational database.'},
  {id: 'tech-typescript',  name: 'TypeScript',     description: 'Typed JavaScript compiler and language.'},
  {id: 'tech-git',         name: 'Git',            description: 'Distributed version control system.'},
  {id: 'tech-python',      name: 'Python',         description: 'The Python interpreter and standard library.'},
  {id: 'tech-spark',       name: 'Apache Spark',   description: 'Cluster computing engine for large datasets.'},
  {id: 'tech-airflow',     name: 'Apache Airflow', description: 'Workflow orchestration platform.'},
  {id: 'tech-terraform',   name: 'Terraform',      description: 'Infrastructure-as-code provisioning tool.'}
] AS row
MERGE (t:Technology {id: row.id})
SET t.name = row.name,
    t.description = row.description;


// -------------------------------------------------------------- Job roles
UNWIND [
  {id: 'role-java-backend',  name: 'Java Backend Developer', description: 'Backend developer specializing in Java and Spring, building and operating HTTP and event-driven services.'},
  {id: 'role-full-stack',    name: 'Full Stack Developer',   description: 'Builds both the API and the user interface, from database schema through to browser.'},
  {id: 'role-data-engineer', name: 'Data Engineer',          description: 'Designs and operates batch and streaming pipelines that make data usable downstream.'},
  {id: 'role-devops',        name: 'DevOps Engineer',        description: 'Owns build, deployment and runtime infrastructure, with a focus on automation and reliability.'}
] AS row
MERGE (r:JobRole {id: row.id})
SET r.name = row.name,
    r.description = row.description;


// -------------------------------------------------------------- Companies
UNWIND [
  {id: 'company-northwind',  name: 'Northwind Systems'},
  {id: 'company-datacore',   name: 'DataCore Analytics'},
  {id: 'company-cloudspire', name: 'Cloudspire'},
  {id: 'company-brightloop', name: 'Brightloop Labs'}
] AS row
MERGE (c:Company {id: row.id})
SET c.name = row.name;


// --------------------------------------------------------------- Projects
UNWIND [
  {id: 'project-order-service',      name: 'Order Service',        description: 'Event-driven order processing service with an HTTP API and a Kafka consumer.'},
  {id: 'project-realtime-dashboard', name: 'Realtime Dashboard',   description: 'Single-page dashboard rendering live metrics from a cached backend.'},
  {id: 'project-etl-pipeline',       name: 'Customer ETL Pipeline', description: 'Scheduled pipeline that ingests, cleans and aggregates customer events.'},
  {id: 'project-platform-baseline',  name: 'Platform Baseline',    description: 'Reusable infrastructure and deployment baseline for containerised services.'}
] AS row
MERGE (p:Project {id: row.id})
SET p.name = row.name,
    p.description = row.description;


// -------------------------------------------------------------- Resources
// Official documentation and first-party guides only.
UNWIND [
  {id: 'res-java-docs',            title: 'Java SE 17 Documentation',            url: 'https://docs.oracle.com/en/java/javase/17/',                 type: 'DOCUMENTATION'},
  {id: 'res-spring-boot-home',     title: 'Spring Boot Project Documentation',   url: 'https://spring.io/projects/spring-boot',                     type: 'DOCUMENTATION'},
  {id: 'res-spring-rest-guide',    title: 'Building a RESTful Web Service',      url: 'https://spring.io/guides/gs/rest-service/',                  type: 'GUIDE'},
  {id: 'res-microservices-io',     title: 'Microservices Pattern Language',      url: 'https://microservices.io/patterns/microservices.html',        type: 'ARTICLE'},
  {id: 'res-kafka-intro',          title: 'Apache Kafka Introduction',           url: 'https://kafka.apache.org/intro',                             type: 'DOCUMENTATION'},
  {id: 'res-kafka-docs',           title: 'Apache Kafka Documentation',          url: 'https://kafka.apache.org/documentation/',                    type: 'DOCUMENTATION'},
  {id: 'res-docker-getting-started', title: 'Docker Getting Started',            url: 'https://docs.docker.com/get-started/',                       type: 'GUIDE'},
  {id: 'res-kubernetes-docs',      title: 'Kubernetes Documentation',            url: 'https://kubernetes.io/docs/home/',                           type: 'DOCUMENTATION'},
  {id: 'res-terraform-docs',       title: 'Terraform Documentation',             url: 'https://developer.hashicorp.com/terraform/docs',             type: 'DOCUMENTATION'},
  {id: 'res-github-actions',       title: 'GitHub Actions Documentation',        url: 'https://docs.github.com/en/actions',                         type: 'DOCUMENTATION'},
  {id: 'res-postgres-tutorial',    title: 'PostgreSQL Tutorial',                 url: 'https://www.postgresql.org/docs/current/tutorial.html',       type: 'TUTORIAL'},
  {id: 'res-postgres-docs',        title: 'PostgreSQL Documentation',            url: 'https://www.postgresql.org/docs/',                           type: 'DOCUMENTATION'},
  {id: 'res-redis-docs',           title: 'Redis Documentation',                 url: 'https://redis.io/docs/latest/',                              type: 'DOCUMENTATION'},
  {id: 'res-aws-docs',             title: 'AWS Documentation',                   url: 'https://docs.aws.amazon.com/',                               type: 'DOCUMENTATION'},
  {id: 'res-react-learn',          title: 'React - Learn',                       url: 'https://react.dev/learn',                                    type: 'TUTORIAL'},
  {id: 'res-typescript-handbook',  title: 'TypeScript Handbook',                 url: 'https://www.typescriptlang.org/docs/',                       type: 'DOCUMENTATION'},
  {id: 'res-mdn-html',             title: 'MDN Web Docs - HTML',                 url: 'https://developer.mozilla.org/en-US/docs/Web/HTML',          type: 'DOCUMENTATION'},
  {id: 'res-mdn-css',              title: 'MDN Web Docs - CSS',                  url: 'https://developer.mozilla.org/en-US/docs/Web/CSS',           type: 'DOCUMENTATION'},
  {id: 'res-git-book',             title: 'Pro Git Book',                        url: 'https://git-scm.com/book/en/v2',                             type: 'BOOK'},
  {id: 'res-python-tutorial',      title: 'The Python Tutorial',                 url: 'https://docs.python.org/3/tutorial/',                        type: 'TUTORIAL'},
  {id: 'res-spark-docs',           title: 'Apache Spark Documentation',          url: 'https://spark.apache.org/docs/latest/',                      type: 'DOCUMENTATION'},
  {id: 'res-airflow-docs',         title: 'Apache Airflow Documentation',        url: 'https://airflow.apache.org/docs/',                           type: 'DOCUMENTATION'}
] AS row
MERGE (res:Resource {id: row.id})
SET res.title = row.title,
    res.url = row.url,
    res.type = row.type;


// ============================================================================
// Relationships
// ============================================================================

// (JobRole)-[:REQUIRES]->(Skill)
UNWIND [
  {role: 'role-java-backend',  skill: 'skill-java'},
  {role: 'role-java-backend',  skill: 'skill-sql'},
  {role: 'role-java-backend',  skill: 'skill-git'},
  {role: 'role-java-backend',  skill: 'skill-spring-boot'},
  {role: 'role-java-backend',  skill: 'skill-rest-apis'},
  {role: 'role-java-backend',  skill: 'skill-microservices'},
  {role: 'role-java-backend',  skill: 'skill-postgresql'},
  {role: 'role-java-backend',  skill: 'skill-kafka'},
  {role: 'role-java-backend',  skill: 'skill-docker'},

  {role: 'role-full-stack',    skill: 'skill-java'},
  {role: 'role-full-stack',    skill: 'skill-git'},
  {role: 'role-full-stack',    skill: 'skill-sql'},
  {role: 'role-full-stack',    skill: 'skill-spring-boot'},
  {role: 'role-full-stack',    skill: 'skill-rest-apis'},
  {role: 'role-full-stack',    skill: 'skill-html-css'},
  {role: 'role-full-stack',    skill: 'skill-typescript'},
  {role: 'role-full-stack',    skill: 'skill-react'},
  {role: 'role-full-stack',    skill: 'skill-docker'},

  {role: 'role-data-engineer', skill: 'skill-python'},
  {role: 'role-data-engineer', skill: 'skill-sql'},
  {role: 'role-data-engineer', skill: 'skill-git'},
  {role: 'role-data-engineer', skill: 'skill-postgresql'},
  {role: 'role-data-engineer', skill: 'skill-apache-spark'},
  {role: 'role-data-engineer', skill: 'skill-airflow'},
  {role: 'role-data-engineer', skill: 'skill-kafka'},
  {role: 'role-data-engineer', skill: 'skill-docker'},
  {role: 'role-data-engineer', skill: 'skill-aws'},

  {role: 'role-devops',        skill: 'skill-linux'},
  {role: 'role-devops',        skill: 'skill-git'},
  {role: 'role-devops',        skill: 'skill-cicd'},
  {role: 'role-devops',        skill: 'skill-docker'},
  {role: 'role-devops',        skill: 'skill-kubernetes'},
  {role: 'role-devops',        skill: 'skill-terraform'},
  {role: 'role-devops',        skill: 'skill-aws'}
] AS row
MATCH (r:JobRole {id: row.role})
MATCH (s:Skill {id: row.skill})
MERGE (r)-[:REQUIRES]->(s);


// (Skill)-[:PREREQUISITE_OF]->(Skill)
// Read left-to-right as learning order: "before" -> "after".
UNWIND [
  {before: 'skill-java',           after: 'skill-spring-boot'},
  {before: 'skill-spring-boot',    after: 'skill-rest-apis'},
  {before: 'skill-rest-apis',      after: 'skill-microservices'},
  {before: 'skill-microservices',  after: 'skill-kafka'},
  {before: 'skill-microservices',  after: 'skill-docker'},
  {before: 'skill-docker',         after: 'skill-kubernetes'},
  {before: 'skill-kubernetes',     after: 'skill-aws'},

  {before: 'skill-sql',            after: 'skill-postgresql'},
  {before: 'skill-microservices',  after: 'skill-redis'},

  {before: 'skill-linux',          after: 'skill-docker'},
  {before: 'skill-git',            after: 'skill-cicd'},
  {before: 'skill-cicd',           after: 'skill-kubernetes'},
  {before: 'skill-aws',            after: 'skill-terraform'},

  {before: 'skill-html-css',       after: 'skill-react'},
  {before: 'skill-typescript',     after: 'skill-react'},

  {before: 'skill-python',         after: 'skill-apache-spark'},
  {before: 'skill-sql',            after: 'skill-apache-spark'},
  {before: 'skill-python',         after: 'skill-airflow'},
  {before: 'skill-apache-spark',   after: 'skill-airflow'}
] AS row
MATCH (before:Skill {id: row.before})
MATCH (after:Skill {id: row.after})
MERGE (before)-[:PREREQUISITE_OF]->(after);


// (Skill)-[:USES]->(Technology)
UNWIND [
  {skill: 'skill-java',           tech: 'tech-java'},
  {skill: 'skill-spring-boot',    tech: 'tech-spring-boot'},
  {skill: 'skill-spring-boot',    tech: 'tech-java'},
  {skill: 'skill-rest-apis',      tech: 'tech-spring-boot'},
  {skill: 'skill-microservices',  tech: 'tech-spring-boot'},
  {skill: 'skill-microservices',  tech: 'tech-docker'},
  {skill: 'skill-kafka',          tech: 'tech-kafka'},
  {skill: 'skill-redis',          tech: 'tech-redis'},
  {skill: 'skill-docker',         tech: 'tech-docker'},
  {skill: 'skill-kubernetes',     tech: 'tech-kubernetes'},
  {skill: 'skill-terraform',      tech: 'tech-terraform'},
  {skill: 'skill-cicd',           tech: 'tech-git'},
  {skill: 'skill-aws',            tech: 'tech-aws'},
  {skill: 'skill-react',          tech: 'tech-react'},
  {skill: 'skill-react',          tech: 'tech-typescript'},
  {skill: 'skill-typescript',     tech: 'tech-typescript'},
  {skill: 'skill-git',            tech: 'tech-git'},
  {skill: 'skill-sql',            tech: 'tech-postgresql'},
  {skill: 'skill-postgresql',     tech: 'tech-postgresql'},
  {skill: 'skill-python',         tech: 'tech-python'},
  {skill: 'skill-apache-spark',   tech: 'tech-spark'},
  {skill: 'skill-airflow',        tech: 'tech-airflow'}
] AS row
MATCH (s:Skill {id: row.skill})
MATCH (t:Technology {id: row.tech})
MERGE (s)-[:USES]->(t);


// (Resource)-[:TEACHES]->(Skill)
UNWIND [
  {res: 'res-java-docs',             skill: 'skill-java'},
  {res: 'res-spring-boot-home',      skill: 'skill-spring-boot'},
  {res: 'res-spring-rest-guide',     skill: 'skill-spring-boot'},
  {res: 'res-spring-rest-guide',     skill: 'skill-rest-apis'},
  {res: 'res-microservices-io',      skill: 'skill-microservices'},
  {res: 'res-kafka-intro',           skill: 'skill-kafka'},
  {res: 'res-kafka-docs',            skill: 'skill-kafka'},
  {res: 'res-docker-getting-started', skill: 'skill-docker'},
  {res: 'res-kubernetes-docs',       skill: 'skill-kubernetes'},
  {res: 'res-terraform-docs',        skill: 'skill-terraform'},
  {res: 'res-github-actions',        skill: 'skill-cicd'},
  {res: 'res-postgres-tutorial',     skill: 'skill-sql'},
  {res: 'res-postgres-docs',         skill: 'skill-postgresql'},
  {res: 'res-redis-docs',            skill: 'skill-redis'},
  {res: 'res-aws-docs',              skill: 'skill-aws'},
  {res: 'res-react-learn',           skill: 'skill-react'},
  {res: 'res-typescript-handbook',   skill: 'skill-typescript'},
  {res: 'res-mdn-html',              skill: 'skill-html-css'},
  {res: 'res-mdn-css',               skill: 'skill-html-css'},
  {res: 'res-git-book',              skill: 'skill-git'},
  {res: 'res-python-tutorial',       skill: 'skill-python'},
  {res: 'res-spark-docs',            skill: 'skill-apache-spark'},
  {res: 'res-airflow-docs',          skill: 'skill-airflow'}
] AS row
MATCH (res:Resource {id: row.res})
MATCH (s:Skill {id: row.skill})
MERGE (res)-[:TEACHES]->(s);


// (Project)-[:BUILT_WITH]->(Technology)
UNWIND [
  {project: 'project-order-service',      tech: 'tech-java'},
  {project: 'project-order-service',      tech: 'tech-spring-boot'},
  {project: 'project-order-service',      tech: 'tech-postgresql'},
  {project: 'project-order-service',      tech: 'tech-kafka'},

  {project: 'project-realtime-dashboard', tech: 'tech-react'},
  {project: 'project-realtime-dashboard', tech: 'tech-typescript'},
  {project: 'project-realtime-dashboard', tech: 'tech-redis'},

  {project: 'project-etl-pipeline',       tech: 'tech-python'},
  {project: 'project-etl-pipeline',       tech: 'tech-spark'},
  {project: 'project-etl-pipeline',       tech: 'tech-airflow'},

  {project: 'project-platform-baseline',  tech: 'tech-docker'},
  {project: 'project-platform-baseline',  tech: 'tech-kubernetes'},
  {project: 'project-platform-baseline',  tech: 'tech-terraform'},
  {project: 'project-platform-baseline',  tech: 'tech-aws'}
] AS row
MATCH (p:Project {id: row.project})
MATCH (t:Technology {id: row.tech})
MERGE (p)-[:BUILT_WITH]->(t);


// (Company)-[:HIRES_FOR]->(JobRole)
UNWIND [
  {company: 'company-northwind',  role: 'role-java-backend'},
  {company: 'company-northwind',  role: 'role-full-stack'},
  {company: 'company-datacore',   role: 'role-data-engineer'},
  {company: 'company-datacore',   role: 'role-java-backend'},
  {company: 'company-cloudspire', role: 'role-devops'},
  {company: 'company-cloudspire', role: 'role-data-engineer'},
  {company: 'company-brightloop', role: 'role-full-stack'},
  {company: 'company-brightloop', role: 'role-devops'}
] AS row
MATCH (c:Company {id: row.company})
MATCH (r:JobRole {id: row.role})
MERGE (c)-[:HIRES_FOR]->(r);

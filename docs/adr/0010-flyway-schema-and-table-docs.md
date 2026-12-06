# ADR-0010: Flyway owns the schema; every table documents why it exists

**Status:** Accepted

## Context
Phase 0 already manages the schema with Flyway (`backend/app/src/main/resources/db/migration`).
Tables are mapped by Java records and plain JDBC repositories, not JPA entities. As more modules
add tables, readers need to know why each table exists, wherever they look: in the code, in
IntelliJ's database view or in `psql`.

## Decision
- **Flyway is the only thing that changes the schema.** One versioned SQL file per change,
  `V<n>__<what>.sql`, append-only: an applied migration is never edited; a fix is a new migration.
  Hibernate `ddl-auto` is never used.
- **Every table gets `COMMENT ON TABLE ... IS 'Why: ...'`** in the migration that creates it, plus
  column comments where a name is not self-explanatory. `SchemaDocumentationIT` fails the build if a
  table in `public` lacks a comment starting with `Why:`.
- **The Java class that maps a table** (the "entity" record, or its repository when a library owns
  the table, such as ShedLock) starts with a `<b>Table {@code name}</b>` paragraph saying why it
  exists and which migration created it.
- **Persistence stays plain JDBC** (`JdbcTemplate` / `JdbcClient`) with records, as in Phase 0.

## Alternatives
- **Liquibase**: database-agnostic changelogs (XML/YAML) and rollbacks, but we only target
  PostgreSQL/TimescaleDB, and plain SQL is easier to read and learn from. Rollbacks are better
  done as forward migrations anyway.
- **JPA/Hibernate entities with `ddl-auto=update`**: no migration files, but schema changes become
  invisible and unreviewable, and Hibernate cannot create TimescaleDB hypertables.
- **JPA entities with Flyway**: possible later for complex aggregates; for now records + SQL keep
  queries explicit and fast (batch upserts into the hypertable).
- **Comments only in Java**: invisible to anyone browsing the database directly.

## Consequences
- The "why" of each table is enforced, not just encouraged.
- Migrations live in the app module even though tables belong to modules; the file name and the
  `COMMENT` say which module owns a table. If a module is ever split out, its migrations move with it.

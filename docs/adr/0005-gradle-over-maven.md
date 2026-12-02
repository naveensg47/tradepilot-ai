# ADR-0005: Gradle (Kotlin DSL) over Maven

**Status:** Accepted (Phase 0)

## Context
Both build tools are mature and fully supported by Spring Boot and IntelliJ. The project is a
multi-module build (13 modules plus the app) that will grow.

## Comparison

| | Maven | Gradle (Kotlin DSL) |
|---|---|---|
| Shared settings across modules | Parent POM inheritance | Convention plugin in `buildSrc` (composition) |
| Per-module file size | ~40-80 lines of XML | 3-10 lines |
| Incremental build and build cache | Limited | Yes: unchanged modules are skipped |
| Custom tasks (e.g. `testnetSmoke`) | Profiles + plugin config | A few lines of code |
| Familiarity in Java/Spring teams | Very high | High |
| Learning curve | Lower | Higher (but IntelliJ completes Kotlin DSL) |

## Decision
Gradle with the Kotlin DSL, a version catalog (`gradle/libs.versions.toml`) and one convention plugin.

## Consequences
- Faster local and CI builds as modules multiply; tiny module build files.
- Maven would also work; switching later is mechanical but tedious, so we decide now.

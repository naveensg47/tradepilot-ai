/*
 * Convention plugin applied to every TradePilot module.
 *
 * Centralises the toolchain, dependency management, compiler strictness, formatting and
 * test configuration so module build files only declare their own dependencies.
 */
plugins {
    `java-library`
    id("com.diffplug.spotless")
}

// Precompiled script plugins cannot use type-safe catalog accessors, so look the BOM up by name.
val springBootBom = extensions.getByType<VersionCatalogsExtension>().named("libs").findLibrary("spring-boot-bom").get()

group = "ai.tradepilot"
version = "0.1.0-SNAPSHOT"

java { toolchain { languageVersion = JavaLanguageVersion.of(21) } }

repositories { mavenCentral() }

dependencies {
    // Every module (and its tests) resolves versions from the Spring Boot BOM.
    "implementation"(platform(springBootBom))
    "annotationProcessor"(platform(springBootBom))
    "testImplementation"(platform(springBootBom))
    "testImplementation"("org.springframework.boot:spring-boot-starter-test")
    "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    // -parameters keeps constructor names for Spring binding; treat warnings as errors.
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial", "-Werror"))
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

spotless {
    java {
        googleJavaFormat()
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
}

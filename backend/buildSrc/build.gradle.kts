// Build logic shared by every module, packaged as precompiled convention plugins.
plugins { `kotlin-dsl` }

repositories { gradlePluginPortal(); mavenCentral() }

dependencies {
    implementation("com.diffplug.spotless:spotless-plugin-gradle:${libs.versions.spotless.get()}")
}

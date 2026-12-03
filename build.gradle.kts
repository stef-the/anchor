import io.gitlab.arturbosch.detekt.extensions.DetektExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
}

// Line-coverage bars from CONSTRAINTS.md. Do not lower.
val coverageBar = mapOf(
    "core" to "0.90",
    "partner-lock" to "0.90",
    "blocking" to "0.50",
    "app" to "0.50",
)

val jacocoVersion = libs.versions.jacoco.get()

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "jacoco")

    extensions.configure<DetektExtension> {
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        buildUponDefaultConfig = true
    }
    extensions.configure<JacocoPluginExtension> { toolVersion = jacocoVersion }

    val bar = coverageBar.getValue(name).toBigDecimal()
    // Generated code, BuildConfig, Compose previews and Compose singletons only.
    val excluded = listOf(
        "**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*",
        "**/*Preview*.*", "**/ComposableSingletons*.*",
    )

    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
            dependsOn(tasks.named("test"))
            violationRules { rule { limit { counter = "LINE"; minimum = bar } } }
            classDirectories.setFrom(
                files(classDirectories.files.map { fileTree(it) { exclude(excluded) } }),
            )
        }
        tasks.named("check") { dependsOn("jacocoTestCoverageVerification") }
        // XML for the PR coverage comment (ci.yml); same class filter as the gate.
        tasks.named<JacocoReport>("jacocoTestReport") {
            reports.xml.required = true
            classDirectories.setFrom(
                files(classDirectories.files.map { fileTree(it) { exclude(excluded) } }),
            )
        }
    }

    listOf("com.android.library", "com.android.application").forEach { id ->
        pluginManager.withPlugin(id) {
            // Robolectric loads classes through its own loader; jacoco must still see them.
            tasks.withType<Test>().configureEach {
                extensions.configure<JacocoTaskExtension> {
                    isIncludeNoLocationClasses = true
                    excludes = listOf("jdk.internal.*")
                }
            }
            tasks.named("check") { dependsOn("jacocoTestCoverageVerification") }
            tasks.register<JacocoReport>("jacocoTestReport") {
                reports.xml.required = true
                executionData.setFrom(
                    fileTree(layout.buildDirectory) { include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec") },
                )
                classDirectories.setFrom(
                    fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug")) {
                        include("**/*.class")
                        exclude(excluded)
                    },
                )
            }
            tasks.register<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
                dependsOn("testDebugUnitTest")
                doFirst {
                    // Real classes with no execution data must fail, not silently pass.
                    check(classDirectories.asFileTree.isEmpty || !executionData.isEmpty) {
                        "No coverage data for ${project.path}: add unit tests."
                    }
                }
                violationRules { rule { limit { counter = "LINE"; minimum = bar } } }
                executionData.setFrom(
                    fileTree(layout.buildDirectory) { include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec") },
                )
                classDirectories.setFrom(
                    fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug")) {
                        include("**/*.class")
                        exclude(excluded)
                    },
                )
            }
        }
    }
}

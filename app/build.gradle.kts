import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType
import org.w3c.dom.Element
import java.io.File
import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Repo-root notices file and the asset name it is packaged under (read by the licenses page).
val THIRD_PARTY_NOTICES_FILE = "THIRD_PARTY_NOTICES.md"
val THIRD_PARTY_NOTICES_ASSET = "third_party_notices.md"

android {
    namespace = "com.lcdcode.shardquorum"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lcdcode.shardquorum"
        minSdk = 29
        targetSdk = 34
        versionCode = 3
        versionName = "1.0.1"
        resourceConfigurations.add("en")
        base.archivesName = "shardquorum-$versionName"
        buildConfigField("String", "THIRD_PARTY_NOTICES_ASSET", "\"$THIRD_PARTY_NOTICES_ASSET\"")
    }

    val releaseStoreFile = findProperty("SHARDQUORUM_STORE_FILE") as String?
    val releaseStorePassword = findProperty("SHARDQUORUM_STORE_PASSWORD") as String?
    val releaseKeyAlias = findProperty("SHARDQUORUM_KEY_ALIAS") as String?
    val releaseKeyPassword = findProperty("SHARDQUORUM_KEY_PASSWORD") as String?
    val hasReleaseSigning = listOf(
        releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword,
    ).all { !it.isNullOrBlank() }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Keep F-Droid reproducible builds possible: no live git HEAD baked in.
            vcsInfo { include = false }

            // Sign locally when SHARDQUORUM_* signing properties are present.
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }

            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
        )
        // Never strip native libs: Termux has no NDK (so it can't strip), and a build
        // machine that can would produce different .so bytes, breaking F-Droid
        // reproducible builds. The bundled AndroidX/CameraX libs ship pre-stripped.
        jniLibs.keepDebugSymbols += "**/*.so"
    }
}

// AGP's baseline profile output (assets/dexopt/baseline.prof[m]) is non-deterministic
// (https://issuetracker.google.com/issues/231837768), which can break F-Droid
// reproducible builds. Disable profile generation so the APK omits those files.
tasks.configureEach {
    if (name.contains("ArtProfile")) {
        enabled = false
    }
}

configurations.all {
    resolutionStrategy {
        // Legacy pin from the compileSdk 34 era (old Termux aapt2 2.19 could not
        // parse android-35 resources). Kept only until the dependency upgrade step.
        force("androidx.core:core:1.13.1")
        force("androidx.core:core-ktx:1.13.1")
    }
}

dependencies {
    implementation(project(":sskr"))
    implementation(project(":qrcodegen"))
    implementation(libs.zxing.core)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// ThirdPartyNoticesTest reads the repo-root notices file; rerun it when that file changes.
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file(THIRD_PARTY_NOTICES_FILE))
        .withPathSensitivity(PathSensitivity.NONE)
        .withPropertyName("thirdPartyNotices")
}

// Privacy guard: fail the build if the merged manifest declares ANY permission
// outside this allowlist. ShardQuorum handles key material; it must never be
// able to open a socket. An allowlist fails closed: a permission pulled in by a
// future dependency (network or otherwise) breaks the build until reviewed,
// rather than slipping through a fixed denylist. Output paths (print spooler,
// SAF) run in OTHER processes and need no permission here.
val allowedPermissions = listOf(
    "android.permission.CAMERA",
)

// Stages the recovery-kit artifacts into a generated assets dir so they are
// bundled in the APK under assets/recovery-kit/. The sources are the repo's
// single canonical copies (the same files the release bundle ships), so the
// in-app kit can never drift from them. Typed + CC-friendly, like the guard below.
abstract class StageRecoveryKitAssetsTask : DefaultTask() {
    @get:Optional
    @get:InputFile
    abstract val recoverHtml: RegularFileProperty

    @get:Optional
    @get:InputFile
    abstract val specMarkdown: RegularFileProperty

    @get:Optional
    @get:InputFile
    abstract val vectorsJson: RegularFileProperty

    @get:Optional
    @get:InputFile
    abstract val readmeText: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun stage() {
        val kitDir = outputDir.get().asFile.resolve("recovery-kit")
        kitDir.deleteRecursively()
        kitDir.mkdirs()
        // entry-name-in-assets -> source. README is renamed to its kit name.
        copyInto(kitDir, "ShardQuorum-recover.html", recoverHtml, hint = "run `node web/recover/build.js`")
        copyInto(kitDir, "RECOVERY-SPEC.md", specMarkdown)
        copyInto(kitDir, "recovery-vectors.json", vectorsJson)
        copyInto(kitDir, "README.txt", readmeText)
    }

    private fun copyInto(dir: File, name: String, source: RegularFileProperty, hint: String? = null) {
        val src = source.orNull?.asFile
        if (src == null || !src.exists()) {
            val suffix = hint?.let { " ($it)" } ?: ""
            throw GradleException(
                "Recovery kit source missing for '$name': ${src?.path ?: "<unset>"}$suffix. " +
                    "The app bundles the recovery artifacts; they must be present to build.",
            )
        }
        src.copyTo(File(dir, name), overwrite = true)
    }
}

// Typed task class so Gradle's configuration cache can serialize the task graph.
// Inline `doLast {}` lambdas capture script-scope references that CC can't handle.
abstract class VerifyNoNetworkTask : DefaultTask() {
    @get:InputFile
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val allowedPermissions: ListProperty<String>

    // The app's own applicationId. Permissions in this namespace (e.g. AGP's
    // injected ${applicationId}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION) are
    // app-private signature permissions and cannot grant network egress, so
    // they are allowed without enumerating each one.
    @get:Input
    abstract val ownNamespace: Property<String>

    @TaskAction
    fun verify() {
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(mergedManifest.get().asFile)
        val allowed = allowedPermissions.get().toSet()
        val ownPrefix = ownNamespace.get() + "."
        val nodes = doc.getElementsByTagName("uses-permission")
        val offenders = mutableListOf<String>()
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as Element
            val name = el.getAttributeNS(
                "http://schemas.android.com/apk/res/android", "name",
            )
            if (name !in allowed && !name.startsWith(ownPrefix)) offenders += name
        }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                "Privacy constraint violated: merged manifest declares unexpected " +
                    "permission(s): $offenders. This app must remain fully offline; " +
                    "if a new permission is genuinely required, add it to " +
                    "allowedPermissions after review.",
            )
        }
    }
}

// Copies the repo-root THIRD_PARTY_NOTICES.md into the APK assets, so the in-app licenses
// page always shows exactly the file that is reviewed in the repository.
abstract class ThirdPartyNoticesAssetTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val notices: RegularFileProperty

    @get:Input
    abstract val assetName: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun copy() {
        notices.get().asFile.copyTo(
            outputDirectory.get().file(assetName.get()).asFile,
            overwrite = true,
        )
    }
}

// Compliance ratchet: every Maven group on the runtime classpath must be listed on a
// "Maven groups:" line in THIRD_PARTY_NOTICES.md. A pattern ending in ".*" also covers
// subgroups (`androidx.*` covers androidx.core). Project modules (:sskr, :qrcodegen) are
// not Maven components; their third-party content is attributed by hand in the file.
abstract class VerifyThirdPartyNoticesTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val notices: RegularFileProperty

    @get:Input
    abstract val rootComponent: Property<ResolvedComponentResult>

    @TaskAction
    fun verify() {
        val patterns = notices.get().asFile.readLines()
            .filter { it.contains(GROUPS_MARKER) }
            .flatMap { line ->
                BACKTICKED.findAll(line.substringAfter(GROUPS_MARKER)).map { it.groupValues[1] }
            }
        val uncovered = runtimeGroups().filterNot { group -> patterns.any { covers(it, group) } }
        if (uncovered.isNotEmpty()) {
            throw GradleException(
                "THIRD_PARTY_NOTICES.md does not cover runtime dependency group(s): " +
                    "${uncovered.sorted()}. Add each library's license and notices, plus a " +
                    "\"$GROUPS_MARKER\" entry, before shipping.",
            )
        }
    }

    private fun runtimeGroups(): Set<String> {
        val groups = mutableSetOf<String>()
        val seen = mutableSetOf<ComponentIdentifier>()
        val pending = ArrayDeque(listOf(rootComponent.get()))
        while (pending.isNotEmpty()) {
            val component = pending.removeFirst()
            if (!seen.add(component.id)) continue
            (component.id as? ModuleComponentIdentifier)?.let { groups += it.group }
            component.dependencies.filterIsInstance<ResolvedDependencyResult>()
                .forEach { pending.addLast(it.selected) }
        }
        return groups
    }

    private fun covers(pattern: String, group: String): Boolean =
        if (pattern.endsWith(WILDCARD_SUFFIX)) {
            val prefix = pattern.removeSuffix(WILDCARD_SUFFIX)
            group == prefix || group.startsWith("$prefix.")
        } else {
            group == pattern
        }

    private companion object {
        const val GROUPS_MARKER = "Maven groups:"
        const val WILDCARD_SUFFIX = ".*"
        val BACKTICKED = Regex("`([^`]+)`")
    }
}

// Single staging task; every variant's merged assets consume its output.
val stageRecoveryKitAssets = tasks.register<StageRecoveryKitAssetsTask>("stageRecoveryKitAssets") {
    recoverHtml.set(rootProject.layout.projectDirectory.file("ShardQuorum-recover.html"))
    specMarkdown.set(rootProject.layout.projectDirectory.file("docs/RECOVERY-SPEC.md"))
    vectorsJson.set(rootProject.layout.projectDirectory.file("docs/recovery-vectors.json"))
    readmeText.set(rootProject.layout.projectDirectory.file("docs/recovery-kit-README.txt"))
    outputDir.set(layout.buildDirectory.dir("generated/recoveryKitAssets"))
}

androidComponents {
    onVariants { variant ->
        // Bundle the staged recovery-kit artifacts; wires merge<Variant>Assets to depend on staging.
        variant.sources.assets?.addGeneratedSourceDirectory(
            stageRecoveryKitAssets,
            StageRecoveryKitAssetsTask::outputDir,
        )

        val capitalized = variant.name.replaceFirstChar { it.uppercase() }
        val verifyTask = tasks.register<VerifyNoNetworkTask>("verifyNoNetwork$capitalized") {
            mergedManifest.set(
                variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST),
            )
            allowedPermissions.set(this@Build_gradle.allowedPermissions)
            ownNamespace.set(android.namespace)
        }

        val noticesFile = rootProject.layout.projectDirectory.file(THIRD_PARTY_NOTICES_FILE)
        val verifyNoticesTask =
            tasks.register<VerifyThirdPartyNoticesTask>("verifyThirdPartyNotices$capitalized") {
                notices.set(noticesFile)
                rootComponent.set(
                    variant.runtimeConfiguration.incoming.resolutionResult.rootComponent,
                )
            }
        val noticesAssetTask =
            tasks.register<ThirdPartyNoticesAssetTask>("thirdPartyNoticesAsset$capitalized") {
                notices.set(noticesFile)
                assetName.set(THIRD_PARTY_NOTICES_ASSET)
            }
        variant.sources.assets?.addGeneratedSourceDirectory(
            noticesAssetTask,
            ThirdPartyNoticesAssetTask::outputDirectory,
        )

        afterEvaluate {
            // Gate every packaging path, not just assemble: bundle (AAB, the
            // typical store artifact) and the aggregate check task must not be
            // able to ship without the guards running.
            listOf("assemble$capitalized", "bundle$capitalized").forEach { taskName ->
                tasks.findByName(taskName)?.dependsOn(verifyTask, verifyNoticesTask)
            }
            tasks.named("check").configure { dependsOn(verifyTask, verifyNoticesTask) }
        }
    }
}

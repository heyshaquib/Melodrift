// Top-level build file where you can add configuration options common to all sub-projects/modules.
buildscript {
    repositories {
        google()
    }
    dependencies {
        /*
         * Overrides the D8/R8 that AGP 8.10.1 bundles (8.10.9). Gradle's conflict
         * resolution picks the higher version, so this is the whole mechanism.
         *
         * 8.10.x miscompiles `NowPlayingScreen`, which is large enough — 36
         * parameters, ~5,500 dex instructions, registers past v287 — to hit a
         * register-allocation bug in debug-mode dexing. Resolving phis at one of
         * the join points emits `const/16 v29, #int 48` over the register already
         * holding the `MeshPalette` from `rememberArtworkColors`, and the
         * `MeshGradientBackground` call downstream then reads it back as a
         * reference:
         *
         *   [0x116d] copy-reference v16<-v29 type=PositiveByteConstant
         *
         * ART's verifier rejects the whole class for that, so the dev build died
         * with a VerifyError the moment the player composed. The JVM bytecode
         * kotlinc produces is valid — the fault is entirely in the dex lowering,
         * and it is fixed as of 8.11.32. 8.13.x is the newest 8.x line, and also
         * the first to read Kotlin 2.3 @Metadata: 8.10.9 caps out at 2.2.0 and
         * warns "malformed kotlin.Metadata" on every class this project compiles.
         *
         * Only debug dexing is affected — release-mode allocation keeps the
         * palette in place, which is why prod builds were fine and only dev
         * crashed. Removable once AGP itself bundles something past 8.11.32.
         */
        classpath("com.android.tools:r8:8.13.23")
    }
}
/*
 * Version properties for the Melodrift Android app.
 */
extra["melodriftVersionCode"] = 4
extra["melodriftVersionName"] = "0.4.0"
extra["melodriftBetaSuffix"] = ""

plugins {
    id("com.android.application") version "8.10.1" apply false
    id("com.android.library") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.3.20" apply false
    id("org.jetbrains.kotlin.jvm") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.3.20" apply false
    id("org.jetbrains.compose") version "1.10.3" apply false
    id("com.google.devtools.ksp") version "2.3.6" apply false
}

fun stripCommentsForOfflineCheck(source: String): String {
    val out = StringBuilder(source.length)
    var i = 0
    val n = source.length
    var inLineComment = false
    var blockCommentDepth = 0
    var inString = false
    var inTripleString = false
    var inChar = false

    while (i < n) {
        val c = source[i]
        val next = if (i + 1 < n) source[i + 1] else '\u0000'
        when {
            inLineComment -> {
                if (c == '\n') {
                    inLineComment = false
                    out.append('\n')
                } else {
                    out.append(' ')
                }
                i++
            }
            blockCommentDepth > 0 -> {
                if (c == '/' && next == '*') {
                    blockCommentDepth++
                    out.append("  ")
                    i += 2
                } else if (c == '*' && next == '/') {
                    blockCommentDepth--
                    out.append("  ")
                    i += 2
                } else {
                    out.append(if (c == '\n') '\n' else ' ')
                    i++
                }
            }
            inTripleString -> {
                if (c == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"') {
                    inTripleString = false
                    out.append("\"\"\"")
                    i += 3
                } else {
                    out.append(c)
                    i++
                }
            }
            inString -> {
                out.append(c)
                if (c == '\\' && i + 1 < n) {
                    out.append(next)
                    i += 2
                } else {
                    if (c == '"') inString = false
                    i++
                }
            }
            inChar -> {
                out.append(c)
                if (c == '\\' && i + 1 < n) {
                    out.append(next)
                    i += 2
                } else {
                    if (c == '\'') inChar = false
                    i++
                }
            }
            c == '/' && next == '/' -> {
                inLineComment = true
                out.append("  ")
                i += 2
            }
            c == '/' && next == '*' -> {
                blockCommentDepth = 1
                out.append("  ")
                i += 2
            }
            c == '"' && i + 2 < n && source[i + 1] == '"' && source[i + 2] == '"' -> {
                inTripleString = true
                out.append("\"\"\"")
                i += 3
            }
            c == '"' -> {
                inString = true
                out.append(c)
                i++
            }
            c == '\'' -> {
                inChar = true
                out.append(c)
                i++
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}

evaluationDependsOn(":shared")
evaluationDependsOn(":sharedUi")
val appSubproject = findProject(":app")
if (appSubproject != null) {
    evaluationDependsOn(":app")
}

val verifyOffline by tasks.registering {
    group = "verification"
    description = "Verifies Melodrift has zero network permissions, dependencies, or network calls."

    val manifestTasks = listOf("processDebugMainManifest", "processReleaseMainManifest", "processBenchmarkMainManifest")
    if (appSubproject != null) {
        manifestTasks.forEach { taskName ->
            if (appSubproject.tasks.findByName(taskName) != null) {
                dependsOn(":app:$taskName")
            }
        }
    }

    val repoRoot = rootProject.projectDir
    val classpathConfigs = listOf(project(":shared"), project(":sharedUi"), appSubproject)
        .filterNotNull()
        .flatMap { proj ->
            listOf("jvmRuntimeClasspath", "debugRuntimeClasspath", "releaseRuntimeClasspath", "benchmarkRuntimeClasspath")
                .mapNotNull { cfgName -> proj.configurations.findByName(cfgName)?.let { proj.path to it } }
        }

    doLast {
        val violations = mutableListOf<String>()

        // 1. Merged manifests check (permissions, cleartext, background downloaders)
        if (appSubproject != null) {
            val manifestFiles = listOf(
                appSubproject.layout.buildDirectory.file("intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml").get().asFile,
                appSubproject.layout.buildDirectory.file("intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml").get().asFile,
                appSubproject.layout.buildDirectory.file("intermediates/merged_manifest/benchmark/processBenchmarkMainManifest/AndroidManifest.xml").get().asFile,
            )
            val bannedManifestPatterns = listOf(
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.CHANGE_NETWORK_STATE",
                "android.permission.ACCESS_WIFI_STATE",
                "android.permission.CHANGE_WIFI_STATE",
                "android:usesCleartextTraffic=\"true\"",
                ".download.DownloadService",
                "androidx.work.impl",
                "DownloadTestReceiver",
            )
            manifestFiles.forEach { manifest ->
                if (!manifest.isFile) {
                    violations += "Missing merged manifest: ${manifest.relativeTo(repoRoot).path}"
                } else {
                    val xml = manifest.readText()
                    bannedManifestPatterns.forEach { token ->
                        if (xml.contains(token)) {
                            violations += "Manifest violation in ${manifest.relativeTo(repoRoot).path}: found `$token`"
                        }
                    }
                }
            }
        }

        // 2. Resolved runtime classpaths check
        val bannedDependencyMarkers = listOf(
            "com.squareup.okhttp3",
            "com.squareup.retrofit2",
            "io.ktor:",
            "com.hierynomus:smbj",
            "NewPipeExtractor",
            "TeamNewPipe",
            "innertubex",
            "nanojson",
            "org.jsoup",
            "quickjs",
            "org.mozilla:rhino",
            "androidx.work:work-",
            "androidx.security:security-crypto",
            "media3-datasource-okhttp",
            "media3-exoplayer-hls",
            "media3-exoplayer-dash",
            "coil-network-",
        )
        classpathConfigs.forEach { (projPath, cfg) ->
            val resolvedIds = cfg.incoming.resolutionResult.allComponents
                .mapNotNull { it.moduleVersion?.toString() }
            resolvedIds.forEach { coord ->
                bannedDependencyMarkers.firstOrNull { coord.contains(it, ignoreCase = true) }?.let { marker ->
                    violations += "Classpath violation in $projPath (${cfg.name}): `$coord` matched `$marker`"
                }
            }
            cfg.allDependencies.withType(org.gradle.api.artifacts.FileCollectionDependency::class.java)
                .flatMap { it.files.files }
                .forEach { depFile ->
                    val fileName = depFile.name
                    bannedDependencyMarkers.firstOrNull { fileName.contains(it, ignoreCase = true) }?.let { marker ->
                        violations += "Artifact violation in $projPath (${cfg.name}): `$fileName` matched `$marker`"
                    }
                }
        }

        // 3. Production source files check (stripped of comments)
        val sourceRoots = listOf(
            "app/src/main/java",
            "shared/src/commonMain",
            "shared/src/jvmSharedMain",
            "shared/src/androidMain",
            "shared/src/jvmMain",
            "sharedUi/src/commonMain",
            "sharedUi/src/jvmSharedMain",
            "sharedUi/src/androidMain",
            "sharedUi/src/jvmMain",
        ).map { File(repoRoot, it) }.filter { it.isDirectory }

        val bannedApiRegex = Regex(
            """\b(?:okhttp3|retrofit2|io\.ktor|com\.hierynomus|org\.schabi\.newpipe|com\.metrolist|com\.dokar\.quickjs|org\.mozilla\.javascript|HttpURLConnection|HttpsURLConnection|javax\.net|java\.net|android\.webkit\.WebView|android\.net\.ConnectivityManager|android\.net\.NetworkCapabilities)\b|\bWebView\b"""
        )
        val urlRegex = Regex("""https?://[^\s"'`<>)]+""")
        val allowedUrls = setOf(
            "https://github.com/heyshaquib/melodrift",
            "http://www.w3.org/ns/ttml",
            "http://schemas.android.com/apk/res/android",
        )

        sourceRoots.forEach { root ->
            root.walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .forEach { file ->
                    val relPath = file.relativeTo(repoRoot).path.replace('\\', '/')
                    val stripped = stripCommentsForOfflineCheck(file.readText())
                    stripped.lines().forEachIndexed { idx, line ->
                        val lineNo = idx + 1
                        bannedApiRegex.find(line)?.let { match ->
                            violations += "Source violation in $relPath:$lineNo: banned reference `${match.value}`"
                        }
                        urlRegex.findAll(line).forEach { match ->
                            val url = match.value.trimEnd('.', ',', ';')
                            val allowed = allowedUrls.any { url == it || url.startsWith("$it#") } &&
                                (url != "https://github.com/heyshaquib/melodrift" || relPath.endsWith("/ExternalLinks.kt"))
                            if (!allowed) {
                                violations += "Source violation in $relPath:$lineNo: unexpected URL `$url`"
                            }
                        }
                    }
                }
        }

        if (violations.isNotEmpty()) {
            throw GradleException(
                "verifyOffline failed with ${violations.size} violation(s):\n" +
                    violations.joinToString(separator = "\n") { " - $it" }
            )
        }
        logger.lifecycle("verifyOffline PASSED: manifests, runtime classpaths, and production sources are strictly offline.")
    }
}

if (appSubproject != null) {
    appSubproject.tasks.matching {
        it.name == "check" ||
            it.name == "assemble" ||
            it.name == "assembleDebug" ||
            it.name == "assembleRelease" ||
            it.name == "assembleBenchmark"
    }.configureEach {
        dependsOn(verifyOffline)
    }
}

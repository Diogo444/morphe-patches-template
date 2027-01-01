import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.OutputMode
import com.android.tools.r8.utils.ArchiveResourceProvider
import ru.vyarus.gradle.plugin.animalsniffer.AnimalSniffer
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

plugins {
    // Fails the build if the patches file uses JDK APIs that do not exist on Android.
    alias(libs.plugins.animalsniffer)
}

group = "app.template"

patches {
    about {
        name = "Diogo's Patches"
        description = "Custom patches for YouTube"
        source = "na"
        author = "Diogo"
        contact = "na"
        website = "na"
        license = "GPLv3"
    }
}

// Separate configuration so gson is available at runtime for the
// generatePatchesList task but never bundled into the APK.
val patchListGeneratorClasspath = configurations.create("patchListGeneratorClasspath")

dependencies {
    implementation(libs.morphe.patches.library)
    testImplementation(libs.junit)
    testImplementation(libs.arsclib)
    testImplementation(libs.coroutines)
    testImplementation(libs.smali)

    compileOnly(libs.gson)
    patchListGeneratorClasspath(libs.gson)

    // Android API level 26 is the minimum API the patches are compiled for (see buildAndroid).
    signature(libs.android.api.signature) { artifact { type = "signature" } }
}

animalsniffer {
    // Checking only the compiled sources would miss bundled dependencies,
    // so the whole patches file is checked by checkAndroidApi below.
    sourceSets = emptyList()
}

tasks {
    // The Morphe plugin mutates the JVM archive in place. A later JVM task can
    // rebuild it without DEX, so keep that intermediate out of the import folder.
    jar {
        destinationDirectory.set(layout.buildDirectory.dir("intermediates/patch-bundle"))
    }
    val patchesFile = jar.flatMap { it.archiveFile }
    val androidBundle = layout.buildDirectory.file(jar.flatMap { it.archiveFileName }.map { "libs/$it" })

    register<JavaExec>("generatePatchesList") {
        description = "Build patch with patch list"

        dependsOn(build)

        classpath = sourceSets["main"].runtimeClasspath + patchListGeneratorClasspath
        mainClass.set("util.PatchListGeneratorKt")
        argumentProviders.add(CommandLineArgumentProvider {
            listOf(patchesFile.get().asFile.absolutePath)
        })
    }

    // Runs D8 on every class in the patches file (the patches and all bundled dependencies)
    // but outputs class files instead of dex, so the check sees the code as it runs on Android,
    // after D8 has replaced methods it backports such as List.of() and Optional.isEmpty().
    val desugarPatchesClasses = register("desugarPatchesClasses") {
        val classpath = sourceSets["main"].compileClasspath
        val output = layout.buildDirectory.file("animalsniffer/patches-desugared.jar")

        inputs.file(patchesFile)
        inputs.files(classpath)
        outputs.file(output)

        doLast {
            val patchesPath = patchesFile.get().asFile.toPath()
            val outputPath = output.get().asFile.toPath()

            D8.run(
                D8Command.builder()
                    .addProgramResourceProvider(ArchiveResourceProvider.fromArchive(patchesPath, true))
                    .addClasspathFiles(classpath.files.filter { it.exists() }.map { it.toPath() })
                    .setMode(CompilationMode.DEBUG)
                    .setMinApiLevel(26)
                    .setOutput(outputPath, OutputMode.ClassFile)
                    .build()
            )
        }
    }

    val extractPatchesClasses = register<Sync>("extractPatchesClasses") {
        from(desugarPatchesClasses.map { zipTree(it.outputs.files.singleFile) }) {
            include("**/*.class")
        }
        into(layout.buildDirectory.dir("animalsniffer/patches-classes"))
    }

    val checkAndroidApi = register<AnimalSniffer>("checkAndroidApi") {
        description = "Checks that the patches file only uses APIs available on Android."
        group = "verification"

        source(extractPatchesClasses)
        classpath = sourceSets["main"].compileClasspath
        animalsnifferSignatures = configurations["signature"]
        animalsnifferClasspath = configurations["animalsniffer"]
        // Only used to show source lines in the report.
        sourcesDirs = sourceSets["main"].allSource.sourceDirectories
        reports.text.outputLocation = layout.buildDirectory.file("reports/animalsniffer/patches.text")
        reports.csv.outputLocation = layout.buildDirectory.file("reports/animalsniffer/patches.csv")
    }

    check {
        dependsOn(checkAndroidApi)
    }

    // buildAndroid does not depend on check.
    named("buildAndroid") {
        dependsOn(checkAndroidApi)
        doLast {
            val source = patchesFile.get().asFile
            ZipFile(source).use { archive ->
                check(archive.getEntry("classes.dex")?.size?.let { it > 0 } == true) {
                    "Missing classes.dex in the Android patch bundle"
                }
            }
            val target = androidBundle.get().asFile
            target.parentFile.mkdirs()
            val staged = Files.createTempFile(target.parentFile.toPath(), "patches-", ".tmp")
            try {
                Files.copy(source.toPath(), staged, StandardCopyOption.REPLACE_EXISTING)
                Files.move(staged, target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(staged)
            }
            logger.lifecycle("Android bundle: $target")
        }
    }

    test {
        dependsOn("buildAndroid")
        inputs.file(androidBundle)
        systemProperty("morphe.bundle", androidBundle.get().asFile.absolutePath)
    }

    // A standalone host for dalvikvm on Android. The bundle and its own dependencies
    // must be absent from the parent loader, just as in Morphe Manager.
    register("prepareAndroidProbe") {
        val compiler = named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>("compileTestKotlin")
        dependsOn(compiler)
        val probe = compiler.flatMap { it.destinationDirectory }
            .map { it.file("app/template/patches/AndroidDiscovery.class") }
        val host = configurations.runtimeClasspath.get().filter {
            !it.name.startsWith("morphe-patches-library-") && !it.name.startsWith("gson-")
        }
        val androidJar = providers.gradleProperty("probeAndroidJar").map(::file).orElse(
            providers.provider {
                val sdkRoots = listOfNotNull(
                    System.getenv("ANDROID_HOME"),
                    System.getenv("ANDROID_SDK_ROOT"),
                    "${System.getProperty("user.home")}/Android/Sdk"
                ).map(::file)
                sdkRoots.asSequence()
                    .map { it.resolve("platforms") }
                    .filter { it.isDirectory }
                    .flatMap { it.listFiles()?.asSequence() ?: emptySequence() }
                    .filter { it.isDirectory && it.name.startsWith("android-") }
                    .sortedByDescending { it.name.removePrefix("android-").toDoubleOrNull() ?: 0.0 }
                    .map { it.resolve("android.jar") }
                    .firstOrNull { it.isFile }
                    ?: throw GradleException("No android.jar found; pass -PprobeAndroidJar=/path/to/android.jar")
            }
        )
        val output = layout.buildDirectory.file("probe/host.jar")
        inputs.files(host, probe, androidJar)
        outputs.file(output)
        doLast {
            val jar = output.get().asFile
            jar.parentFile.mkdirs()
            D8.run(
                D8Command.builder()
                    .addProgramFiles(host.files.map { it.toPath() })
                    .addProgramFiles(probe.get().asFile.toPath())
                    .addLibraryFiles(androidJar.get().toPath())
                    .setMinApiLevel(26)
                    .setMode(CompilationMode.RELEASE)
                    .setOutput(jar.toPath(), OutputMode.DexIndexed)
                    .build()
            )
        }
    }

    // Used by gradle-semantic-release-plugin.
    publish {
        dependsOn("generatePatchesList")
    }
}

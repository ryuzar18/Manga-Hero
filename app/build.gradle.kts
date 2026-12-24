import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Manga Hero has its OWN release keystore (signing/mangahero-release.jks, credentials in
// key.properties at the project root). It is never the debug key: losing the debug key can
// never block an update again, and this keystore ships with the project so it cannot be
// separated from the source it signs.
val heroKeyProperties = Properties().apply {
    val file = rootProject.file("key.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}

// This machine blocks cross-process Java TCP, so Gradle's javac worker daemon can
// never phone home (builds 44-49 died at compileReleaseJavaWithJavac — a task that
// was NO-SOURCE in every pre-Room build; KSP's generated Java made it real, and
// kotlinc does NOT emit classes for those .java files, so they must be compiled).
// AGP finalizes the task's javaCompiler property, so the daemon cannot be turned
// off, and a NO-SOURCE task skips its own actions. Solution: a dedicated task
// compiles the KSP Java with the JDK's javac BINARY as a plain external process
// (no connection back to Gradle needed) straight into the javac output directory,
// wired as a dependency of javac/R8 so the classes are in place before dexing.
afterEvaluate {
    tasks.withType<JavaCompile>().configureEach {
        val kept = source.files.filter {
            !it.absolutePath.replace('\\', '/').contains("/generated/ksp/")
        }
        setSource(files(kept))
    }
}

listOf("debug", "release").forEach { variant ->
    val cap = variant.replaceFirstChar { it.uppercase() }
    val kspCompile = tasks.register("compileKspJava$cap") {
        val kspDir = layout.buildDirectory.dir("generated/ksp/$variant/java")
        val destDir = layout.buildDirectory.dir(
            "intermediates/javac/$variant/compile${cap}JavaWithJavac/classes"
        )
        inputs.dir(kspDir)
        outputs.dir(destDir)
        dependsOn("ksp${cap}Kotlin", "compile${cap}Kotlin")
        doLast {
            val srcDir = kspDir.get().asFile
            if (srcDir.exists()) {
                val generated = fileTree(srcDir).files.map { it.absolutePath }.sorted()
                if (generated.isNotEmpty()) {
                    val dest = destDir.get().asFile
                    dest.mkdirs()
                    val javacTask = tasks.named(
                        "compile${cap}JavaWithJavac", JavaCompile::class.java
                    ).get()
                    val cp = buildList {
                        add(javacTask.classpath.asPath)
                        javacTask.options.bootstrapClasspath?.let { add(it.asPath) }
                        add(
                            File(
                                android.sdkDirectory,
                                "platforms/android-${android.compileSdkVersion}/android.jar"
                            ).absolutePath
                        )
                    }.joinToString(File.pathSeparator)
                    project.exec {
                        executable = "${System.getProperty("java.home")}/bin/javac"
                        args(listOf("-cp", cp, "-d", dest.absolutePath) + generated)
                    }
                }
            }
        }
    }
    tasks.matching {
        it.name == "compile${cap}JavaWithJavac" ||
            it.name == "minify${cap}WithR8" ||
            it.name == "dexBuilder$cap"
    }.configureEach { dependsOn(kspCompile) }
}

android {
    namespace = "com.ishar.mangahero"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ishar.mangahero"
        minSdk = 26
        targetSdk = 35
        versionCode = 41
        versionName = "1.11.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("hero") {
            if (heroKeyProperties.getProperty("storeFile") != null) {
                storeFile = rootProject.file(heroKeyProperties.getProperty("storeFile"))
                storePassword = heroKeyProperties.getProperty("storePassword")
                keyAlias = heroKeyProperties.getProperty("keyAlias")
                keyPassword = heroKeyProperties.getProperty("keyPassword")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("hero")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Give every test class a fresh JVM so Robolectric/Compose state cannot accumulate across the full suite.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    forkEvery = 1L
}

val composeBom = "androidx.compose:compose-bom:2024.10.01"
dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation(platform(composeBom))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.profileinstaller:profileinstaller:1.3.0")
    // 1.8.0: Room is the library metadata store (books, per-book metadata, references);
    // see data/LibraryDb.kt. Coil arrives in the same release for cover loading only.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    // 1.10.0: Coil 3 for covers only (custom fetcher over decodeCover).
    // No coil-network artifact: the app stays offline, no INTERNET permission.
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    ksp("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

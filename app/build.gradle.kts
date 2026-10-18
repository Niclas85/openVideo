plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Opt-in test-environment repair; release builds and normal debug builds do not
// package this shim. See tests/emulator-cpu-compat for the upstream HVF/SME bug.
val emulatorCpuCompat = providers.gradleProperty("emulatorCpuCompat").map { it.toBoolean() }.orElse(false)

android {
    namespace = "com.openvideo.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.openvideo.app"
        minSdk = 27
        targetSdk = 36
        versionCode = 4
        versionName = "0.1.2"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets["main"].res.srcDir(layout.buildDirectory.dir("generated/res/launcherIcon"))
    if (emulatorCpuCompat.get()) {
        sourceSets["debug"].jniLibs.srcDir(layout.buildDirectory.dir("generated/emulatorCpuCompat/jniLibs"))
        sourceSets["debug"].resources.srcDir(layout.buildDirectory.dir("generated/emulatorCpuCompat/resources"))
    }
}

if (emulatorCpuCompat.get()) {
    val ndkHome = providers.environmentVariable("ANDROID_NDK_HOME")
    val compatRoot = layout.buildDirectory.dir("generated/emulatorCpuCompat")
    val compileEmulatorCpuCompat by tasks.registering(Exec::class) {
        val source = rootProject.file("tests/emulator-cpu-compat/cpu_compat.c")
        val output = compatRoot.map { it.file("jniLibs/arm64-v8a/libopenvideo_emulator_cpu.so") }
        inputs.file(source)
        inputs.property("ndkHome", ndkHome)
        outputs.file(output)
        doFirst {
            val host = if (System.getProperty("os.name").startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
            val compiler = file("${ndkHome.get()}/toolchains/llvm/prebuilt/$host/bin/aarch64-linux-android27-clang")
            require(compiler.isFile) { "Set ANDROID_NDK_HOME to an installed NDK r28 or newer." }
            output.get().asFile.parentFile.mkdirs()
            commandLine(compiler, "-shared", "-fPIC", "-O2", "-Wall", "-Wextra", "-Werror",
                "-Wl,-z,max-page-size=16384", source, "-ldl", "-o", output.get().asFile)
        }
    }
    val copyEmulatorCpuWrapper by tasks.registering(Copy::class) {
        from(rootProject.file("tests/emulator-cpu-compat/wrap.sh"))
        into(compatRoot.map { it.dir("resources/lib/arm64-v8a") })
    }
    tasks.matching { it.name == "preDebugBuild" }.configureEach {
        dependsOn(compileEmulatorCpuCompat, copyEmulatorCpuWrapper)
    }
    androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) {
        it.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}

val syncLauncherIcon by tasks.registering(Copy::class) {
    from(rootProject.file("playstore/icon-final.png"))
    into(layout.buildDirectory.dir("generated/res/launcherIcon/drawable-nodpi"))
    rename { "ic_launcher_full.png" }
}

tasks.named("preBuild").configure {
    dependsOn(syncLauncherIcon)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:engine"))
    implementation(project(":feature:editor"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}

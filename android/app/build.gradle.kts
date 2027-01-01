import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ndk = "28.2.13676358"
val apiMin = 29

android {
    namespace = "fr.protogulix.td5"
    compileSdk = 35
    ndkVersion = ndk

    defaultConfig {
        applicationId = "fr.protogulix.td5"
        minSdk = apiMin
        targetSdk = 35
        versionCode = 20
        versionName = "0.13.1"
    }
    sourceSets["main"].jniLibs.srcDir(layout.buildDirectory.dir("rust"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

// Compilation du cœur Rust avec le clang du NDK, sans outil supplémentaire.
val abis = mapOf(
    "arm64-v8a" to ("aarch64-linux-android" to "aarch64-linux-android"),
    "armeabi-v7a" to ("armv7-linux-androideabi" to "armv7a-linux-androideabi"),
)
val coeur = rootDir.resolve("coeur")
val windows = System.getProperty("os.name").startsWith("Windows")

val compilerRust = abis.map { (abi, cibles) ->
    val (rust, clang) = cibles
    val tache = "compilerRust_${abi.replace('-', '_')}"
    val copie = tasks.register<Copy>("copierRust_$abi") {
        dependsOn(tache)
        from(coeur.resolve("target/$rust/release/libtd5_android.so"))
        into(layout.buildDirectory.dir("rust/$abi"))
    }
    tasks.register<Exec>(tache) {
        val bin = android.sdkDirectory.resolve("ndk/$ndk/toolchains/llvm/prebuilt").let { dossier ->
            val hote = dossier.list()?.firstOrNull()
                ?: throw GradleException("NDK $ndk absent : sdkmanager \"ndk;$ndk\"")
            dossier.resolve("$hote/bin")
        }
        val lieur = bin.resolve("$clang$apiMin-clang" + if (windows) ".cmd" else "")
        workingDir = coeur
        environment("CARGO_TARGET_${rust.uppercase().replace('-', '_')}_LINKER", lieur.path)
        commandLine("cargo", "build", "--release", "--locked", "--target", rust)
    }
    copie
}

tasks.named("preBuild") { dependsOn(compilerRust) }

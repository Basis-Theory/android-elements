import com.android.build.api.variant.LibraryAndroidComponentsExtension
import com.android.build.gradle.LibraryExtension
import groovy.json.JsonSlurper
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.maven.publish)
}

evaluationDependsOn(":lib")

android {
    namespace = "com.basistheory.scan"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

abstract class PrepareScanModels : DefaultTask() {
    @get:InputFile
    abstract val manifest: RegularFileProperty

    @get:Internal
    abstract val cacheDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun prepare() {
        @Suppress("UNCHECKED_CAST")
        val models = JsonSlurper().parse(manifest.get().asFile) as Map<String, Map<String, String>>
        val output = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        val cache = cacheDir.get().asFile.apply { mkdirs() }
        for ((name, model) in models) {
            val expected = model.getValue("sha256")
            require(Regex("^[0-9a-f]{64}$").matches(expected)) { "$name: manifest digest is not a sha256 hex string" }
            val cached = cache.resolve("$expected.bin")
            val bytes = if (cached.exists()) cached.readBytes() else {
                logger.lifecycle("Downloading scan model $name from ${model.getValue("source")}")
                URI(model.getValue("source")).toURL().openStream().use { it.readBytes() }
            }
            val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            check(actual == expected) { "$name: digest $actual does not match $expected" }
            if (!cached.exists()) cached.writeBytes(bytes)
            output.resolve(model.getValue("file")).writeBytes(bytes)
        }
    }
}

val prepareScanModels = tasks.register<PrepareScanModels>("prepareScanModels") {
    manifest.set(layout.projectDirectory.file("scan-assets.json"))
    cacheDir.set(File(gradle.gradleUserHomeDir, "caches/basistheory-scan"))
    outputDir.set(layout.buildDirectory.dir("generated/scanModels"))
}

extensions.getByType<LibraryAndroidComponentsExtension>().onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(prepareScanModels, PrepareScanModels::outputDir)
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.basistheory"
                artifactId = "android-elements-scanner"
                version = project(":lib").extensions.getByType<LibraryExtension>().defaultConfig.versionName
            }
        }
    }
}

if (providers.gradleProperty("elementsVersion").isPresent) {
    configurations.configureEach {
        resolutionStrategy.dependencySubstitution {
            substitute(module("com.github.basis-theory:android-elements")).using(project(":lib"))
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)
    val elementsVersion = providers.gradleProperty("elementsVersion").orNull
    if (elementsVersion == null) api(project(":lib")) else api("com.github.basis-theory:android-elements:$elementsVersion")
    implementation(libs.androidx.appcompat)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.onnx.android)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

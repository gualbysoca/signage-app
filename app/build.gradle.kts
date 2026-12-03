import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.Yaml

buildscript {
    dependencies {
        classpath("org.yaml:snakeyaml:2.2")
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.openapi.generator)
}

abstract class PrepareOpenApiSpecTask : DefaultTask() {
    @get:InputFile
    abstract val sourceSpecFile: RegularFileProperty

    @get:OutputFile
    abstract val outputSpecFile: RegularFileProperty

    @TaskAction
    fun transform() {
        val yaml = Yaml()
        val root = sourceSpecFile.get().asFile.inputStream().use {
            yaml.load<MutableMap<String, Any?>>(it)
        }

        root["openapi"] = "3.0.3"
        root.remove("webhooks")

        // Keep only the Android TV Player endpoints + their referenced schemas so codegen stays clean & fast
        @Suppress("UNCHECKED_CAST")
        val paths = root["paths"] as? MutableMap<String, Any?>
        if (paths != null) {
            val devicePaths = paths.entries
                .filter { it.key.startsWith("/api/v1/devices") }
                .associate { it.key to it.value }
                .toMutableMap()
            paths.clear()
            paths.putAll(devicePaths)
        }

        normalizeNode(root)

        @Suppress("UNCHECKED_CAST")
        val components = root["components"] as? MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val securitySchemes = components?.get("securitySchemes") as? MutableMap<String, Any?>
        securitySchemes?.remove("AdminBearerAuth")
        @Suppress("UNCHECKED_CAST")
        val schemas = components?.get("schemas") as? MutableMap<String, Any?>

        // Ensure 64-bit byte/duration fields generate kotlin.Long (Xiaomi TV Box S has >2.14GB storage)
        val int64Keys = setOf(
            "storage_free_bytes",
            "storage_total_bytes",
            "size_bytes",
            "duration_ms",
            "duration_played_ms",
        )
        schemas?.values?.filterIsInstance<MutableMap<String, Any?>>()?.forEach { schema ->
            @Suppress("UNCHECKED_CAST")
            val props = schema["properties"] as? MutableMap<String, Any?> ?: return@forEach
            int64Keys.forEach { key ->
                @Suppress("UNCHECKED_CAST")
                val prop = props[key] as? MutableMap<String, Any?>
                if (prop != null && prop["type"] == "integer" && prop["format"] == null) {
                    prop["format"] = "int64"
                }
            }
        }

        // Ensure HeartbeatResponseDto.remote_command is nullable in Kotlin generated model
        @Suppress("UNCHECKED_CAST")
        val heartbeatResp = schemas?.get("HeartbeatResponseDto") as? MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val heartbeatReq = heartbeatResp?.get("required") as? MutableList<String>
        heartbeatReq?.remove("remote_command")

        // Ensure snapshot endpoint uses clean JSON Base64 DTO for Retrofit2 codegen
        @Suppress("UNCHECKED_CAST")
        val snapshotPath = paths?.get("/api/v1/devices/{device_id}/snapshot") as? MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val snapshotPost = snapshotPath?.get("post") as? MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val snapshotReqBody = snapshotPost?.get("requestBody") as? MutableMap<String, Any?>
        @Suppress("UNCHECKED_CAST")
        val snapshotContent = snapshotReqBody?.get("content") as? MutableMap<String, Any?>
        snapshotContent?.remove("multipart/form-data")

        val options = DumperOptions().apply {
            defaultFlowStyle = DumperOptions.FlowStyle.BLOCK
            isPrettyFlow = true
        }
        val dumper = Yaml(options)
        val outFile = outputSpecFile.get().asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(dumper.dump(root))
    }

    @Suppress("UNCHECKED_CAST")
    private fun normalizeNode(node: Any?) {
        when (node) {
            is MutableMap<*, *> -> {
                val map = node as MutableMap<String, Any?>

                // Convert OpenAPI 3.1 type arrays like [string, "null"] to OpenAPI 3.0 type + nullable
                val typeVal = map["type"]
                if (typeVal is List<*>) {
                    val nonNull = typeVal.filterIsInstance<String>().firstOrNull { it != "null" } ?: "string"
                    val hasNull = typeVal.any { it == "null" }
                    map["type"] = nonNull
                    if (hasNull) map["nullable"] = true
                } else if (typeVal == "null") {
                    map["type"] = "string"
                    map["nullable"] = true
                }

                // Convert orientation anyOf [0, 90, 180, 270] into integer
                val anyOf = map["anyOf"] as? List<*>
                if (anyOf != null && anyOf.isNotEmpty()) {
                    val allNumericEnums = anyOf.all { item ->
                        item is Map<*, *> && (item["type"] == "number" || item["type"] == "integer") && item.containsKey("enum")
                    }
                    if (allNumericEnums) {
                        map.remove("anyOf")
                        map["type"] = "integer"
                    }
                }

                // Convert allOf [$ref, { type: [object, null] }] into nullable $ref
                val allOf = map["allOf"] as? List<*>
                if (allOf != null && allOf.size == 2) {
                    val refPart = allOf.firstOrNull { it is Map<*, *> && it.containsKey("\$ref") } as? Map<String, Any?>
                    val nullPart = allOf.firstOrNull {
                        it is Map<*, *> && it["type"] is List<*> && (it["type"] as List<*>).contains("null")
                    }
                    if (refPart != null && nullPart != null) {
                        map.remove("allOf")
                        map["\$ref"] = refPart["\$ref"]
                        map["nullable"] = true
                    }
                }

                // Normalize empty schema `{}` (e.g. ApiErrorResponseDto.errors)
                if (map.isEmpty()) {
                    map["type"] = "string"
                    map["nullable"] = true
                }

                map.values.forEach { normalizeNode(it) }
            }
            is MutableList<*> -> {
                node.forEach { normalizeNode(it) }
            }
        }
    }
}

val cmsBaseUrl: String = (project.findProperty("signage.cmsBaseUrl") as String?) ?: "https://signage-dev.simpler.bo/"
val releasesBaseUrl: String = (project.findProperty("signage.releasesBaseUrl") as String?)
    ?: "https://raw.githubusercontent.com/gualbysoca/signage-app/main/releases/"

// Credenciales de firma fuera del repo (keystore.properties está en .gitignore)
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

val resolvedOpenApiSpec: File = run {
    val explicit = project.findProperty("openapiSpecPath") as String?
    val candidates = listOfNotNull(
        explicit?.let { rootProject.file(it) },
        rootProject.file("../cms/openapi.yaml"),
        rootProject.file("../signage-web/openapi.yaml"),
        file("contracts/openapi.yaml")
    )
    candidates.firstOrNull { it.exists() } ?: file("contracts/openapi.yaml")
}

val openApiOutputDir = layout.buildDirectory.dir("generated/openapi")
val preparedSpecFile = layout.buildDirectory.file("tmp/openapi/openapi-generator-ready.yaml")

val prepareOpenApiSpec by tasks.registering(PrepareOpenApiSpecTask::class) {
    sourceSpecFile.set(resolvedOpenApiSpec)
    outputSpecFile.set(preparedSpecFile)
}

openApiGenerate {
    generatorName.set("kotlin")
    library.set("jvm-retrofit2")
    inputSpec.set(preparedSpecFile.map { it.asFile.absolutePath })
    outputDir.set(openApiOutputDir.map { it.asFile.absolutePath })
    apiPackage.set("com.signage.player.generated.api")
    modelPackage.set("com.signage.player.generated.model")
    packageName.set("com.signage.player.generated")
    configOptions.set(
        mapOf(
            "serializationLibrary" to "kotlinx_serialization",
            "useCoroutines" to "true",
            "dateLibrary" to "string",
            "enumPropertyNaming" to "UPPERCASE",
            "omitGradleWrapper" to "true",
        )
    )
    typeMappings.set(
        mapOf(
            "UUID" to "kotlin.String",
            "URI" to "kotlin.String",
        )
    )
}

tasks.named("openApiGenerate") {
    dependsOn(prepareOpenApiSpec)
}

android {
    namespace = "com.signage.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.signage.player"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        buildConfigField("String", "DEFAULT_CMS_BASE_URL", "\"$cmsBaseUrl\"")
        buildConfigField("String", "RELEASES_BASE_URL", "\"$releasesBaseUrl\"")
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.tv.material3.ExperimentalTvMaterial3Api",
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets["main"].kotlin.srcDir(openApiOutputDir.map { it.dir("src/main/kotlin") })

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

tasks.named("preBuild") {
    dependsOn("openApiGenerate")
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    // Core & Compose TV
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.tv.foundation)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Media3 ExoPlayer & Coil
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)
    implementation(libs.coil.core)
    implementation(libs.coil.compose)

    // Local Persistence (Room + DataStore) & WorkManager
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    // Hilt DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // Network & Serialization (OpenAPI Retrofit2 + Kotlinx Serialization)
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.retrofit.converter.scalars)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // QR Code Generation (local offline)
    implementation(libs.zxing.core)
}

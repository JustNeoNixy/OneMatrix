import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    id("dev.kikugie.loom-back-compat")
    id("org.jetbrains.kotlin.jvm") version "2.4.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.20"
    id("net.fabricmc.fabric-loom-remap") version "1.19-SNAPSHOT" apply false
}

val modid: String = sc.properties["mod.id"]
val modname: String = sc.properties["mod.name"]
val modversion: String = sc.properties["mod.version"]
val moddescription: String = sc.properties["mod.description"]
val mcversion: String = sc.current.version
val versionrange: String = sc.properties["mod.mc_compat"]
val loaderversion: String = sc.properties["deps.fabric_loader"]
val oneconfigversion: String = sc.properties["deps.oneconfig"]
val chattingversion: String = sc.properties["deps.chatting"]
val trixnityversion: String = sc.properties["deps.trixnity"]

version = "$modversion+$mcversion"
base.archivesName = modid

val requiredJava: JavaVersion = when {
    sc.current.parsed >= "26.1" -> JavaVersion.VERSION_25
    else -> JavaVersion.VERSION_21
}

/** Newest Fabric API for this Minecraft version, read from Fabric's maven (unless deps.fabric_api is set). */
fun latestFabricApi(): String {
    sc.properties.getOrNull<String>("deps.fabric_api")?.let { return it }
    val xml = uri("https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml")
        .toURL().readText()
    return Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }
        .lastOrNull { it.endsWith("+$mcversion") }
        ?: error("No Fabric API found for Minecraft $mcversion. Set deps.fabric_api in stonecutter.properties.toml")
}

/** Newest Fabric Language Kotlin built for Kotlin 2.4 (it must match the Kotlin plugin above). */
fun latestFabricKotlin(): String {
    sc.properties.getOrNull<String>("deps.fabric_kotlin")?.let { return it }
    val xml = uri("https://maven.fabricmc.net/net/fabricmc/fabric-language-kotlin/maven-metadata.xml")
        .toURL().readText()
    return Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }
        .lastOrNull { "+kotlin.2.4." in it }
        ?: error("No Fabric Language Kotlin for Kotlin 2.4 found. Set deps.fabric_kotlin in stonecutter.properties.toml")
}

repositories {
    mavenCentral()
    google()
    maven("https://maven.fabricmc.net/") { name = "FabricMC" }
    // OneConfig and the repos its own dependencies come from (same list Chatting uses)
    maven("https://repo.polyfrost.org/releases") { name = "Polyfrost Releases" }
    maven("https://repo.polyfrost.org/snapshots") { name = "Polyfrost Snapshots" }
    maven("https://central.sonatype.com/repository/maven-snapshots") {
        name = "Sonatype Snapshots"
        content { includeGroup("net.kyori") }
    }
    maven("https://maven.cloverclient.com/releases") { content { includeGroup("pl.tomgirl") } }
    exclusiveContent {
        forRepository { maven("https://maven.terraformersmc.com/") { name = "TerraformersMC" } }
        filter { includeGroup("com.terraformersmc") }
    }
    exclusiveContent {
        forRepository { maven("https://www.cursemaven.com") { name = "CurseForge" } }
        filter { includeGroup("curse.maven") }
    }
    // OneConfig pulls hypixel-mod-api from Modrinth's maven
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
    maven("https://redirector.kotlinlang.org/maven/compose-dev") {
        name = "JetBrains Compose Dev"
        content { includeGroup("org.jetbrains.skiko") }
    }
}

/**
 * Everything in `bundle` is compiled against AND packed into the mod jar (jar-in-jar),
 * including all transitive dependencies. Kotlin itself comes from Fabric Language Kotlin.
 */
val bundle: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}
configurations.implementation { extendsFrom(bundle) }

// Ktor modules must all be the same version. Trixnity pulls in ktor-client-core;
// this makes our ktor-client-java follow whatever version that is.
dependencies.components.all {
    if (id.group == "io.ktor") belongsTo("io.ktor:ktor-virtual-platform:${id.version}")
}

// Fabric Language Kotlin ships its own kotlinx-serialization and its copy always wins at runtime.
// Our bundled json-io has to be the same release as FLK's json, otherwise it fails with
// NoClassDefFoundError (InternalJsonReaderCodePointImpl). FLK 1.14.4 ships 1.13.0.
val flkSerializationVersion = "1.13.0"
configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlinx" && requested.name.startsWith("kotlinx-serialization")) {
            useVersion(flkSerializationVersion)
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$mcversion")
    loomx.applyMojangMappings()

    modImplementation("net.fabricmc:fabric-loader:$loaderversion")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${latestFabricApi()}")
    modImplementation("net.fabricmc:fabric-language-kotlin:${latestFabricKotlin()}")
    // OneConfig is required by Chatting anyway, so players already have it installed.
    modImplementation("org.polyfrost.oneconfig:$mcversion-fabric:$oneconfigversion")

    // Chatting is only needed to compile; players install it themselves.
    // Put the jar for each Minecraft version in libs/ (see libs/README.md).
    // libs/ is in the repo root, subprojects live in versions/<mc>/. Skipped when the jar isn't there,
    // so configuring the other versions doesn't fail while you only build one of them.
    rootProject.file("libs/chatting-$chattingversion+$mcversion.jar").takeIf { it.exists() }
        ?.let { modCompileOnly(files(it)) }

    bundle(platform("de.connect2x.trixnity:trixnity-bom:$trixnityversion"))
    bundle("de.connect2x.trixnity:trixnity-client")
    bundle("de.connect2x.trixnity:trixnity-client-repository-exposed")
    bundle("de.connect2x.trixnity:trixnity-client-media-okio")
    bundle("de.connect2x.trixnity:trixnity-client-cryptodriver-vodozemac")
    bundle("io.r2dbc:r2dbc-h2:${sc.properties.get<String>("deps.r2dbc_h2")}")
    // HTTP engine based on java.net.http, no Netty/OkHttp needed. Version gets aligned (see above).
    bundle("io.ktor:ktor-client-java:${sc.properties.get<String>("deps.ktor_java")}")
}

// Groups that Minecraft, Fabric Loader or Fabric Language Kotlin already provide at runtime.
val providedGroups = setOf(
    "org.jetbrains.kotlin",
    "org.slf4j",
    "com.google.code.gson",
    "com.google.guava",
    "org.apache.logging.log4j",
    "org.ow2.asm",
    "net.fabricmc",
)

// Loom's `include` is not transitive, so add every resolved library one by one.
afterEvaluate {
    bundle.resolvedConfiguration.resolvedArtifacts
        .filter { it.moduleVersion.id.group !in providedGroups }
        .forEach { artifact ->
            val id = artifact.moduleVersion.id
            val classifier = artifact.classifier?.let { ":$it" } ?: ""
            dependencies.add("include", "${id.group}:${id.name}:${id.version}$classifier")
        }
}

java {
    targetCompatibility = requiredJava
    sourceCompatibility = requiredJava

    toolchain {
        vendor = JvmVendorSpec.ADOPTIUM
        languageVersion = JavaLanguageVersion.of(requiredJava.majorVersion)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = requiredJava.majorVersion.toInt()
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget(requiredJava.majorVersion)
        optIn.addAll(
            "kotlin.time.ExperimentalTime",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
        )
    }
}

loom {
    fabricModJsonPath = rootProject.file("src/main/resources/fabric.mod.json")

    runConfigs.all {
        preferGradleTask = true
        generateRunConfig = true
        runDirectory = rootProject.file("run")
    }
    runConfigs.remove(runConfigs["server"])
}

tasks {
    processResources {
        val props = mapOf(
            "mod_id" to modid,
            "mod_name" to modname,
            "mod_version" to modversion,
            "mod_description" to moddescription,
            "minecraft_version_range" to versionrange,
            "loader_version" to loaderversion,
            "oneconfig_version" to oneconfigversion,
            "chatting_version" to chattingversion,
        )
        inputs.properties(props)
        filesMatching("fabric.mod.json") { expand(props) }
    }

    register<Copy>("buildAndCollect") {
        group = "build"
        description = "Builds the mod jar and copies it to `build/libs/{mod version}/`"

        inputs.property("version", modversion)
        from(loomx.modJar.flatMap { it.archiveFile })
        into(rootProject.layout.buildDirectory.file("libs/$modversion"))
    }
}

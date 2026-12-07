plugins {
    id("dev.kikugie.loom-back-compat")
}

group = "gg.aurora"
version = "${sc.properties["mod.version"]}+${sc.current.version}"
base.archivesName = "ParanoiaMod"

val requiredJava: JavaVersion = if (sc.current.parsed >= "26.1") JavaVersion.VERSION_25 else JavaVersion.VERSION_21

// Mods shipped inside the jar (Jar-in-Jar): one folder per Minecraft version, they are version-specific
val bundled = rootProject.file("bundled/${sc.current.version}").listFiles { f -> f.extension == "jar" }.orEmpty().sortedBy { it.name }

dependencies {
    minecraft("com.mojang:minecraft:${sc.current.version}")
    loomx.applyMojangMappings()
    modImplementation("net.fabricmc:fabric-loader:${sc.properties["deps.fabric_loader"]}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${sc.properties["deps.fabric_api"]}")
    // MixinExtras 0.5.4 (Fabric Loader 0.19.3) plante sur nos mixins de TextureTransform : on embarque 0.5.5, Fabric prend la plus récente
    include("io.github.llamalad7:mixinextras-fabric:0.5.5")
    // WebP pictures from Modrinth (icons, galleries): TwelveMonkeys ImageIO (BSD-3, pure Java), shipped inside the jar
    for (lib in listOf("com.twelvemonkeys.imageio:imageio-webp", "com.twelvemonkeys.imageio:imageio-core", "com.twelvemonkeys.imageio:imageio-metadata",
            "com.twelvemonkeys.common:common-lang", "com.twelvemonkeys.common:common-io", "com.twelvemonkeys.common:common-image")) {
        include(implementation("$lib:3.12.0")!!)
    }
}

loom {
    runConfigs.all {
        runDirectory = rootProject.file("run")
    }
    // dev only: -PhotAgent=<paranoia-agent.jar> runs the client with the Paranoia Dynamic Runtime's agent (hot mods tests)
    runs.named("client") {
        if (project.hasProperty("hotAgent")) vmArg("-javaagent:${project.property("hotAgent")}")
        // dev only: -PdevProps="-Daurora.modshot=true ..." passes system properties to the dev client
        project.findProperty("devProps")?.toString()?.split(' ')?.filter { it.isNotBlank() }?.forEach { vmArg(it) }
    }
}

java {
    sourceCompatibility = requiredJava
    targetCompatibility = requiredJava
    toolchain.languageVersion = JavaLanguageVersion.of(requiredJava.majorVersion)
}

tasks {
    withType<JavaCompile>().configureEach {
        options.release = requiredJava.majorVersion.toInt()
        options.encoding = "UTF-8"
    }

    processResources {
        val props = mapOf(
            "version" to project.version.toString(),
            "minecraft" to sc.properties["mod.mc_compat"],
            "java" to requiredJava.majorVersion,
        )
        props.forEach { (k, v) -> inputs.property(k, v) }
        val jars = bundled.joinToString(", ") { "{\"file\": \"META-INF/jars/${it.name}\"}" }
        inputs.property("jars", jars)
        filesMatching("fabric.mod.json") {
            expand(props)
            filter { it.replace("\"jars\": []", "\"jars\": [$jars]") }
        }
        from(bundled) { into("META-INF/jars") }
        // empreinte du commit : tools/install.sh refuse un jar qui ne contient pas celui déjà installé
        val commit = providers.exec { commandLine("git", "rev-parse", "HEAD"); isIgnoreExitValue = true }
            .standardOutput.asText.map { it.trim() }
        inputs.property("commit", commit)
        doLast { destinationDir.resolve("paranoia-build.txt").writeText(commit.get()) }
    }
}

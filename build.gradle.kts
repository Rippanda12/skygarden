plugins {
    id("net.fabricmc.fabric-loom") version "1.19-SNAPSHOT"
}

version = "${property("mod_version")}+${property("minecraft_version")}"
base.archivesName = property("mod_id") as String

repositories {
    mavenCentral()
    exclusiveContent {
        forRepository { maven("https://api.modrinth.com/maven") { name = "Modrinth" } }
        filter { includeGroup("maven.modrinth") }
    }
}

dependencies {
    compileOnly("maven.modrinth:pf-emi:2.0.0+26.2+fabric")
    compileOnly("maven.modrinth:modmenu:20.0.4")
    minecraft("com.mojang:minecraft:${property("minecraft_version")}")
    implementation("net.fabricmc:fabric-loader:${property("loader_version")}")
    implementation("net.fabricmc.fabric-api:fabric-api:${property("fabric_api_version")}")

    // Greenhouse solver: CP-SAT, ported from SkyShards-Solver (AGPL-3.0). OR-Tools itself (Java API and
    // every platform's natives) comes from the separate "ortools" library mod at runtime.
    implementation("com.google.ortools:ortools-java:9.15.6755")
    // Natives for tests and solverCli on this machine only.
    runtimeOnly("com.google.ortools:ortools-${property("ortools_dev_platform")}:9.15.6755")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    runConfigs.all { runDir = "run" }
}

java {
    toolchain { languageVersion = JavaLanguageVersion.of(25) }
}

tasks.processResources {
    val props = mapOf("version" to project.version.toString(), "minecraft" to project.property("minecraft_version").toString())
    inputs.properties(props)
    filesMatching("fabric.mod.json") { expand(props) }
    from("LICENSE") { rename { "LICENSE_skygarden" } }
}

// Runs the ported solver on a SkyShards request file: ./gradlew solverCli --args="request.json [seconds]"
tasks.register<JavaExec>("solverCli") {
    classpath = sourceSets["main"].runtimeClasspath
    mainClass = "dev.rippanda12.skygarden.solver.SolverCli"
}

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

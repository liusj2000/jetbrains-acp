plugins { java }

group = "com.agentport"
version = "0.4.1-legacy.4"

// Keep the upstream Kotlin sources for forward ports. Only the selected backport
// is packaged here. Gradle's java plugin does not impose a minimum IDEA version.
sourceSets {
    main { java.setSrcDirs(listOf("src/legacy/java")) }
    test { java.setSrcDirs(listOf("src/legacyTest/java")) }
}

repositories {
    maven {
        url = uri("https://www.jetbrains.com/intellij-repository/releases")
        metadataSources { artifact() }
        content { includeGroup("com.jetbrains.intellij.idea") }
    }
    mavenCentral()
}

fun platform(version: String, local: String, suffix: String): FileCollection {
    val home = providers.gradleProperty(local).orNull
    if (home != null) return fileTree(file(home).resolve("lib")) { include("*.jar") }

    val archive = configurations.create("ideaSdk$suffix") { isTransitive = false }
    dependencies.add(archive.name, "com.jetbrains.intellij.idea:ideaIC:$version@zip")
    val extract = tasks.register<Sync>("unpackIdea$suffix") {
        from({ zipTree(archive.singleFile) }) { include("lib/*.jar") }
        into(layout.buildDirectory.dir("idea$suffix"))
    }
    return files(extract).asFileTree.matching { include("lib/*.jar") }
}

val targetJava = providers.gradleProperty("targetJava").orElse("11").get().toInt()
require(targetJava == 11 || targetJava == 17) { "Use -PtargetJava=11 or -PtargetJava=17" }
val buildNumber = if (targetJava == 11) "213" else "233"
val sdkVersion = if (targetJava == 11) "2021.3" else "2023.3"
layout.buildDirectory.set(layout.projectDirectory.dir("build/jdk$targetJava"))

val sdk = platform(sdkVersion, "idea" + buildNumber + "Home", buildNumber)

dependencies {
    compileOnly(sdk)
    // At runtime use the Gson provided by the IDE, as in upstream RegistryClient.
    testImplementation(sdk)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(targetJava)
    options.compilerArgs.add("-proc:none")
}

tasks.processResources {
    inputs.property("buildNumber", buildNumber)
    filesMatching("META-INF/plugin.xml") {
        filter { line -> line.replace("@BUILD@", buildNumber) }
    }
}

val protocolTest by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.agentport.jetbrains.ProtocolCheck")
    systemProperty("file.encoding", "UTF-8")
}

tasks.test { dependsOn(protocolTest) }

val buildPlugin by tasks.registering(Zip::class) {
    dependsOn(tasks.jar, tasks.test)
    from(tasks.jar) { into("AgentPort/lib") }
    archiveFileName.set("AgentPort-IDEA-$sdkVersion-jdk$targetJava-${project.version}.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
}

tasks.register<JavaExec>("probeOpenCode") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("com.agentport.jetbrains.OpenCodeProbe")
    args(providers.gradleProperty("opencode").orElse("").get())
}

// CI publishes the archive it tested. Avoid timestamp-only differences on rebuild.
tasks.withType<AbstractArchiveTask>().configureEach {
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// Build the Paper plugin with its public source notice and AGPLv3 terms.
// Started on its own, with java -jar HEL-NoMobGriefing-<version>.jar mcp, the same jar connects an AI assistant
// to the running plugin. That program (ToolMcp) uses the JDK alone, as Paper is not there then.
plugins {
    java
}

group = "io.github.dragonswithin"
// processResources writes it into plugin.yml, and README.md names the jar with it.
version = "3.2.0-paper26.3"

val paperApiVersion = "26.3.build.157-beta"
val pluginVersion = project.version.toString()

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApiVersion")

    testImplementation("io.papermc.paper:paper-api:$paperApiVersion")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.processResources {
    filteringCharset = "UTF-8"
    inputs.property("version", pluginVersion)
    filesMatching("plugin.yml") {
        expand("version" to pluginVersion)
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.jar {
    archiveBaseName.set("HEL-NoMobGriefing")
    manifest.attributes("Main-Class" to "io.github.dragonswithin.nomobgriefing.tools.ToolMcp")
    from(files("LICENSE", "NOTICE")) { into("META-INF") }
}

plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.serialization") version "2.3.21"
    `maven-publish`
}

repositories {
    mavenCentral()
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    withSourcesJar()
    withJavadocJar()
}

kotlin {
    jvmToolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        freeCompilerArgs.add("-Xjvm-default=all")
    }
}

tasks.withType<JavaCompile>().configureEach {
    sourceCompatibility = JavaVersion.VERSION_11.toString()
    targetCompatibility = JavaVersion.VERSION_11.toString()
}

dependencies {
    // Kotlin MCP SDK
    api("io.modelcontextprotocol:kotlin-sdk-core:0.12.0")
    api("io.modelcontextprotocol:kotlin-sdk-server:0.12.0")
    api("io.modelcontextprotocol:kotlin-sdk-client:0.12.0")

    // kotlinx
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.1")

    // Test
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
}

tasks.test {
    useJUnitPlatform()
}

// ── Publishing ──

val projectGroup = project.group.toString()
val projectVersion = project.version.toString()

publishing {
    publications {
        create<MavenPublication>("maven") {
            from(components["java"])
            groupId = projectGroup
            artifactId = "mcp-fte-kotlin"
            version = projectVersion

            pom {
                name.set("mcp-fte-kotlin")
                description.set("MCP File Transfer Extension — chunk-based file transfers between MCP servers. Server extension + Client orchestrator.")
                url.set("https://github.com/ChineseAStar/mcp-fte-kotlin")

                licenses {
                    license {
                        name.set("MIT License")
                        url.set("https://opensource.org/licenses/MIT")
                    }
                }
                developers {
                    developer {
                        id.set("chineseastar")
                        name.set("Chinese Astar")
                    }
                }
                scm {
                    connection.set("scm:git:git://github.com/ChineseAStar/mcp-fte-kotlin.git")
                    developerConnection.set("scm:git:ssh://github.com/ChineseAStar/mcp-fte-kotlin.git")
                    url.set("https://github.com/ChineseAStar/mcp-fte-kotlin")
                }
            }
        }
    }
}

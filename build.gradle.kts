import java.net.URI

plugins {
    id("java-library")
    alias(libs.plugins.run.paper)
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

val paperJar = rootProject.file("run/paper-26.2-129.jar")
if (!paperJar.exists()) {
    paperJar.parentFile.mkdirs()
    val url = "https://api.papermc.io/v2/projects/paper/versions/26.2/builds/129/downloads/paper-26.2-129.jar"
    URI(url).toURL().openStream().use { input ->
        paperJar.outputStream().use { output -> input.copyTo(output) }
    }
}

dependencies {
    //compileOnly(zipTree(rootProject.file("run/paper-26.2-129.jar")))
    compileOnly(zipTree(paperJar))

    compileOnly("com.google.guava:guava:33.0.0-jre")
    compileOnly("org.jetbrains:annotations:24.1.0")
    compileOnly("net.kyori:adventure-api:4.17.0")
    compileOnly("com.mojang:brigadier:1.0.18")
    compileOnly("org.joml:joml:1.10.5")

    compileOnly(fileTree("libs") { include("*.jar") })
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks {
    compileJava {
        options.compilerArgs.add("-Xlint:none")
    }

    runServer {
        minecraftVersion("26.2")
        serverJar(rootProject.file("run/paper-26.2-129.jar"))
        jvmArgs("-Xms2G", "-Xmx2G")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("paper-plugin.yml") {
            expand(props)
        }
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}
plugins {
    java
}

group = "de.joja"
version = "1.0.0"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    // Both plugins are proprietary jars from the server's plugins folder (not committed, see .gitignore).
    compileOnly(files("libs/AxGraves-1.32.2.jar"))
    compileOnly(files("libs/HeadDrop-Free-26.6.jar"))
}

tasks {
    compileJava {
        options.encoding = "UTF-8"
        options.release.set(25)
    }
    processResources {
        val props = mapOf("version" to project.version)
        inputs.properties(props)
        filesMatching("paper-plugin.yml") { expand(props) }
    }
}

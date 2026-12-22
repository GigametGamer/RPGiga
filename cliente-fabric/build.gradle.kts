plugins {
    id("net.fabricmc.fabric-loom") version "1.17.21"
}

group = "io.github.gigametgamer"
version = "1.0.0"

dependencies {
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.170.0+26.3")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(25))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

// As mesmas texturas do plugin, para a aba funcionar mesmo sem aceitar o resource pack.
tasks.processResources {
    from("../src/main/resources/pack") { include("assets/**") }
}

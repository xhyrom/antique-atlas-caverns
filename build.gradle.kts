import org.gradle.api.tasks.compile.JavaCompile

plugins {
    java
    id("fabric-loom") version "1.13.6"
}

group = "dev.xhyrom.caverns"
version = "0.3.1+1.21.1"

base {
    archivesName.set("antique_atlas_caverns")
}

repositories {
    maven("https://repo.sleeping.town/")
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:1.21.1")
    mappings("net.fabricmc:yarn:1.21.1+build.3:v2")
    modImplementation("net.fabricmc:fabric-loader:0.16.14")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.115.6+1.21.1")
    modImplementation("folk.sisby:antique-atlas:3.1.2+1.21")
    modImplementation("folk.sisby:surveyor:1.1.2+1.21")
    implementation("folk.sisby:kaleido-config:0.3.3+1.3.2")

    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

loom {
    mods {
        register("antique_atlas_caverns") {
            sourceSet(sourceSets["main"])
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(17)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.jar {
    from("LICENSE")
}

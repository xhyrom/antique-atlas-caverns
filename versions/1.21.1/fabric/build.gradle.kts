import org.gradle.api.plugins.ExtraPropertiesExtension

plugins {
    id("fabric-loom")
}

@Suppress("UNCHECKED_CAST")
val cavernsTargets = gradle.extensions.getByType(ExtraPropertiesExtension::class.java)
    .get("cavernsTargets") as List<Map<String, Any?>>
val minecraft = "1.21.1"
val loader = "fabric"
val target = cavernsTargets.first { it["minecraft"] == minecraft && it["loader"] == loader }

base {
    archivesName.set("antique_atlas_caverns_fabric")
}

version = "0.1.0+$minecraft"
group = rootProject.group

repositories {
    maven("https://repo.sleeping.town/")
    mavenCentral()
}

sourceSets {
    main {
        java.srcDir(rootProject.file("versions/$minecraft/shared/src/main/java"))
        resources.srcDir(rootProject.file("versions/$minecraft/shared/src/main/resources"))
    }
}

loom {
    mods {
        register("antique_atlas_caverns") {
            sourceSet(sourceSets["main"])
        }
    }
}

dependencies {
    minecraft("com.mojang:minecraft:$minecraft")
    mappings("net.fabricmc:yarn:${target["yarn"]}:v2")
    modImplementation("net.fabricmc:fabric-loader:${target["loaderVersion"]}")
    modImplementation("net.fabricmc.fabric-api:fabric-api:${target["fabricApi"]}")
    modImplementation("folk.sisby:antique-atlas:${target["antiqueAtlas"]}")
    modImplementation("folk.sisby:surveyor:${target["surveyor"]}")
    implementation("folk.sisby:kaleido-config:${target["kaleidoConfig"]}")
    implementation(project(":libs:core"))
    include(project(":libs:core"))
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("fabric.mod.json") {
        expand("version" to project.version)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.jar {
    from(rootProject.file("LICENSE"))
}

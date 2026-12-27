import groovy.json.JsonSlurper
import org.gradle.api.plugins.ExtraPropertiesExtension

pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        maven("https://repo.sleeping.town/")
    }
}

rootProject.name = "antique-atlas-caverns"

@Suppress("UNCHECKED_CAST")
val cavernsTargets = JsonSlurper().parse(file("gradle/targets.json")) as List<Map<String, Any?>>
gradle.extensions.getByType(ExtraPropertiesExtension::class.java).set("cavernsTargets", cavernsTargets)

include(":libs:core")
include(":targets")
project(":targets").projectDir = file("versions")

for (target in cavernsTargets) {
    val minecraft = target["minecraft"] as String
    val loader = target["loader"] as String
    val projectPath = ":targets:$minecraft-$loader"
    include(projectPath)
    project(projectPath).projectDir = file("versions/$minecraft/$loader")
}

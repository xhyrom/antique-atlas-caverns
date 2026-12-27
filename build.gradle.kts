import org.gradle.api.tasks.compile.JavaCompile

plugins {
    java
    id("fabric-loom") version "1.13.6" apply false
}

group = "dev.xhyrom.caverns"
version = "0.1.0"

allprojects {
    group = rootProject.group
}

subprojects {
    version = rootProject.version

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(17)
    }
}

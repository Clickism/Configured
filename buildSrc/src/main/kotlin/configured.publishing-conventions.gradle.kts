/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import java.util.concurrent.Callable

plugins {
    `maven-publish`
    signing
}

val mavenJava = publishing.publications.create<MavenPublication>("mavenJava") {
    pom {
        url.set("https://github.com/Clickism/Configured")
        licenses {
            license {
                name.set("GNU General Public License v3.0")
                url.set("https://www.gnu.org/licenses/gpl-3.0.html")
            }
        }
        developers {
            developer {
                id.set("Clickism")
                name.set("Clickism")
                email.set("dev@clickism.de")
            }
        }
        scm {
            connection.set("scm:git:git://github.com/Clickism/Configured.git")
            developerConnection.set("scm:git:ssh://github.com/Clickism/Configured.git")
            url.set("https://github.com/Clickism/Configured")
        }
    }
}

plugins.withId("java") {
    mavenJava.from(components["java"])
}

val configuredPublishing = extensions.create(
    "configuredPublishing",
    ConfiguredPublishingExtension::class.java,
    project,
    mavenJava
)

mavenJava.pom {
    name.set(configuredPublishing.name)
    description.set(configuredPublishing.description)
}

signing {
    setRequired(Callable {
        gradle.taskGraph.allTasks.any {
            it.name.startsWith("publish") && !it.name.endsWith("ToMavenLocal")
        }
    })
    sign(mavenJava)
}

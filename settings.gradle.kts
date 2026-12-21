pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository {
                ivy {
                    name = "GlimtFfmpeg"
                    url = uri("https://github.com/linusbjorklund/matinee-ffmpeg/releases/download")
                    patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
                    metadataSources { artifact() }
                }
            }
            filter { includeGroup("io.github.linusbjorklund.glimt") }
        }
    }
}
rootProject.name = "LumaTV"
include(":app")

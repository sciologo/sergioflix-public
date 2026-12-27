pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Videoteca"
include(":app")

// El mando tiene su propio certificado y se compila solo bajo pedido.
if (providers.gradleProperty("luna").isPresent) include(":luna")

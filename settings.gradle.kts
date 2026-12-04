rootProject.name = "efsp"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

include(":backend")
include(":funder-simulator")

project(":funder-simulator").projectDir = file("services/funder-simulator")

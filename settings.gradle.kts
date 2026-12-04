rootProject.name = "efsp"

include(":backend")
include(":funder-simulator")

project(":funder-simulator").projectDir = file("services/funder-simulator")

// Huella's control: a connection on this machine only, through which the command line and the MCP server run scripts
// in a running app. An app that includes Huella opens it with Control.start; the agent with its control option.
plugins {
    id("huella-java-library")
}

description = "Huella's control: lets huella --attach run scripts in a running JavaFX app, from this machine only."

dependencies {
    implementation(project(":huella"))
}

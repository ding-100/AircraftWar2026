plugins {
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass = "edu.hitsz.aircraftwar.server.GameServer"
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
}

dependencies {
    implementation(project(":protocol"))
    runtimeOnly("org.xerial:sqlite-jdbc:3.50.3.0")
    testImplementation("junit:junit:4.13.2")
}

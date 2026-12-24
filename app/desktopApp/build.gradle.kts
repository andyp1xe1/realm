// The desktop app: the shared screens in a window, released as an AppImage and a jar.
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.reload.gradle.ComposeHotRun
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    sourceSets["main"].kotlin.srcDir("../jvmCommon")
}

val realmVersion: String? = providers.gradleProperty("realm.version").orNull

tasks.processResources {
    inputs.property("version", realmVersion.orEmpty())
    if (realmVersion != null) from(resources.text.fromString(realmVersion)) { into("realm").rename { "version" } }
}

/** This computer's name among the platforms FFmpeg is built for, as in linux-x86_64. */
val nativePlatform: String = run {
    val os = System.getProperty("os.name").lowercase()
    val arm = System.getProperty("os.arch") in setOf("aarch64", "arm64")
    val system = if ("mac" in os) {
        "macosx"
    } else if ("win" in os) {
        "windows"
    } else {
        "linux"
    }
    "$system-${if (arm) "arm64" else "x86_64"}"
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ffmpeg)
    runtimeOnly(variantOf(libs.ffmpeg) { classifier(nativePlatform) })
    runtimeOnly(variantOf(libs.javacpp) { classifier(nativePlatform) })
    runtimeOnly(libs.slf4j.simple)
    testImplementation(project(":fixtures"))
    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.navigationevent.compose)
}

compose.desktop {
    application {
        mainClass = "realm.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.AppImage)
            packageName = "realm"
            packageVersion = realmVersion ?: "0.1.0"
            modules("java.desktop", "java.management", "jdk.unsupported")
            linux { iconFile.set(file("packaging/realm.png")) }
        }
    }
}

tasks.withType<JavaExec>().matching { it.name == "run" }.configureEach {
    System.getenv("REALM_LOG")?.let { systemProperty("org.slf4j.simpleLogger.defaultLogLevel", it) }
}

tasks.withType<ComposeHotRun>().configureEach {
    mainClass.set("realm.desktop.MainKt")
    isAutoReloadEnabled.set(true)
}
tasks.register("dev") {
    group = "application"
    description = "Run the desktop app with hot reload (recompiles and reloads on save)"
    dependsOn("hotRun")
}

tasks.withType<Test>().configureEach { systemProperty("java.awt.headless", "true") }

tasks.register<JavaExec>("preview") {
    systemProperty("java.awt.headless", "true")
    group = "verification"
    description = "Render the screens with fake data into build/preview, and check each filmstrip"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("realm.desktop.PreviewKt")
    args(layout.buildDirectory.dir("preview").get().asFile.path)
    maxHeapSize = "1536m"
}

fun JavaExec.lab() {
    group = "verification"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("realm.desktop.lab.LabKt")
    systemProperty("realm.worker", rootDir.resolve("../worker").path)
    systemProperty("realm.lab", layout.buildDirectory.dir("lab").get().asFile.path)
    maxHeapSize = "1536m"
}

tasks.register<JavaExec>("lab") {
    description = "Open the app on fakes, with every install, update and onboarding scenario to pick from: --args=<scenario> opens one"
    lab()
}

tasks.register<JavaExec>("labSheets") {
    description = "Walk the lab's scenarios and draw each as a contact sheet into build/lab; --args names the scenarios to walk"
    lab()
    systemProperty("realm.lab.mode", "sheets")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("labCrawl") {
    description =
        "Try every control on the lab's screens, failing on those that do nothing and dialogs that can't be left; --args names the scenarios to crawl"
    lab()
    systemProperty("realm.lab.mode", "crawl")
    systemProperty("java.awt.headless", "true")
}

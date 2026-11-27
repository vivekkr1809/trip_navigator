import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.junit)
}

// Regenerates docs/templates/trip-template.txt and .docx from the Markdown template,
// so the three formats never drift apart. Run: ./gradlew :parser:generateTemplates
tasks.register<JavaExec>("generateTemplates") {
    group = "templates"
    description = "Generate txt and docx trip templates from the Markdown sources."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.tripnavigator.parser.template.TemplateFormatsKt")
    args(rootProject.file("docs/templates").absolutePath)
}

tasks.test {
    systemProperty("templatesDir", rootProject.file("docs/templates").absolutePath)
}

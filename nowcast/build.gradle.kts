plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

// Scores the forecaster against real frames: ./gradlew :nowcast:backtest -Pframes=<dir>
tasks.register<JavaExec>("backtest") {
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.rainapp.nowcast.BacktestKt")
    args((project.findProperty("frames") as String?) ?: "frames")
    maxHeapSize = "2g"
}

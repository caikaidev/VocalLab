plugins {
    kotlin("multiplatform") version libs.versions.kotlin.get()
}

kotlin {
    jvm()
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "PracticeKit"
            isStatic = true
        }
    }
    sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
}

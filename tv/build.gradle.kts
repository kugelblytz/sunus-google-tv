plugins { id("com.android.application") }

// Reuse the four original Java files only. The phone UI, Kotlin services,
// grantSelf, network scanner and unrelated features never enter this APK.
val shared = layout.buildDirectory.dir("generated/sunus").get().asFile
val importSunus = tasks.register<Sync>("importSunus") {
    into(shared)
    from("../app/src/main/java") {
        include("de/tomkainz/sonoslive/adb/AdbKeyManager.java", "de/tomkainz/sonoslive/shell/*.java")
        into("java")
    }
    from("../app/src/main/res") {
        include("drawable-*/logo_mark.png", "drawable-*/tv_banner.png", "drawable-*/ic_stat_logo.png")
        into("res")
    }
    from("../app/src/main/assets/licenses") { into("assets/licenses") }
}

android {
    namespace = "de.kugelblytz.sunustv"
    compileSdk = 37
    defaultConfig {
        applicationId = "de.kugelblytz.sunustv.test2"
        minSdk = 33
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.1-test"
    }
    sourceSets["main"].apply {
        java.srcDir(shared.resolve("java"))
        res.srcDir(shared.resolve("res"))
        assets.srcDir(shared.resolve("assets"))
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes["release"].isMinifyEnabled = false
    packaging.resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
}
tasks.named("preBuild").configure { dependsOn(importSunus) }

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("com.github.MuntashirAkon:sun-security-android:1.1")
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:6.2")
}

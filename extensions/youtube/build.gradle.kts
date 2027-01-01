extension {
    name = "extensions/youtube.mpe"
}

dependencies {
    // Supplied by the official bundle when the add-on settings are available.
    compileOnly(libs.morphe.extensions.library)
    testImplementation(libs.junit)
}

android {
    namespace = "app.template.extension.youtube"
}

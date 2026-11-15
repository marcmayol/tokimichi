plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

// El fabricante: lee una copia de Tokimichi y fabrica la película (FFmpeg) y el álbum (Typst).
// Primero corre en los PC de Marc; en la fase 4 irá en una imagen Docker.
kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":montaje"))
    implementation(libs.coroutines.core)
}

application {
    mainClass.set("com.marcmayol.tokimichi.render.MainKt")
    applicationName = "tokimichi-render"
    // La consola de Windows no es UTF-8 por defecto: sin esto, las tildes salen rotas.
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8")
}

pluginManagement {
    repositories {
        google()
        mavenCentral()
        // Maven Central 偶尔对 GitHub Actions 限流/超时，GCS 镜像兜底
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Maven Central 偶尔对 GitHub Actions 限流/超时，GCS 镜像兜底
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        // 官方 sherpa-onnx Android AAR 仅从 GitHub Releases 解析，限定 group 避免污染其他依赖查找
        ivy("https://github.com/k2-fsa/sherpa-onnx/releases/download/") {
            patternLayout {
                artifact("v[revision]/[artifact]-[revision].[ext]")
            }
            metadataSources {
                artifact()
            }
            content {
                includeGroup("com.k2fsa.sherpa")
            }
        }
    }
}
rootProject.name = "Mika"
include(":core", ":app")

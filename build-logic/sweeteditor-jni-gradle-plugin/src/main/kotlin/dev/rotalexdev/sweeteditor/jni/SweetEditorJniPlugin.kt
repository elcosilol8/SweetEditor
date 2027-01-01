package dev.rotalexdev.sweeteditor.jni

import dev.rotalexdev.sweeteditor.jni.model.HostPlatform
import dev.rotalexdev.sweeteditor.jni.utils.configureAndroid
import dev.rotalexdev.sweeteditor.jni.utils.configureJvm
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

class SweetEditorJniPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        val extension = project.extensions.create(
            "sweetEditorJni",
            SweetEditorJniExtension::class.java,
        )
        val host = HostPlatform.current()

        project.plugins.withId("org.jetbrains.kotlin.multiplatform") {
            val kotlin = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            project.afterEvaluate {
                kotlin.targets
                    .filter { it.platformType == KotlinPlatformType.jvm }
                    .forEach { target -> configureJvm(project, kotlin, target.name, extension, host) }
            }
            configureAndroid(project, extension, host)
        }

    }

}
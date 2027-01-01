package dev.rotalexdev.sweeteditor.jni.utils

import dev.rotalexdev.sweeteditor.jni.SweetEditorJniExtension
import dev.rotalexdev.sweeteditor.jni.model.HostPlatform
import dev.rotalexdev.sweeteditor.jni.model.JniClassifier
import dev.rotalexdev.sweeteditor.jni.model.JniTarget
import dev.rotalexdev.sweeteditor.jni.task.CmakeBuildTask
import dev.rotalexdev.sweeteditor.jni.task.MergeJvmJniLibsTask
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

internal fun configureJvm(
    project: Project,
    kotlin: KotlinMultiplatformExtension,
    targetName: String,
    extension: SweetEditorJniExtension,
    host: HostPlatform,
) {
    val platformFile = project.file(extension.jvm.cmakeLists.get())
    val commonFile = project.file(extension.common.cmakeLists.get())

    val cmakeSourceDir = when {
        platformFile.isFile -> platformFile.parentFile
        commonFile.isFile -> commonFile.parentFile
        else -> return
    }

    val desktopClassifiers = listOf(
        JniClassifier.LINUX_X86_64,
        JniClassifier.LINUX_AARCH64,
        JniClassifier.MACOS_X86_64,
        JniClassifier.MACOS_AARCH64,
        JniClassifier.WINDOWS_X86_64,
    ).filter(host::canBuild)

    if (desktopClassifiers.isEmpty()) return

    val mergeJvmLibsTask = project.tasks.register(
        "mergeSweetEditorJvmJniLibs",
        MergeJvmJniLibsTask::class.java,
    ) {
        group = "sweeteditor-jni"
        description = "Merge Desktop JNI libraries into the JVM resources directory."
        outputDirectory.set(
            project.layout.buildDirectory.dir("generated/sweeteditor-jni/jvm/resources")
        )
    }

    desktopClassifiers.forEach { classifier ->
        val taskNameSuffix = classifier.name.split('_').joinToString("") { part ->
            part.lowercase().replaceFirstChar { it.uppercase() }
        }

        val compileTask = project.tasks.register(
            "compileCmakeJvm$taskNameSuffix",
            CmakeBuildTask::class.java,
        ) {
            group = "sweeteditor-jni"
            description = "Build JNI libraries for Desktop using CMake (${classifier.id})\n"


            sourceDir.set(cmakeSourceDir)
            if (commonFile.parentFile.isDirectory) commonSourceDir.set(commonFile.parentFile)
            cmakeArgs.set(project.provider { JniTarget.create( project, classifier, extension).cmakeArgs })
            libraryExtension.set(classifier.libraryExtension)
            workingDir.set(
                project.layout.buildDirectory.dir("intermediates/sweeteditor-jni/cmake/jvm/${classifier.id}")
            )
            outputDirectory.set(
                project.layout.buildDirectory.dir("intermediates/sweeteditor-jni/jvm/${classifier.id}")
            )
        }

        mergeJvmLibsTask.configure {
            compiledLibraries.from(compileTask.flatMap { it.outputDirectory })
        }
    }

    kotlin.sourceSets.matching { it.name == "${targetName}Main" }.configureEach {
        resources.srcDir(mergeJvmLibsTask.flatMap { it.outputDirectory })
    }
}
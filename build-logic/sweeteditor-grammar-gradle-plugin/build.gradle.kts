import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
	`kotlin-dsl`
}

gradlePlugin {
	plugins {
		create("sweetEditorGrammars") {
			id = "dev.rotalexdev.sweeteditor.grammars"
			implementationClass = "dev.rotalexdev.sweeteditor.grammars.SweetEditorGrammarsPlugin"
			displayName = "SweetEditor Grammars"
			description = "Validates TextMate grammars and lexer definitions at build time " +
				"and generates a typed registry plus grammar resources."
		}
	}
}

java {
	sourceCompatibility = JavaVersion.VERSION_17
	targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
	jvmToolchain(17)
	compilerOptions {
		apiVersion.set(KotlinVersion.KOTLIN_2_4)
		languageVersion.set(KotlinVersion.KOTLIN_2_4)
	}
}

dependencies {
	compileOnly(gradleApi())
	compileOnly(rootLibs.kotlin.gradlePlugin)

	testImplementation(gradleTestKit())
	testImplementation(kotlin("test"))
	testImplementation("org.junit.jupiter:junit-jupiter-api:6.1.3")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.named<Test>("test") {
	useJUnitPlatform()
	javaLauncher.set(javaToolchains.launcherFor {
		languageVersion.set(JavaLanguageVersion.of(17))
	})
}

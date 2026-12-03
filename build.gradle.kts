import com.diffplug.gradle.spotless.SpotlessExtension
import com.diffplug.spotless.java.GoogleJavaFormatStep

plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    id("com.diffplug.spotless") version "8.12.0"
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.spring") version "2.5.0"
}

group = "com.gateway.llm"
version = "0.0.1-SNAPSHOT"
description = "llm-gateway"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(26)
    }
}

repositories {
    mavenCentral()
}

allprojects {
    group = "com.sanwenyukaochi"
    version = "0.0.1-SNAPSHOT"
    pluginManager.apply("com.diffplug.spotless")

    pluginManager.withPlugin("com.diffplug.spotless") {
        extensions.configure<SpotlessExtension> {
            encoding("UTF-8")

            java {
                target("**/*.java")
                forbidWildcardImports()
                forbidModuleImports()
                googleJavaFormat(GoogleJavaFormatStep.defaultVersion())
                    .aosp()
                    .reflowLongStrings(false)
                    .formatJavadoc(true)
                    .reorderImports(true)
                    .groupArtifact(GoogleJavaFormatStep.defaultGroupArtifact())
                importOrder()
                removeUnusedImports()
                formatAnnotations()
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            yaml {
                target("**/*.yaml")
                prettier()
                    .config(
                        mapOf(
                            "parser" to "yaml",
                            "tabWidth" to 2,
                            "useTabs" to false,
                            "printWidth" to 120,
                            "proseWrap" to "preserve",
                            "singleQuote" to false,
                            "bracketSpacing" to true,
                        ),
                    )
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            kotlin {
                target("**/*.kt")
                ktlint()
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            kotlinGradle {
                target("**/*.gradle.kts")
                ktlint()
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            gherkin {
                target("**/*.feature")
                gherkinUtils()
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            toml {
                target("**/*.toml")
                versionCatalog()
                    .stripQuotedKeys(true)
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }

            json {
                target("**/*.json")
                gson()
                    .indentWithSpaces(4)
                    .sortByKeys()
                    .escapeHtml()
                trimTrailingWhitespace()
                endWithNewline()
                toggleOffOn()
            }
        }
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // implementation("org.springframework.boot:spring-boot-starter")
    // implementation("org.springframework.boot:spring-boot-starter-webflux")
    // implementation("org.springframework.boot:spring-boot-starter-actuator")
    // implementation("org.springframework.boot:spring-boot-starter-validation")
    // implementation("org.springframework.boot:spring-boot-starter-cache")
    // implementation("org.springframework.boot:spring-boot-starter-security")

    // implementation("io.github.resilience4j:resilience4j-spring-boot4:2.4.0")
    // implementation("io.github.resilience4j:resilience4j-reactor:2.4.0")

    // implementation("org.springframework.boot:spring-boot-starter-data-redis-reactive")

    // runtimeOnly("io.micrometer:micrometer-registry-prometheus")

    // compileOnly("org.projectlombok:lombok:1.18.46")
    // annotationProcessor("org.projectlombok:lombok:1.18.46")

    // testImplementation("org.springframework.boot:spring-boot-starter-test")
    // testImplementation("org.springframework.security:spring-security-test")
    // testImplementation("io.projectreactor:reactor-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation(kotlin("test"))
}

tasks.withType<Test> {
    useJUnitPlatform()
}

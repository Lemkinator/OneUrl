/*
 * Copyright 2023-2026 Leonard Lemke
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("""com\.android.*""")
                includeGroupByRegex("""com\.google.*""")
                includeGroupByRegex("""androidx.*""")
            }
        }
        mavenCentral()
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter {
                includeGroupAndSubgroups("org.gradle.toolchains")
                includeGroup("com.mikepenz.aboutlibraries.plugin")
            }
        }
        exclusiveContent {
            forRepository {
                maven("https://maven.pkg.github.com/lemkinator/common-utils") {
                    credentials {
                        username = providers.gradleProperty("ghUsername").orElse(providers.environmentVariable("GH_USERNAME")).get()
                        password = providers.gradleProperty("ghAccessToken").orElse(providers.environmentVariable("GH_ACCESS_TOKEN")).get()
                    }
                }
            }
            filter {
                includeGroupAndSubgroups("io.github.lemkinator")
            }
        }
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google {
            content {
                includeGroupByRegex("""com\.android.*""")
                includeGroupByRegex("""com\.google.*""")
                includeGroupByRegex("""androidx.*""")
            }
        }
        mavenCentral()
        exclusiveContent {
            forRepository {
                maven("https://maven.pkg.github.com/tribalfs/oneui-design") {
                    credentials {
                        username = providers.gradleProperty("ghUsername").orElse(providers.environmentVariable("GH_USERNAME")).get()
                        password = providers.gradleProperty("ghAccessToken").orElse(providers.environmentVariable("GH_ACCESS_TOKEN")).get()
                    }
                }
            }
            filter {
                includeGroup("io.github.tribalfs")
                includeGroupByRegex("""sesl\..*""")
            }
        }
        exclusiveContent {
            forRepository {
                maven("https://maven.pkg.github.com/lemkinator/common-utils") {
                    credentials {
                        username = providers.gradleProperty("ghUsername").orElse(providers.environmentVariable("GH_USERNAME")).get()
                        password = providers.gradleProperty("ghAccessToken").orElse(providers.environmentVariable("GH_ACCESS_TOKEN")).get()
                    }
                }
            }
            filter {
                includeGroupAndSubgroups("io.github.lemkinator")
            }
        }
    }
}

rootProject.name = "OneURL"
include(":app")
include(":benchmarks")

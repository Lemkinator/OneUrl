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

plugins {
    alias(libs.plugins.common.utils.android.app)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.gradle.secrets)
}

fun com.android.build.api.dsl.ApplicationBuildType.addConstant(
    name: String,
    value: String,
) {
    manifestPlaceholders += mapOf(name to value)
    buildConfigField("String", name, "\"$value\"")
}

android {
    namespace = "de.lemke.oneurl"
    defaultConfig {
        applicationId = "de.lemke.oneurl"
        versionCode = 45
        versionName = "1.7.6"
        testInstrumentationRunner = "de.lemke.oneurl.HiltTestRunner"
    }
    // Exported Room schemas as androidTest assets, so MigrationTestHelper can build a prior-version
    // database from de.lemke.oneurl.data.database.AppDatabase/<version>.json.
    sourceSets.getByName("androidTest").assets.directories += "$projectDir/schemas"
    @Suppress("UnstableApiUsage")
    androidResources.localeFilters += listOf("en", "de")
    buildTypes {
        release {
            addConstant("APP_NAME", "OneURL")
        }
        debug {
            addConstant("APP_NAME", "OneURL (Debug)")
        }
    }
}

dependencies {
    implementation(libs.oneui.design)
    implementation(libs.oneui.icons)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.collection)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.common.utils.app)
    implementation(libs.bundler)
    implementation(libs.coroutines.core)
    runtimeOnly(libs.coroutines.android)
    implementation(libs.volley)
    implementation(libs.ksafe)
    implementation(libs.room.runtime)
    implementation(libs.room.common)
    implementation(libs.hilt.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.core)
    ksp(libs.room.compiler)
    ksp(libs.hilt.compiler)

    constraints {
        // DataStore 1.3.0 reads on the caller's threads, which KSafe blocks: on a device with two processors both wait forever.
        listOf(libs.androidx.datastore.core, libs.androidx.datastore.preferences.core).forEach { library ->
            implementation(library) { version { strictly(libs.versions.datastore.get()) } }
        }
    }

    runtimeOnly(libs.profileinstaller)
    baselineProfile(project(":benchmarks"))
    debugImplementation(libs.leakcanary)

    testImplementation(testFixtures(libs.common.utils.app))

    testFixturesImplementation(libs.room.runtime)
    testFixturesImplementation(libs.hilt.android.testing)
    testFixturesImplementation(libs.ksafe)
    testFixturesImplementation(libs.junit4)
    testFixturesImplementation(libs.kotest.assertions.core)
    testFixturesImplementation(libs.coroutines.test)
    testFixturesImplementation(testFixtures(libs.common.utils.app))
    kspTestFixtures(libs.hilt.compiler)

    testImplementation(libs.bundles.unit.test)
    testImplementation(libs.bundles.robolectric.test)
    testImplementation(libs.hilt.android.testing)
    testImplementation(libs.androidx.datastore.core)
    testImplementation(libs.konsist)
    testImplementation(libs.junit4)
    testImplementation(libs.roborazzi.core)
    testRuntimeOnly(libs.apache.httpcore)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.vintage.engine)
    kspTest(libs.hilt.compiler)

    androidTestImplementation(testFixtures(libs.common.utils.app))
    androidTestImplementation(libs.bundles.android.test)
    androidTestImplementation(libs.junit4)
    androidTestImplementation(libs.turbine)
    androidTestImplementation(libs.kotest.assertions.core)
    androidTestImplementation(libs.coroutines.test)
    androidTestImplementation(libs.hilt.android.testing)
    androidTestImplementation(libs.room.testing)
    kspAndroidTest(libs.hilt.compiler)
}
secrets {
    propertiesFileName = "secrets.properties"
    defaultPropertiesFileName = "secrets.defaults.properties"
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

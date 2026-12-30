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

package de.lemke.oneurl

import android.app.Application
import android.content.Context
import android.util.Xml
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class PaletteMetadataTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun paletteFileTargetsThisPackage() {
        builtPalette().targetPackage shouldBe context.packageName
    }

    @Test
    fun paletteFileUsesOwnPrefix() {
        val uids = builtPalette().entries.map { it.uid }

        uids.forEach { it shouldStartWith "oneurldebug-" }
        uids.shouldBeUnique()
    }

    @Test
    @Config(qualifiers = "+sw600dp")
    fun paletteFileNamesExistingColors() {
        val colors =
            builtPalette().entries.associate {
                it.attribute to
                    context.resources.getIdentifier(it.attribute, "color", context.packageName)
            }

        colors.filterValues { it == 0 }.keys.shouldBeEmpty()
        colors.values.forEach(context::getColor)
    }

    @Test
    fun releasePaletteFileMatchesDebug() {
        val release = sourcePalette("main")
        val debug = sourcePalette("debug")

        release.targetPackage shouldBe "de.lemke.oneurl"
        release.entries.shouldNotBeEmpty()
        release.entries.map { it.uid }.forEach { it shouldStartWith "oneurl-" }
        release.entries.map { it.uid }.shouldBeUnique()
        release.entries.map { it.attribute to it.valueRef } shouldBe debug.entries.map { it.attribute to it.valueRef }
    }

    private fun builtPalette() = context.resources.getXml(R.xml.meta_oneurl).use { it.readPalette() }

    private fun sourcePalette(sourceSet: String) =
        File("src/$sourceSet/res/xml/meta_oneurl.xml").inputStream().use { stream ->
            Xml.newPullParser().apply { setInput(stream, null) }.readPalette()
        }

    private fun XmlPullParser.readPalette(): Palette {
        var targetPackage = ""
        val entries = mutableListOf<Entry>()
        while (next() != XmlPullParser.END_DOCUMENT) {
            if (eventType != XmlPullParser.START_TAG) continue
            when (name) {
                "AppMetaData" -> targetPackage = attribute("TargetPackageName")
                "Property" -> entries += Entry(attribute("UID"), attribute("DestAttribName"), attribute("ValueRef"))
            }
        }
        return Palette(targetPackage, entries)
    }

    private fun XmlPullParser.attribute(name: String) = checkNotNull(getAttributeValue(null, name)) { "$name is missing" }

    private data class Palette(val targetPackage: String, val entries: List<Entry>)

    private data class Entry(val uid: String, val attribute: String, val valueRef: String)
}

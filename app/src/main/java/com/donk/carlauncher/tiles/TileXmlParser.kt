package com.donk.carlauncher.tiles

import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.graphics.Color
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser

/**
 * Parses a provider's tiles XML resource into [TileDescriptor]s.
 *
 * Format:
 * <tiles>
 *     <tile id="radio" label="Radio" color="#0078D7" icon="@drawable/ic_radio"
 *           width="2" height="2">
 *         <intent package="com.example.radio" class="com.example.radio.MainActivity" />
 *     </tile>
 * </tiles>
 *
 * The same parser is used for the launcher's built-in tiles and for extension
 * packages, so extensions get exactly the capabilities the launcher uses itself.
 */
object TileXmlParser {

    fun parse(
        parser: XmlResourceParser,
        providerPackage: String,
        pm: PackageManager,
        defaultColor: Int
    ): List<TileDescriptor> {
        val tiles = mutableListOf<TileDescriptor>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "tile") {
                parseTile(parser, providerPackage, pm, defaultColor)?.let { tiles.add(it) }
            }
            event = parser.next()
        }
        return tiles
    }

    private fun parseTile(
        parser: XmlResourceParser,
        providerPackage: String,
        pm: PackageManager,
        defaultColor: Int
    ): TileDescriptor? {
        val id = parser.getAttributeValue(null, "id") ?: return null
        val label = parser.getAttributeValue(null, "label") ?: id
        val color = parseColor(parser, providerPackage, pm, defaultColor)
        val iconRes = parser.getAttributeResourceValue(null, "icon", 0)
        val width = parser.getAttributeIntValue(null, "width", 1).coerceIn(1, 4)
        val height = parser.getAttributeIntValue(null, "height", 1).coerceIn(1, 4)
        val largeState = parser.getAttributeBooleanValue(null, "largeState", false)
        val viewClass = parser.getAttributeValue(null, "view")
        var intent: TileIntent? = null

        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            when {
                event == XmlPullParser.START_TAG && parser.name == "intent" -> {
                    intent = TileIntent(
                        action = parser.getAttributeValue(null, "action"),
                        packageName = parser.getAttributeValue(null, "package"),
                        className = parser.getAttributeValue(null, "class")
                    )
                }
                event == XmlPullParser.END_TAG && parser.name == "tile" -> break
            }
            event = parser.next()
        }

        val icon = if (iconRes != 0) loadDrawable(pm, providerPackage, iconRes) else null
        return TileDescriptor(
            providerPackage, id, label, color, icon, width, height, intent, largeState, viewClass
        )
    }

    private fun parseColor(
        parser: XmlResourceParser,
        providerPackage: String,
        pm: PackageManager,
        defaultColor: Int
    ): Int {
        val colorRes = parser.getAttributeResourceValue(null, "color", 0)
        if (colorRes != 0) {
            return try {
                pm.getResourcesForApplication(providerPackage).getColor(colorRes, null)
            } catch (e: Exception) {
                defaultColor
            }
        }
        val raw = parser.getAttributeValue(null, "color") ?: return defaultColor
        return try {
            Color.parseColor(raw)
        } catch (e: Exception) {
            defaultColor
        }
    }

    private fun loadDrawable(pm: PackageManager, providerPackage: String, resId: Int): Drawable? {
        return try {
            pm.getResourcesForApplication(providerPackage).getDrawable(resId, null)
        } catch (e: Exception) {
            null
        }
    }
}

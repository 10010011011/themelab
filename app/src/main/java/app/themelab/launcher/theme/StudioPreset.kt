package app.themelab.launcher.theme

import app.themelab.launcher.island.IslandSettings
import app.themelab.launcher.island.IslandSettingsCodec
import app.themelab.launcher.island.IslandTheme
import app.themelab.launcher.island.Side
import app.themelab.launcher.logic.Appearance
import app.themelab.launcher.logic.ClockFace
import app.themelab.launcher.logic.TimeFormat
import app.themelab.launcher.logic.DateStyle
import app.themelab.launcher.logic.HomeConfig
import app.themelab.launcher.logic.HomeInk
import org.json.JSONObject
import java.util.Locale

/** A studio file carries preferences, not a home backup. It cannot add apps, request access or enable services. */
data class StudioPreset(val device: HomeConfig, val island: IslandSettings, val image: String?) {
    companion object {
        val extraWalls = listOf("orbit", "cove", "dusk")
        private val supported = ThemeSpec.baseIds + extraWalls + "custom" + GradientPalettes.ids
        private val controls = setOf("scale", "offsetX", "offsetY", "pillW", "pillH", "gap", "cardW", "cardRadius", "cardExtraH", "cardSide", "alertMs")
        private val flags = setOf("keepDevices", "keepCharging", "showRinger", "showUnlock", "glassyIsland", "haptics", "idle", "idleInfo", "mediaArt",
            "torch", "modes", "media", "timers", "calls", "connections", "camera", "live", "messages", "hideFullscreen")

        /** No notification contents, app lists, widget identifiers, or permission/role switches in a shared design. */
        fun encode(home: HomeConfig, style: IslandSettings, theme: ThemeSpec, image: String? = null): String {
            fun hex(color: Int) = String.format(Locale.ROOT, "#%06x", color and 0xffffff)
            val shape = IconShape.of(home.iconShape) ?: theme.icons.shape
            val look = IconLook.of(home.iconLook) ?: theme.icons.look
            val wall = when {
                image != null -> "custom"
                home.wallpaper.isBlank() -> theme.id
                else -> home.wallpaper
            }
            require(theme.id in ThemeSpec.baseIds && wall in supported)
            val device = JSONObject().apply {
                put("themeId", theme.id)
                put("wallpaper", wall)
                put("wallpaperMotion", home.wallpaperMotion)
                put("wallpaperBlur", home.wallpaperBlur)
                put("wallpaperDim", home.wallpaperDim)
                put("wallpaperSaturation", home.wallpaperSaturation)
                put("appearance", home.appearance.name)
                put("ink", home.ink.name)
                put("accent", hex(home.accent.takeUnless { it == 0 } ?: theme.colors.accent))
                put("clockFace", home.clockFace.name)
                put("dateStyle", home.dateStyle.name)
                put("timeFormat", home.timeFormat.name)
                put("clockWeight", home.clockWeight.takeIf { it > 0 } ?: theme.type.clockWeight)
                put("clockScale", home.clockScale)
                put("dockBackground", home.dockBackground)
                put("dockOpacity", home.dockOpacity)
                put("iconShape", shape.id)
                put("iconLook", look.id)
                put("iconScale", home.iconScale)
                put("showLabels", home.showLabels)
            }
            val island = JSONObject().apply {
                put("islandTheme", style.islandTheme.name)
                put("islandAccent", hex(style.islandAccent.takeUnless { it == 0 } ?: style.islandTheme.accent))
                put("bubbleSide", style.bubbleSide.name)
                IslandSettingsCodec.encode(style).lineSequence().forEach { row ->
                    val key = row.substringBefore('=')
                    val value = row.substringAfter('=')
                    if (key in controls) put(key, value.toInt())
                    if (key in flags) put(key, value == "1")
                }
            }
            return JSONObject().apply {
                put("format", "themelab-studio-v1")
                put("name", theme.name)
                put("device", device)
                put("island", island)
                if (image != null) put("image", image)
            }.toString()
        }

        fun decode(json: String, home: HomeConfig, island: IslandSettings): StudioPreset? = runCatching {
            val obj = JSONObject(json)
            require(obj.getString("format") == "themelab-studio-v1")
            val d = obj.getJSONObject("device")
            val i = obj.getJSONObject("island")
            val name = d.getString("themeId")
            val wall = d.getString("wallpaper")
            require(name in ThemeSpec.baseIds && wall in supported)
            val custom = if (wall == "custom") obj.getString("image") else null
            fun color(value: String): Int = if (value.isEmpty()) 0 else requireNotNull(ThemeJson.color(value)) or 0xFF000000.toInt()
            val updated = home.copy(
                themeId = name, wallpaper = wall, appearance = Appearance.valueOf(d.getString("appearance")), systemPalette = false,
                ink = HomeInk.valueOf(d.optString("ink", "AUTO")), accent = color(d.optString("accent")),
                wallpaperDim = d.optInt("wallpaperDim").coerceIn(0, 80),
                wallpaperBlur = d.optInt("wallpaperBlur").coerceIn(0, 24),
                wallpaperSaturation = d.optInt("wallpaperSaturation", 100).coerceIn(0, 200),
                wallpaperMotion = d.optBoolean("wallpaperMotion"),
                showLabels = d.optBoolean("showLabels", true), dockBackground = d.optBoolean("dockBackground", true),
                iconShape = IconShape.of(d.optString("iconShape"))?.id.orEmpty(),
                iconLook = IconLook.of(d.optString("iconLook"))?.id.orEmpty(),
                iconScale = d.optInt("iconScale", 100).coerceIn(70, 130),
                clockScale = d.optInt("clockScale", 100).coerceIn(70, 120),
                clockWeight = d.optInt("clockWeight").takeIf { it in 100..900 } ?: 0,
                clockFace = ClockFace.valueOf(d.optString("clockFace", "THEME")),
                timeFormat = TimeFormat.valueOf(d.optString("timeFormat", "AUTO")),
                dateStyle = DateStyle.valueOf(d.optString("dateStyle", "FULL")),
                dockOpacity = d.optInt("dockOpacity", 100).coerceIn(10, 100),
            )
            // Reuse hardware-safe limits and leave untouched values (including per-app rules) in place.
            val settings = buildString {
                append(IslandSettingsCodec.encode(island))
                appendLine("islandTheme=${IslandTheme.valueOf(i.getString("islandTheme")).name}")
                appendLine("islandAccent=${color(i.optString("islandAccent"))}")
                if (i.has("bubbleSide")) appendLine("bubbleSide=${Side.valueOf(i.getString("bubbleSide")).name}")
                for (key in controls) if (i.has(key)) appendLine("$key=${i.getInt(key)}")
                for (key in flags) if (i.has(key)) appendLine("$key=${if (i.getBoolean(key)) 1 else 0}")
            }
            StudioPreset(updated, requireNotNull(IslandSettingsCodec.decode(settings)), custom)
        }.getOrNull()
    }
}
package com.focusflight.feature.flight.map

import com.focusflight.core.data.tx
import org.json.JSONArray
import org.json.JSONObject

/**
 * Key-less monochrome map styles over OpenFreeMap vector tiles (OpenMapTiles schema) with
 * Terrarium DEM hillshade (AWS open data). Labels: English upper-case with the Chinese name below,
 * CJK glyphs rendered locally by MapLibre (localIdeographFontFamily).
 */
enum class MapLook(private val en: String) { Graphite("Graphite"), Satellite("Satellite"), Streets("Streets"), Silver("Silver"), Relief("Relief");
    val label: String get() = com.focusflight.core.data.tx(en) }

object MapStyles {
    private const val TILES = "https://tiles.openfreemap.org/planet"
    /**
     * Tile URL template resolved from OpenFreeMap's TileJSON (it carries a dated build path), cached
     * by [TileJsonCache] so the first map of a session skips one round trip before tiles can load.
     */
    @Volatile var tileTemplate: String? = null
    private const val GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"
    private const val DEM = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"

    private data class Palette(
        val land: String, val water: String, val park: String, val road: String, val roadMajor: String,
        val boundary: String, val building: String, val buildingTop: String, val label: String, val halo: String,
        val shadeDark: String, val shadeLight: String, val shadeK: Double,
    )

    /** Sentinel-2 cloudless 2016 by EOX (CC BY 4.0), Web Mercator WMTS. */
    const val SATELLITE = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg"
    const val SATELLITE_ATTRIBUTION = "Sentinel-2 cloudless – https://s2maps.eu by EOX IT Services GmbH (Contains modified Copernicus Sentinel data 2016)"

    private fun palette(look: MapLook) = when (look) {
        MapLook.Satellite -> Palette("#1A1C1E", "#0B1A2A", "#2A3A2E", "#D9D2C2", "#F0C77A", "#E8E2D6", "#3A3A3D", "#55555A", "#FFFFFF", "#0A0A0C", "#000000", "#6A6A6E", 0.2)
        MapLook.Streets -> Palette("#1E2024", "#0E2238", "#1F2A24", "#3A3F47", "#C9A25E", "#7E848C", "#2E3238", "#3E444C", "#F2F2F4", "#121417", "#000000", "#5A5E66", 0.35)
        MapLook.Graphite -> Palette("#474749", "#131315", "#4A4A4C", "#5B5B5F", "#6E6E72", "#727276", "#545458", "#626266", "#F4F4F6", "#1A1A1C", "#000000", "#6A6A6E", 0.45)
        MapLook.Silver -> Palette("#8C8C90", "#3A3A3D", "#86868A", "#A2A2A6", "#B6B6BA", "#B0B0B4", "#9A9A9E", "#B4B4B8", "#141416", "#D8D8DC", "#2A2A2D", "#DCDCE0", 0.30)
        MapLook.Relief -> Palette("#2E2E30", "#08080A", "#323234", "#3E3E41", "#4C4C50", "#5E5E62", "#434346", "#515155", "#EDEDEF", "#121214", "#000000", "#7A7A7E", 0.75)
    }

    /**
     * @param buildings3d extrude buildings (P10 takeoff city); otherwise flat footprints.
     * @param labels draw place labels (P11), off for P5 where Compose draws airport chips.
     */
    fun json(look: MapLook, buildings3d: Boolean = false, labels: Boolean = true, hillshade: Boolean = true,
             /** round 5: satellite raster tile size in dp. 512 draws each 256 px EOX tile over 512 dp → a quarter of the requests. */
             satTile: Int = 256): String {
        val p = palette(look)
        val layers = JSONArray()
        layers.put(obj("id" to "bg", "type" to "background", "paint" to obj("background-color" to p.land)))
        val sat = look == MapLook.Satellite
        val streets = look == MapLook.Streets
        if (sat) layers.put(obj("id" to "sat", "type" to "raster", "source" to "sat", "paint" to obj("raster-saturation" to -0.18, "raster-contrast" to 0.12, "raster-brightness-max" to 0.92, "raster-fade-duration" to 220)))
        if (!sat) layers.put(layer("landcover", "fill", "landcover", obj("fill-color" to p.park, "fill-opacity" to 0.5)))
        if (!sat) layers.put(layer("park", "fill", "park", obj("fill-color" to p.park, "fill-opacity" to 0.6)))
        if (streets) {
            layers.put(layer("landuse-res", "fill", "landuse", obj("fill-color" to "#26292E", "fill-opacity" to 0.9)).put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"residential\",\"suburb\",\"neighbourhood\"]]]")))
            layers.put(layer("landuse-com", "fill", "landuse", obj("fill-color" to "#2C2A27", "fill-opacity" to 0.9)).put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"commercial\",\"retail\",\"industrial\"]]]")))
        }
        if (hillshade && !sat) layers.put(obj(
            "id" to "hillshade", "type" to "hillshade", "source" to "dem",
            "paint" to obj("hillshade-shadow-color" to p.shadeDark, "hillshade-highlight-color" to p.shadeLight,
                "hillshade-accent-color" to p.shadeDark, "hillshade-exaggeration" to p.shadeK, "hillshade-illumination-direction" to 315),
        ))
        if (!sat) layers.put(layer("water", "fill", "water", obj("fill-color" to p.water, "fill-antialias" to true)))
        layers.put(layer("waterway", "line", "waterway", obj("line-color" to p.water, "line-width" to interp(8, 0.5, 14, 2.5))))
        layers.put(layer("aeroway", "fill", "aeroway", obj("fill-color" to p.roadMajor, "fill-opacity" to 0.8)).put("filter", JSONArray("[\"==\",[\"geometry-type\"],\"Polygon\"]")))
        layers.put(layer("runway", "line", "aeroway", obj("line-color" to p.roadMajor, "line-width" to interp(10, 1, 15, 22)))
            .put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"runway\",\"taxiway\"]]]")))
        layers.put(layer("roads-minor", "line", "transportation", obj("line-color" to p.road, "line-width" to interp(10, 0.5, 16, 3.6)))
            .put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"minor\",\"service\",\"tertiary\",\"secondary\"]]]")).put("minzoom", 10))
        if (streets) {
            layers.put(layer("rail", "line", "transportation", obj("line-color" to "#5A5E66", "line-width" to interp(10, 0.4, 16, 1.6), "line-dasharray" to JSONArray("[2,2]")))
                .put("filter", JSONArray("[\"==\",[\"get\",\"class\"],\"rail\"]")).put("minzoom", 9))
            layers.put(layer("roads-major-case", "line", "transportation", obj("line-color" to "#0C0D0F", "line-width" to interp(6, 1.4, 16, 9.0)))
                .put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"motorway\",\"trunk\",\"primary\"]]]")))
        }
        layers.put(layer("roads-major", "line", "transportation", obj("line-color" to p.roadMajor, "line-width" to interp(6, 0.6, 16, 6.0)))
            .put("filter", JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"motorway\",\"trunk\",\"primary\"]]]")))
        layers.put(layer("boundary", "line", "boundary", obj("line-color" to p.boundary, "line-opacity" to 0.45, "line-width" to 0.8, "line-dasharray" to JSONArray("[3,2]")))
            .put("filter", JSONArray("[\"<=\",[\"get\",\"admin_level\"],4]")))
        if (sat) for (l in 0 until layers.length()) layers.getJSONObject(l).let { o ->
            // over imagery the vector roads become a fine translucent hybrid overlay
            if (o.optString("type") == "line") o.getJSONObject("paint").put("line-opacity", 0.55)
        }
        if (buildings3d && !sat) {
            layers.put(obj(
                "id" to "buildings", "type" to "fill-extrusion", "source" to "omt", "source-layer" to "building", "minzoom" to 12,
                "paint" to obj(
                    "fill-extrusion-color" to JSONArray("[\"interpolate\",[\"linear\"],[\"coalesce\",[\"get\",\"render_height\"],10],0,\"${p.building}\",80,\"${p.buildingTop}\"]"),
                    "fill-extrusion-height" to JSONArray("[\"max\",[\"coalesce\",[\"get\",\"render_height\"],0],8]"),
                    "fill-extrusion-base" to JSONArray("[\"coalesce\",[\"get\",\"render_min_height\"],0]"),
                    "fill-extrusion-opacity" to 0.92, "fill-extrusion-vertical-gradient" to true,
                ),
            ))
        } else if (!sat) {
            layers.put(layer("buildings", "fill", "building", obj("fill-color" to p.building, "fill-opacity" to 0.6)).put("minzoom", 13))
        }
        if (labels) {
            // round 4: bilingual only when both a Latin and a Chinese name exist and differ (no "马头村 / 马头村" doubles)
            val name = "[\"case\",[\"all\",[\"any\",[\"has\",\"name:en\"],[\"has\",\"name_en\"],[\"has\",\"name:latin\"]],[\"any\",[\"has\",\"name:zh\"],[\"has\",\"name:zh-Hans\"]],[\"!=\",[\"coalesce\",[\"get\",\"name:en\"],[\"get\",\"name_en\"],[\"get\",\"name:latin\"]],[\"coalesce\",[\"get\",\"name:zh\"],[\"get\",\"name:zh-Hans\"]]]],[\"format\",[\"upcase\",[\"coalesce\",[\"get\",\"name:en\"],[\"get\",\"name_en\"],[\"get\",\"name:latin\"]]],{\"font-scale\":1.0},\"\\n\",{},[\"coalesce\",[\"get\",\"name:zh\"],[\"get\",\"name:zh-Hans\"]],{\"font-scale\":1.05}],[\"format\",[\"coalesce\",[\"get\",\"name:zh\"],[\"get\",\"name:zh-Hans\"],[\"get\",\"name\"]],{\"font-scale\":1.05}]]"
            layers.put(obj(
                "id" to "places", "type" to "symbol", "source" to "omt", "source-layer" to "place",
                "filter" to JSONArray("[\"in\",[\"get\",\"class\"],[\"literal\",[\"city\",\"town\",\"village\",\"suburb\",\"hamlet\"]]]"),
                "layout" to obj(
                    "text-field" to JSONArray(name), "text-font" to JSONArray("[\"Noto Sans Bold\"]"),
                    "text-size" to interp(6, 11, 14, 15), "text-letter-spacing" to 0.12, "text-max-width" to 9, "text-line-height" to 1.15,
                    "symbol-sort-key" to JSONArray("[\"coalesce\",[\"get\",\"rank\"],99]"),
                ),
                "paint" to obj("text-color" to p.label, "text-halo-color" to p.halo, "text-halo-width" to 1.2, "text-halo-blur" to 0.6),
            ))
            layers.put(obj(
                "id" to "water-names", "type" to "symbol", "source" to "omt", "source-layer" to "water_name",
                "layout" to obj("text-field" to JSONArray(name), "text-font" to JSONArray("[\"Noto Sans Bold\"]"), "text-size" to 12, "text-letter-spacing" to 0.12),
                "paint" to obj("text-color" to p.label, "text-opacity" to 0.8, "text-halo-color" to p.halo, "text-halo-width" to 1),
            ))
        }
        val useDem = hillshade && !sat
        val sources = obj(
            "omt" to (tileTemplate?.let { t -> obj("type" to "vector", "tiles" to JSONArray().put(t), "minzoom" to 0, "maxzoom" to 14,
                "attribution" to "<a href=\"https://openfreemap.org\">OpenFreeMap</a> © <a href=\"https://www.openmaptiles.org/\">OpenMapTiles</a> Data from <a href=\"https://www.openstreetmap.org/copyright\">OpenStreetMap</a>") }
                ?: obj("type" to "vector", "url" to TILES)),
            "sat" to obj("type" to "raster", "tiles" to JSONArray().put(SATELLITE), "tileSize" to satTile, "maxzoom" to 14, "attribution" to SATELLITE_ATTRIBUTION),
        )
        if (!sat) sources.remove("sat")
        if (useDem) sources.put("dem", obj("type" to "raster-dem", "tiles" to JSONArray().put(DEM), "tileSize" to 128, /* round-2: 256 px terrarium tiles drawn at 128 dp → one zoom finer, crisp relief on high-DPI */ "maxzoom" to 14, "encoding" to "terrarium"))
        return obj("version" to 8, "name" to "FocusFlight ${look.label}", "glyphs" to GLYPHS, "sources" to sources, "layers" to layers).toString()
    }

    private fun layer(id: String, type: String, sourceLayer: String, paint: JSONObject) =
        obj("id" to id, "type" to type, "source" to "omt", "source-layer" to sourceLayer, "paint" to paint)

    private fun interp(z0: Number, v0: Number, z1: Number, v1: Number) = JSONArray().put("interpolate").put(JSONArray().put("exponential").put(1.4)).put(JSONArray().put("zoom")).put(z0).put(v0).put(z1).put(v1)

    private fun obj(vararg kv: Pair<String, Any>): JSONObject = JSONObject().apply { kv.forEach { (k, v) -> put(k, v) } }
}

/** Fetches and caches OpenFreeMap's TileJSON tile template (refreshed in the background each launch). */
object TileJsonCache {
    fun warm(context: android.content.Context) {
        val sp = context.applicationContext.getSharedPreferences("ff_tiles", android.content.Context.MODE_PRIVATE)
        sp.getString("template", null)?.let { MapStyles.tileTemplate = it }
        Thread {
            runCatching {
                val c = (java.net.URL("https://tiles.openfreemap.org/planet").openConnection() as java.net.HttpURLConnection).apply { connectTimeout = 6000; readTimeout = 6000 }
                val body = c.inputStream.bufferedReader().use { it.readText() }
                val t = JSONObject(body).getJSONArray("tiles").getString(0)
                if (t.contains("{z}")) { MapStyles.tileTemplate = t; sp.edit().putString("template", t).apply() }
            }
        }.apply { isDaemon = true; name = "ff-tilejson" }.start()
    }
}

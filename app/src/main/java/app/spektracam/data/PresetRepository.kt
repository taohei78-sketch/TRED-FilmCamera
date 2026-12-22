// SpektraCam - Dual Spectral Engine Film Camera for Android
// Based on SAINTTaiYi/SpektraLab-Android (GPL-3.0-or-later)
// SPDX-License-Identifier: GPL-3.0-or-later
package app.spektracam.data

import android.content.Context
import android.util.Log
import app.spektracam.model.CapturePipelineMode
import app.spektracam.model.CustomPreset
import app.spektracam.model.DateStampStyle
import app.spektracam.model.DynamicRangeLevel
import app.spektracam.model.FilmGate
import app.spektracam.model.FilmRecipe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persistent storage for user-saved custom film recipes / presets.
 */
class PresetRepository(context: Context) {

    companion object {
        private const val TAG = "PresetRepository"
    }

    private val file = File(context.filesDir, "custom_presets_v3.json")

    private val _presets = MutableStateFlow<List<CustomPreset>>(emptyList())
    val presets: StateFlow<List<CustomPreset>> = _presets.asStateFlow()

    init {
        load()
    }

    fun savePreset(name: String, stockName: String, recipe: FilmRecipe): CustomPreset {
        val trimmed = name.trim().ifEmpty { "Custom Recipe ${_presets.value.size + 1}" }
        val preset = CustomPreset(
            name = trimmed,
            stockName = stockName,
            recipe = recipe
        )
        _presets.value = listOf(preset) + _presets.value
        persist()
        return preset
    }

    fun deletePreset(id: String) {
        _presets.value = _presets.value.filterNot { it.id == id }
        persist()
    }

    private fun sanitizeLegacyName(raw: String): String {
        return raw
            .replace(Regex("(?i)dazz\\s*"), "")
            .replace(Regex("(?i)gloam\\s*"), "")
            .replace("  ", " ")
            .trim()
            .ifEmpty { "Retro Film" }
    }

    private val retiredStarterIds = setOf(
        "starter-gloam-airy-sea",
        "starter-dazz-classic-u",
        "starter-ccd-2006",
        "starter-lut-golden-pine",
        "starter-lut-gr-pos"
    )

    private fun load() {
        if (!file.isFile) {
            _presets.value = defaultStarterPresets()
            persist()
            return
        }
        try {
            val arr = JSONArray(file.readText())
            val out = mutableListOf<CustomPreset>()
            var changed = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                if (id in retiredStarterIds) {
                    changed = true
                    continue
                }
                val r = o.getJSONObject("recipe")
                val recipe = FilmRecipe(
                    stockUid = r.optString("stockUid", "spk:cinestill_800t"),
                    paperId = r.optString("paperId", "kodak_2383"),
                    exposureEv = r.optDouble("exposureEv", 0.0).toFloat(),
                    warmth = r.optDouble("warmth", 0.0).toFloat(),
                    tint = r.optDouble("tint", 0.0).toFloat(),
                    grainAmount = r.optDouble("grainAmount", 0.45).toFloat(),
                    halationAmount = r.optDouble("halationAmount", 0.25).toFloat(),
                    filmStrength = r.optDouble("filmStrength", 1.0).toFloat(),
                    gate = runCatching { FilmGate.valueOf(r.optString("gate")) }.getOrDefault(FilmGate.GATE_135),
                    rebateEnabled = r.optBoolean("rebateEnabled", false),
                    rebateStyle = runCatching {
                        val s = r.optString("rebateStyle", "")
                        if (s.isNotBlank()) app.spektracam.model.FilmRebateStyle.valueOf(s)
                        else if (r.optBoolean("rebateEnabled", false)) app.spektracam.model.FilmRebateStyle.KODAK_35MM
                        else app.spektracam.model.FilmRebateStyle.OFF
                    }.getOrDefault(app.spektracam.model.FilmRebateStyle.OFF),
                    whiteBorderEnabled = r.optBoolean("whiteBorderEnabled", false),
                    whiteBorderExifEnabled = r.optBoolean("whiteBorderExifEnabled", false),
                    whiteBorderSignature = r.optString("whiteBorderSignature", ""),
                    whiteBorderExifMask = r.optInt("whiteBorderExifMask", FilmRecipe.EXIF_PLATE_DEFAULT),
                    dateStampStyle = runCatching { DateStampStyle.valueOf(r.optString("dateStampStyle")) }.getOrDefault(DateStampStyle.OFF),
                    captureMode = runCatching { CapturePipelineMode.valueOf(r.optString("captureMode")) }.getOrDefault(CapturePipelineMode.SPECTRAL_RAW),
                    smartExposureEnabled = r.optBoolean("smartExposureEnabled", true),
                    dynamicRangeLevel = runCatching { DynamicRangeLevel.valueOf(r.optString("dynamicRangeLevel")) }.getOrDefault(DynamicRangeLevel.STANDARD)
                )
                val rawName = o.getString("name")
                val cleanName = sanitizeLegacyName(rawName)
                val rawStock = o.optString("stockName", "Film")
                val cleanStock = sanitizeLegacyName(rawStock)
                if (cleanName != rawName || cleanStock != rawStock) changed = true
                out.add(
                    CustomPreset(
                        id = id,
                        name = cleanName,
                        stockName = cleanStock,
                        recipe = recipe,
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
            val defaults = defaultStarterPresets()
            val missingFront = mutableListOf<CustomPreset>()
            for (featuredId in listOf(
                "starter-night-800t",
                "starter-c200",
                "starter-lut-agfa-vista",
                "starter-lut-natura-1600"
            )) {
                if (out.none { it.id == featuredId }) {
                    defaults.firstOrNull { it.id == featuredId }?.let { missingFront.add(it) }
                }
            }
            if (missingFront.isNotEmpty() || changed) {
                _presets.value = missingFront + out
                persist()
            } else {
                _presets.value = out
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load presets: ${t.message}")
            _presets.value = defaultStarterPresets()
        }
    }

    private fun persist() {
        try {
            val arr = JSONArray()
            for (p in _presets.value) {
                val r = p.recipe
                val o = JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("stockName", p.stockName)
                    put("createdAtMs", p.createdAtMs)
                    put("recipe", JSONObject().apply {
                        put("stockUid", r.stockUid)
                        put("paperId", r.paperId)
                        put("exposureEv", r.exposureEv.toDouble())
                        put("warmth", r.warmth.toDouble())
                        put("tint", r.tint.toDouble())
                        put("grainAmount", r.grainAmount.toDouble())
                        put("halationAmount", r.halationAmount.toDouble())
                        put("filmStrength", r.filmStrength.toDouble())
                        put("gate", r.gate.name)
                        put("rebateEnabled", r.rebateEnabled)
                        put("rebateStyle", r.rebateStyle.name)
                        put("whiteBorderEnabled", r.whiteBorderEnabled)
                        put("whiteBorderExifEnabled", r.whiteBorderExifEnabled)
                        put("whiteBorderSignature", r.whiteBorderSignature)
                        put("whiteBorderExifMask", r.whiteBorderExifMask)
                        put("dateStampStyle", r.dateStampStyle.name)
                        put("captureMode", r.captureMode.name)
                        put("smartExposureEnabled", r.smartExposureEnabled)
                        put("dynamicRangeLevel", r.dynamicRangeLevel.name)
                    })
                }
                arr.put(o)
            }
            file.writeText(arr.toString())
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to save presets: ${t.message}")
        }
    }

    private fun defaultStarterPresets(): List<CustomPreset> = listOf(
        CustomPreset(
            id = "starter-night-800t",
            name = "Night 800T",
            stockName = "CineStill 800T",
            recipe = FilmRecipe(
                stockUid = "spk:cinestill_800t",
                paperId = "kodak_2383",
                grainAmount = 0.45f,
                halationAmount = 0.30f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-c200",
            name = "Fuji C200 Everyday",
            stockName = "Fujifilm C200",
            recipe = FilmRecipe(
                stockUid = "spk:fujifilm_c200",
                paperId = "fujifilm_crystal_archive_typeii",
                grainAmount = 0.42f,
                halationAmount = 0.22f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-lut-agfa-vista",
            name = "Agfa Vista 100",
            stockName = "Agfa Vista 100 · German Vivid",
            recipe = FilmRecipe(
                stockUid = "lut:sfl_agfa_vista_100",
                paperId = "lut_standard",
                grainAmount = 0.28f,
                halationAmount = 0.18f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-lut-natura-1600",
            name = "Fuji Natura 1600",
            stockName = "Fuji Natura 1600 · Moonlight",
            recipe = FilmRecipe(
                stockUid = "lut:sfl_fuji_natura_1600",
                paperId = "lut_standard",
                grainAmount = 0.38f,
                halationAmount = 0.22f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-fuji-classic-neg",
            name = "Fuji Classic Negative NC",
            stockName = "Fuji Classic Negative NC",
            recipe = FilmRecipe(
                stockUid = "drt:fuji_classic_neg",
                paperId = "drt_standard",
                grainAmount = 0.35f,
                halationAmount = 0.20f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-gold-200",
            name = "Kodak Gold 200",
            stockName = "Kodak Gold 200",
            recipe = FilmRecipe(
                stockUid = "spk:kodak_gold_200",
                paperId = "kodak_portra_endura",
                grainAmount = 0.45f,
                halationAmount = 0.25f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-portra-400",
            name = "Kodak Portra 400",
            stockName = "Kodak Portra 400",
            recipe = FilmRecipe(
                stockUid = "spk:kodak_portra_400",
                paperId = "kodak_portra_endura",
                grainAmount = 0.42f,
                halationAmount = 0.22f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-fuji-400h",
            name = "Fuji Pro 400H",
            stockName = "Fujifilm Pro 400H",
            recipe = FilmRecipe(
                stockUid = "spk:fujifilm_pro_400h",
                paperId = "fujifilm_crystal_archive_typeii",
                grainAmount = 0.40f,
                halationAmount = 0.20f,
                gate = FilmGate.GATE_135,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-cinema-250d",
            name = "Wide Vision3 250D",
            stockName = "Vision3 250D",
            recipe = FilmRecipe(
                stockUid = "fotu:vision250d",
                paperId = "vision-2383",
                grainAmount = 0.45f,
                halationAmount = 0.25f,
                gate = FilmGate.GATE_XPAN,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        ),
        CustomPreset(
            id = "starter-gr-bw",
            name = "Ilford HP5+ B&W",
            stockName = "Ilford HP5 Plus 400",
            recipe = FilmRecipe(
                stockUid = "spk:ilford_hp5_plus_400",
                paperId = "ilford_multigrade_iv_rc",
                grainAmount = 0.55f,
                halationAmount = 0.15f,
                gate = FilmGate.GATE_135,
                rebateEnabled = true,
                captureMode = CapturePipelineMode.SPECTRAL_RAW,
                smartExposureEnabled = true
            )
        )
    )
}

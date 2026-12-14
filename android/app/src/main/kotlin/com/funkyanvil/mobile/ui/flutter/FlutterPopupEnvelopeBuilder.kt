// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/ui/flutter/FlutterPopupEnvelopeBuilder.kt
// Propósito: Serializa hacia Flutter (`MethodChannel`) los snapshots ligeros y vistas previas
// codificadas en PNG Base64 (siempre calculadas fuera del hilo principal, en `engineIoDispatcher`)
// para los 4 diálogos migrados: Novedades (`CHANGELOG.md`), Cuenta Regresiva (2·1·¡YA!),
// Íconos de Personajes + Barra de Vida + Recortador de Hojas, y Skin de Flechas + Note Splashes.

package com.funkyanvil.mobile.ui.flutter

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import com.funkyanvil.mobile.BuildConfig
import com.funkyanvil.mobile.EncodedPopupBitmap
import com.funkyanvil.mobile.FlutterPopupPreviewCache
import com.funkyanvil.mobile.LoadedEntityBitmap
import com.funkyanvil.mobile.SparrowFrameInfo
import com.funkyanvil.mobile.StudioUiState
import com.funkyanvil.mobile.update.AppUpdatePrefsStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream

internal fun resolveActivePopupKey(state: StudioUiState): String? = when {
    state.arrowSkinDialogOpen -> "arrow_skin"
    state.characterIconsDialogOpen -> "character_icons"
    state.countdownAssetsDialogOpen -> "countdown"
    state.changelogDialogOpen -> "changelog"
    else -> null
}

/**
 * Codifica un `ImageBitmap` a PNG Base64 sin envolver líneas. Debe ejecutarse exclusivamente
 * en `engineIoDispatcher` / `Dispatchers.IO` para nunca bloquear el hilo principal UI.
 */
internal fun encodeImageBitmapPngBase64(bitmap: ImageBitmap?, maxEdgePx: Int = 0): String? {
    if (bitmap == null) return null
    return try {
        val androidBmp = bitmap.asAndroidBitmap()
        if (androidBmp.isRecycled) return null
        val target = if (maxEdgePx > 0 && (androidBmp.width > maxEdgePx || androidBmp.height > maxEdgePx)) {
            val scale = maxEdgePx.toFloat() / maxOf(androidBmp.width, androidBmp.height).toFloat()
            val w = (androidBmp.width * scale).toInt().coerceAtLeast(1)
            val h = (androidBmp.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(androidBmp, w, h, true)
        } else {
            androidBmp
        }
        val baos = ByteArrayOutputStream()
        target.compress(Bitmap.CompressFormat.PNG, 100, baos)
        if (target !== androidBmp && !target.isRecycled) {
            target.recycle()
        }
        Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    } catch (_: Throwable) {
        null
    }
}

internal fun encodeLoadedBitmapPayload(loaded: LoadedEntityBitmap?, maxEdgePx: Int = 1024): EncodedPopupBitmap? {
    if (loaded == null) return null
    val b64 = encodeImageBitmapPngBase64(loaded.bitmap, maxEdgePx = maxEdgePx) ?: return null
    return EncodedPopupBitmap(
        base64 = b64,
        origWidth = loaded.origWidth.coerceAtLeast(1),
        origHeight = loaded.origHeight.coerceAtLeast(1)
    )
}

internal fun encodeBitmapMapPngBase64(map: Map<Int, ImageBitmap>): Map<Int, String> {
    if (map.isEmpty()) return emptyMap()
    val out = LinkedHashMap<Int, String>(map.size)
    map.forEach { (k, bmp) ->
        encodeImageBitmapPngBase64(bmp)?.let { out[k] = it }
    }
    return out
}

internal fun encodeStringBitmapMapPngBase64(map: Map<String, ImageBitmap>): Map<String, String> {
    if (map.isEmpty()) return emptyMap()
    val out = LinkedHashMap<String, String>(map.size)
    map.forEach { (k, bmp) ->
        encodeImageBitmapPngBase64(bmp)?.let { out[k] = it }
    }
    return out
}

internal fun encodeCountdownBitmaps(map: Map<Int, LoadedEntityBitmap>): Map<Int, EncodedPopupBitmap> {
    if (map.isEmpty()) return emptyMap()
    val out = LinkedHashMap<Int, EncodedPopupBitmap>(map.size)
    map.forEach { (slot, loaded) ->
        encodeLoadedBitmapPayload(loaded, maxEdgePx = 1024)?.let { out[slot] = it }
    }
    return out
}

internal fun buildFullPopupPreviewCache(
    arrows: Map<Int, ImageBitmap>,
    receptors: Map<Int, ImageBitmap>,
    hurtX: ImageBitmap?,
    healthBar: ImageBitmap?,
    defaultSplash: ImageBitmap?,
    customSplash: LoadedEntityBitmap?,
    countdownBitmaps: Map<Int, LoadedEntityBitmap>,
    defaultPlayerNormal: ImageBitmap?,
    defaultPlayerLosing: ImageBitmap?,
    defaultOpponentNormal: ImageBitmap?,
    defaultOpponentLosing: ImageBitmap?,
    entityNormalIcons: Map<String, ImageBitmap>,
    entityLosingIcons: Map<String, ImageBitmap>,
    entityWinningIcons: Map<String, ImageBitmap>,
    iconSheetPreviewBitmaps: Map<String, ImageBitmap>
): FlutterPopupPreviewCache {
    return FlutterPopupPreviewCache(
        arrowPreviewsBase64 = encodeBitmapMapPngBase64(arrows),
        receptorPreviewsBase64 = encodeBitmapMapPngBase64(receptors),
        hurtArrowXBase64 = encodeImageBitmapPngBase64(hurtX),
        healthBarBase64 = encodeImageBitmapPngBase64(healthBar),
        defaultSplashBase64 = encodeImageBitmapPngBase64(defaultSplash),
        customSplashPreview = encodeLoadedBitmapPayload(customSplash, maxEdgePx = 1024),
        countdownPreviews = encodeCountdownBitmaps(countdownBitmaps),
        defaultPlayerNormalBase64 = encodeImageBitmapPngBase64(defaultPlayerNormal),
        defaultPlayerLosingBase64 = encodeImageBitmapPngBase64(defaultPlayerLosing),
        defaultOpponentNormalBase64 = encodeImageBitmapPngBase64(defaultOpponentNormal),
        defaultOpponentLosingBase64 = encodeImageBitmapPngBase64(defaultOpponentLosing),
        entityNormalIconsBase64 = encodeStringBitmapMapPngBase64(entityNormalIcons),
        entityLosingIconsBase64 = encodeStringBitmapMapPngBase64(entityLosingIcons),
        entityWinningIconsBase64 = encodeStringBitmapMapPngBase64(entityWinningIcons),
        iconSheetPreviewsBase64 = encodeStringBitmapMapPngBase64(iconSheetPreviewBitmaps)
    )
}

private fun sparrowFrameToJson(frame: SparrowFrameInfo): JSONObject {
    return JSONObject().apply {
        put("found", frame.found)
        put("rawName", frame.rawName)
        put("x", frame.x)
        put("y", frame.y)
        put("width", frame.width)
        put("height", frame.height)
        put("frameX", frame.frameX)
        put("frameY", frame.frameY)
        put("frameWidth", frame.frameWidth)
        put("frameHeight", frame.frameHeight)
        put("rotated", frame.rotated)
        put("pageIndex", frame.pageIndex)
    }
}

internal fun appendActivePopupPayloads(
    root: JSONObject,
    state: StudioUiState,
    isCheckingUpdate: Boolean
) {
    val activePopup = resolveActivePopupKey(state)
    root.put("activePopup", activePopup ?: JSONObject.NULL)

    when (activePopup) {
        "changelog" -> {
            val sections = AppUpdatePrefsStore.parseChangelogSections(state.changelogMarkdown)
            val secArray = JSONArray()
            sections.forEach { sec ->
                val itemsArray = JSONArray()
                sec.items.forEach { item -> itemsArray.put(item) }
                secArray.put(
                    JSONObject().apply {
                        put("title", sec.title)
                        put("items", itemsArray)
                    }
                )
            }
            root.put(
                "changelogDialog",
                JSONObject().apply {
                    put("changelogMarkdown", state.changelogMarkdown)
                    put("sections", secArray)
                    put("isDebugBuild", BuildConfig.DEBUG)
                    put("isCheckingUpdate", isCheckingUpdate)
                }
            )
        }

        "countdown" -> {
            val stepsArray = JSONArray()
            for (slotIdx in 0..2) {
                val step = state.snapshot.countdownSlots.firstOrNull { it.slotIndex == slotIdx }
                val preview = state.popupPreviews.countdownPreviews[slotIdx]
                val firstFrame = step?.frames?.firstOrNull { it.found && it.width > 0 && it.height > 0 }
                stepsArray.put(
                    JSONObject().apply {
                        put("slotIndex", slotIdx)
                        put("label", step?.label ?: "")
                        put("imageName", step?.imageName ?: JSONObject.NULL)
                        put("xmlName", step?.xmlName ?: JSONObject.NULL)
                        put("fps", (step?.fps ?: 24f).toDouble())
                        put("frameCount", step?.frames?.size ?: 0)
                        put("audioName", step?.audioName ?: JSONObject.NULL)
                        put("audioDurationMs", step?.audioDurationMs ?: 0.0)
                        put("previewBase64", preview?.base64 ?: JSONObject.NULL)
                        put("origWidth", preview?.origWidth ?: 0)
                        put("origHeight", preview?.origHeight ?: 0)
                        put("firstFrame", firstFrame?.let { sparrowFrameToJson(it) } ?: JSONObject.NULL)
                    }
                )
            }
            root.put(
                "countdownDialog",
                JSONObject().apply {
                    put("steps", stepsArray)
                }
            )
        }

        "character_icons" -> {
            val snap = state.snapshot
            val cache = state.popupPreviews
            val entities = snap.stageEntities
                .filter { it.role == "player" || it.role == "opponent" }
                .ifEmpty { snap.stageEntities.take(2) }
            val entArray = JSONArray()
            entities.forEach { ent ->
                val isPlayer = ent.role == "player"
                val normalB64 = cache.entityNormalIconsBase64[ent.id]
                    ?: if (isPlayer) cache.defaultPlayerNormalBase64 else cache.defaultOpponentNormalBase64
                val losingB64 = cache.entityLosingIconsBase64[ent.id]
                    ?: if (isPlayer) cache.defaultPlayerLosingBase64 else cache.defaultOpponentLosingBase64
                val winningB64 = cache.entityWinningIconsBase64[ent.id]
                entArray.put(
                    JSONObject().apply {
                        put("id", ent.id)
                        put("displayName", ent.displayName)
                        put("role", ent.role)
                        put("hasCustomNormal", ent.iconNormalPath != null)
                        put("hasCustomLosing", ent.iconLosingPath != null)
                        put("hasCustomWinning", ent.iconWinningPath != null)
                        put("normalBase64", normalB64 ?: JSONObject.NULL)
                        put("losingBase64", losingB64 ?: JSONObject.NULL)
                        put("winningBase64", winningB64 ?: JSONObject.NULL)
                        put("healthbarColorHex", ent.healthbarColorHex ?: JSONObject.NULL)
                    }
                )
            }

            val hb = snap.healthBar
            val insetsArray = JSONArray().apply {
                hb.fillInsets.forEach { put(it.toDouble()) }
            }
            val hbObj = JSONObject().apply {
                put("hasCustomFrame", hb.hasCustomFrame)
                put("isRaster", hb.isRaster)
                put("customFrameName", hb.customFrameName ?: JSONObject.NULL)
                put("fillInsets", insetsArray)
                put("opponentColorHex", hb.opponentColorHex)
                put("playerColorHex", hb.playerColorHex)
                put("opponentOverrideHex", hb.opponentOverrideHex ?: JSONObject.NULL)
                put("playerOverrideHex", hb.playerOverrideHex ?: JSONObject.NULL)
                put("bitmapBase64", cache.healthBarBase64 ?: JSONObject.NULL)
            }

            val sliceRes = state.iconSheetSliceResult
            val sliceObj = if (sliceRes != null) {
                val itemsArray = JSONArray()
                sliceRes.items.forEach { item ->
                    itemsArray.put(
                        JSONObject().apply {
                            put("index", item.index)
                            put("label", item.label)
                            put("filePath", item.filePath)
                            put("thumbBase64", cache.iconSheetPreviewsBase64[item.filePath] ?: JSONObject.NULL)
                        }
                    )
                }
                JSONObject().apply {
                    put("ok", sliceRes.ok)
                    put("message", sliceRes.message)
                    put("detectedCols", sliceRes.detectedCols)
                    put("detectedRows", sliceRes.detectedRows)
                    put("usedXml", sliceRes.usedXml)
                    put("items", itemsArray)
                }
            } else {
                JSONObject.NULL
            }

            root.put(
                "characterIconsDialog",
                JSONObject().apply {
                    put("entities", entArray)
                    put("healthBarSvgPath", snap.healthBarSvgPath ?: JSONObject.NULL)
                    put("healthBar", hbObj)
                    put("stagedIconSheetImageName", state.stagedIconSheetImageName ?: JSONObject.NULL)
                    put("stagedIconSheetXmlName", state.stagedIconSheetXmlName ?: JSONObject.NULL)
                    put("hasStagedIconSheetImage", !state.stagedIconSheetImagePath.isNullOrBlank())
                    put("isSlicingIconSheet", state.isSlicingIconSheet)
                    put("iconSheetSliceResult", sliceObj)
                }
            )
        }

        "arrow_skin" -> {
            val snap = state.snapshot
            val cache = state.popupPreviews
            val customPathsObj = JSONObject().apply {
                snap.customArrowPaths.forEach { (k, v) -> put(k, v) }
            }
            val arrowPreviewsArray = JSONArray().apply {
                for (dir in 0..3) {
                    put(cache.arrowPreviewsBase64[dir] ?: JSONObject.NULL)
                }
            }
            val receptorPreviewsArray = JSONArray().apply {
                for (dir in 0..3) {
                    put(cache.receptorPreviewsBase64[dir] ?: JSONObject.NULL)
                }
            }

            val ns = snap.noteSplash
            val laneVariantsArray = JSONArray()
            for (lane in 0..3) {
                val variantsJson = JSONArray()
                ns.laneVariants.getOrNull(lane).orEmpty().forEach { v ->
                    val framesJson = JSONArray()
                    v.frames.forEach { fr -> framesJson.put(sparrowFrameToJson(fr)) }
                    variantsJson.put(
                        JSONObject().apply {
                            put("name", v.name)
                            put("prefix", v.prefix)
                            put("fps", v.fps.toDouble())
                            put("offsetX", v.offsetX.toDouble())
                            put("offsetY", v.offsetY.toDouble())
                            put("frames", framesJson)
                        }
                    )
                }
                laneVariantsArray.put(variantsJson)
            }

            val splashObj = JSONObject().apply {
                put("enabled", ns.enabled)
                put("hasCustomAtlas", ns.hasCustomAtlas)
                put("skinName", ns.skinName)
                put("formatLabel", ns.formatLabel)
                put("fps", ns.fps.toDouble())
                put("scale", ns.scale.toDouble())
                put("alpha", ns.alpha.toDouble())
                put("offsetX", ns.offsetX.toDouble())
                put("offsetY", ns.offsetY.toDouble())
                put("tintByLane", ns.tintByLane)
                put("antialiasing", ns.antialiasing)
                put("totalVariants", ns.totalVariants)
                put("totalFrames", ns.totalFrames)
                put("defaultSplashBase64", cache.defaultSplashBase64 ?: JSONObject.NULL)
                put("splashSheetBase64", cache.customSplashPreview?.base64 ?: JSONObject.NULL)
                put("splashSheetOrigWidth", cache.customSplashPreview?.origWidth ?: 0)
                put("splashSheetOrigHeight", cache.customSplashPreview?.origHeight ?: 0)
                put("laneVariants", laneVariantsArray)
            }

            root.put(
                "arrowSkinDialog",
                JSONObject().apply {
                    put("skinName", snap.arrowSkinName)
                    put("customPaths", customPathsObj)
                    put("hasCustomPngArrowSkin", snap.hasCustomPngArrowSkin)
                    put("stagedPngReady", state.stagedArrowAtlasPngPath != null)
                    put("stagedXmlReady", state.stagedArrowAtlasXmlPath != null)
                    put("arrowPreviews", arrowPreviewsArray)
                    put("hurtArrowXBase64", cache.hurtArrowXBase64 ?: JSONObject.NULL)
                    put("receptorPreviews", receptorPreviewsArray)
                    put("stagedSplashImageReady", state.stagedNoteSplashImagePath != null)
                    put("stagedSplashAtlasReady", state.stagedNoteSplashAtlasPath != null)
                    put("stagedSplashSpritemapReady", state.stagedNoteSplashSpritemapPath != null)
                    put("stagedSplashConfigReady", state.stagedNoteSplashConfigPath != null)
                    put("noteSplash", splashObj)
                }
            )
        }
    }
}

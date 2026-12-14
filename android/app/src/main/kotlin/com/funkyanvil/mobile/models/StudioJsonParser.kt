// Archivo: android/app/src/main/kotlin/com/funkyanvil/mobile/models/StudioJsonParser.kt
// Propósito: Deserializador principal `StudioJsonParser` basado en `org.json` para
// convertir los snapshots JSON del motor Rust (`ProjectSnapshot`, `CompileReportSnapshot`,
// `GameplayStep`, listas de proyectos y estados de progreso).

package com.funkyanvil.mobile

import com.funkyanvil.mobile.StudioJsonHelpers.floatList
import com.funkyanvil.mobile.StudioJsonHelpers.intList
import com.funkyanvil.mobile.StudioJsonHelpers.offsetMap
import com.funkyanvil.mobile.StudioJsonHelpers.optNullableString
import com.funkyanvil.mobile.StudioJsonHelpers.parseAudioAdaptationReportObject
import com.funkyanvil.mobile.StudioJsonHelpers.parseCountdownSlotsArray
import com.funkyanvil.mobile.StudioJsonHelpers.parseSparrowFrameObject
import com.funkyanvil.mobile.StudioJsonHelpers.parseStageCameraObject
import com.funkyanvil.mobile.StudioJsonHelpers.parseSceneTimelineWindows
import com.funkyanvil.mobile.StudioJsonHelpers.parseTimelineWindows
import com.funkyanvil.mobile.StudioJsonHelpers.stringList
import com.funkyanvil.mobile.StudioJsonHelpers.stringListMap
import com.funkyanvil.mobile.StudioJsonHelpers.stringMap
import org.json.JSONArray
import org.json.JSONObject

object StudioJsonParser {

    fun parseActionResult(rawJson: String): ActionResult {
        return try {
            val obj = JSONObject(rawJson)
            val ok = obj.optBoolean("ok", false)
            val msg = obj.optString("message", "")
            val dataObj = obj.optJSONObject("data")
            ActionResult(ok, msg, dataObj?.let { parseProjectObject(it) })
        } catch (e: Exception) {
            ActionResult(false, "Error leyendo respuesta JSON: ${e.message}", null)
        }
    }

    fun parseValidationResult(rawJson: String): ValidationResult {
        return try {
            val obj = JSONObject(rawJson)
            ValidationResult(
                ok = obj.optBoolean("ok", false),
                message = obj.optString("message", "")
            )
        } catch (e: Exception) {
            ValidationResult(false, "Error validando script: ${e.message}")
        }
    }

    fun parseHotCompileProgress(rawJson: String): HotCompileProgress {
        return try {
            val obj = JSONObject(rawJson)
            HotCompileProgress(
                active = obj.optBoolean("active", false),
                progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                phase = obj.optString("phase", "Preparando el escenario..."),
                detail = obj.optString("detail", "")
            )
        } catch (_: Exception) {
            HotCompileProgress()
        }
    }

    fun parseAudioAdaptProgress(rawJson: String): AudioAdaptProgress {
        return try {
            val obj = JSONObject(rawJson)
            AudioAdaptProgress(
                active = obj.optBoolean("active", false),
                progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                phase = obj.optString("phase", "Calibrando el sonido..."),
                detail = obj.optString("detail", "")
            )
        } catch (_: Exception) {
            AudioAdaptProgress()
        }
    }

    fun parseProjectSnapshot(rawJson: String): ProjectSnapshot {
        return try {
            parseProjectObject(JSONObject(rawJson))
        } catch (_: Exception) {
            ProjectSnapshot()
        }
    }

    fun parseProjectList(rawJson: String): List<ProjectSummary> {
        return try {
            val arr = JSONArray(rawJson)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ProjectSummary(
                            id = obj.optString("id", ""),
                            name = obj.optString("name", "Mod sin título"),
                            author = obj.optString("author", "Creador"),
                            chartTitle = obj.optString("chartTitle", ""),
                            bpm = obj.optDouble("bpm", 120.0),
                            noteCount = obj.optInt("noteCount", 0),
                            trackCount = obj.optInt("trackCount", 0),
                            songCount = obj.optInt("songCount", 1),
                            entityCount = obj.optInt("entityCount", 0),
                            scriptCount = obj.optInt("scriptCount", 0),
                            devApiVersion = obj.optInt("devApiVersion", 1),
                            currentDevApiVersion = obj.optInt("currentDevApiVersion", 3),
                            updatedAtMs = obj.optLong("updatedAtMs", 0L),
                            isActive = obj.optBoolean("isActive", false)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseStageEntityObject(e: JSONObject): StageEntitySnapshot {
        return StageEntitySnapshot(
            id = e.optString("id", ""),
            displayName = e.optString("displayName", "Objeto"),
            role = e.optString("role", "decoration"),
            roleLabel = e.optString("roleLabel", "Decoración"),
            imagePath = optNullableString(e, "imagePath"),
            rawImagePath = optNullableString(e, "rawImagePath"),
            xmlPath = optNullableString(e, "xmlPath"),
            animateJsonPath = optNullableString(e, "animateJsonPath"),
            characterConfigPath = optNullableString(e, "characterConfigPath"),
            iconNormalPath = optNullableString(e, "iconNormalPath"),
            iconLosingPath = optNullableString(e, "iconLosingPath"),
            iconWinningPath = optNullableString(e, "iconWinningPath"),
            healthbarColorHex = optNullableString(e, "healthbarColorHex"),
            x = e.optDouble("x", 0.0).toFloat(),
            y = e.optDouble("y", 0.0).toFloat(),
            width = e.optDouble("width", 200.0).toFloat(),
            height = e.optDouble("height", 200.0).toFloat(),
            scale = e.optDouble("scale", 1.0).toFloat(),
            opacity = e.optDouble("opacity", 1.0).toFloat(),
            flipX = e.optBoolean("flipX", false),
            zIndex = e.optInt("zIndex", 0),
            visible = e.optBoolean("visible", true),
            animationPrefixes = stringList(e.optJSONArray("animationPrefixes")),
            animBindings = stringMap(e.optJSONObject("animBindings")),
            animOffsets = offsetMap(e.optJSONObject("animOffsets")),
            previewFrame = e.optJSONObject("previewFrame")?.let { parseSparrowFrameObject(it) }
        )
    }

    fun parseGameplayActiveSceneSnapshot(rawJson: String): GameplayActiveSceneSnapshot? {
        return try {
            val obj = JSONObject(rawJson)
            if (!obj.has("entities")) return null
            val entArr = obj.optJSONArray("entities") ?: JSONArray()
            val entities = buildList(entArr.length()) {
                for (i in 0 until entArr.length()) {
                    val e = entArr.optJSONObject(i) ?: continue
                    add(parseStageEntityObject(e))
                }
            }
            GameplayActiveSceneSnapshot(
                activeSceneIndex = obj.optInt("activeSceneIndex", 0),
                activeSceneName = obj.optString("activeSceneName", "Escena 1"),
                sceneRevision = obj.optInt("sceneRevision", 0),
                entities = entities,
                compiledTexturePaths = stringMap(obj.optJSONObject("compiledTexturePaths")),
                compiledTexturePages = stringListMap(obj.optJSONObject("compiledTexturePages")),
                texturePixelFormats = stringMap(obj.optJSONObject("texturePixelFormats")),
                compiledIconNormalPaths = stringMap(obj.optJSONObject("compiledIconNormalPaths")),
                compiledIconLosingPaths = stringMap(obj.optJSONObject("compiledIconLosingPaths")),
                compiledIconWinningPaths = stringMap(obj.optJSONObject("compiledIconWinningPaths"))
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun parseProjectObject(obj: JSONObject): ProjectSnapshot {
        val chartObj = obj.optJSONObject("chart") ?: JSONObject()
        val chart = parseChartObject(chartObj)

        val tracksArr = obj.optJSONArray("audioTracks") ?: JSONArray()
        val tracks = buildList {
            for (i in 0 until tracksArr.length()) {
                val t = tracksArr.optJSONObject(i) ?: continue
                add(
                    AudioTrackSnapshot(
                        slotIndex = t.optInt("slotIndex", i),
                        roleLabel = t.optString("roleLabel", "Pista ${i + 1}"),
                        fileName = optNullableString(t, "fileName"),
                        gain = t.optDouble("gain", 1.0).toFloat(),
                        muted = t.optBoolean("muted", false),
                        duckOnPlayerMiss = t.optBoolean("duckOnPlayerMiss", false),
                        durationMs = t.optDouble("durationMs", 0.0),
                        waveformPeaks = floatList(t.optJSONArray("waveformPeaks"))
                    )
                )
            }
        }

        val entArr = obj.optJSONArray("stageEntities") ?: JSONArray()
        val entities = buildList {
            for (i in 0 until entArr.length()) {
                val e = entArr.optJSONObject(i) ?: continue
                add(parseStageEntityObject(e))
            }
        }

        val songsArr = obj.optJSONArray("songs") ?: JSONArray()
        val songs = buildList(songsArr.length()) {
            for (i in 0 until songsArr.length()) {
                val s = songsArr.optJSONObject(i) ?: continue
                add(
                    WeekSongSummarySnapshot(
                        index = s.optInt("index", i),
                        id = s.optString("id", "song_${i + 1}"),
                        title = s.optString("title", "Canción ${i + 1}"),
                        bpm = s.optDouble("bpm", 120.0),
                        speed = s.optDouble("speed", 1.8),
                        noteCount = s.optInt("noteCount", 0),
                        trackCount = s.optInt("trackCount", 0),
                        sceneCount = s.optInt("sceneCount", 1),
                        activeSceneIndex = s.optInt("activeSceneIndex", 0),
                        durationMs = s.optDouble("durationMs", 0.0),
                        isActive = s.optBoolean("isActive", false)
                    )
                )
            }
        }

        val scenesArr = obj.optJSONArray("scenes") ?: JSONArray()
        val scenes = buildList(scenesArr.length()) {
            for (i in 0 until scenesArr.length()) {
                val sc = scenesArr.optJSONObject(i) ?: continue
                add(
                    SongSceneSummarySnapshot(
                        index = sc.optInt("index", i),
                        id = sc.optString("id", "scene_${i + 1}"),
                        name = sc.optString("name", "Escena ${i + 1}"),
                        entityCount = sc.optInt("entityCount", 0),
                        isActive = sc.optBoolean("isActive", false)
                    )
                )
            }
        }

        val scrArr = obj.optJSONArray("scripts") ?: JSONArray()
        val scripts = buildList {
            for (i in 0 until scrArr.length()) {
                val s = scrArr.optJSONObject(i) ?: continue
                add(
                    ScriptSnapshot(
                        id = s.optString("id", ""),
                        name = s.optString("name", "script.lua"),
                        language = s.optString("language", "lua"),
                        languageLabel = s.optString("languageLabel", "Lua"),
                        sourceCode = s.optString("sourceCode", ""),
                        enabled = s.optBoolean("enabled", true)
                    )
                )
            }
        }

        val reportObj = obj.optJSONObject("lastCompileReport")
        val compileReport = reportObj?.let { r ->
            CompileReportSnapshot(
                elapsedMs = r.optLong("elapsedMs", 0L),
                keptEntities = r.optInt("keptEntities", 0),
                discardedInvisibleEntities = stringList(r.optJSONArray("discardedInvisibleEntities")),
                downscaledTextures = r.optInt("downscaledTextures", 0),
                skippedOptimalTextures = r.optInt("skippedOptimalTextures", 0),
                cachedTexturesReused = r.optInt("cachedTexturesReused", 0),
                webpEncodedTextures = r.optInt("webpEncodedTextures", 0),
                discardedHeavyLoops = r.optInt("discardedHeavyLoops", 0),
                neutralizedUnboundedLoops = r.optInt("neutralizedUnboundedLoops", 0),
                estimatedVramSavedKb = r.optInt("estimatedVramSavedKb", 0),
                deadFramesRemoved = r.optInt("deadFramesRemoved", 0),
                duplicateFramesMerged = r.optInt("duplicateFramesMerged", 0),
                trimmedFrames = r.optInt("trimmedFrames", 0),
                prunedUnusedAnims = r.optInt("prunedUnusedAnims", 0),
                repackedAtlases = r.optInt("repackedAtlases", 0),
                repackedEntityIds = stringList(r.optJSONArray("repackedEntityIds")),
                rgb565Textures = r.optInt("rgb565Textures", 0),
                quantizedTextures = r.optInt("quantizedTextures", 0),
                splitAtlasPagesTotal = r.optInt("splitAtlasPagesTotal", 0),
                scheduledPreloadEntities = r.optInt("scheduledPreloadEntities", 0),
                scheduledRetireEntities = r.optInt("scheduledRetireEntities", 0),
                preloadedSubscenes = r.optInt("preloadedSubscenes", 0),
                sharedSceneTexturesReused = r.optInt("sharedSceneTexturesReused", 0),
                compiledCountdownCount = r.optInt("compiledCountdownCount", 0),
                compiledIconCount = r.optInt("compiledIconCount", 0),
                mergedAudioTracks = r.optInt("mergedAudioTracks", 0),
                compiledAudioPath = optNullableString(r, "compiledAudioPath"),
                estimatedAudioRamSavedKb = r.optInt("estimatedAudioRamSavedKb", 0),
                cachedAudioReused = r.optBoolean("cachedAudioReused", false),
                precompiledScripts = r.optInt("precompiledScripts", 0),
                cachedScriptsReused = r.optInt("cachedScriptsReused", 0),
                scriptPrecompileErrors = stringList(r.optJSONArray("scriptPrecompileErrors")),
                compiledTexturePaths = stringMap(r.optJSONObject("compiledTexturePaths")),
                compiledTexturePages = stringListMap(r.optJSONObject("compiledTexturePages")),
                texturePixelFormats = stringMap(r.optJSONObject("texturePixelFormats")),
                compiledCountdownPaths = stringMap(r.optJSONObject("compiledCountdownPaths")),
                compiledIconNormalPaths = stringMap(r.optJSONObject("compiledIconNormalPaths")),
                compiledIconLosingPaths = stringMap(r.optJSONObject("compiledIconLosingPaths")),
                compiledIconWinningPaths = stringMap(r.optJSONObject("compiledIconWinningPaths")),
                compiledSplashPath = optNullableString(r, "compiledSplashPath"),
                compiledHealthBarPath = optNullableString(r, "compiledHealthBarPath"),
                timelineWindows = parseTimelineWindows(r.optJSONArray("timelineWindows")),
                sceneTimelineWindows = parseSceneTimelineWindows(r.optJSONArray("sceneTimelineWindows"))
            )
        }

        val stageCamera = parseStageCameraObject(obj.optJSONObject("stageCamera"))
        val healthBar = parseHealthBarObject(obj.optJSONObject("healthBar"))
        val noteSplash = parseNoteSplashObject(obj.optJSONObject("noteSplash"))
        val countdownSlots = parseCountdownSlotsArray(obj.optJSONArray("countdownSlots"))
        val dialogue = parseDialogueConfigObject(obj.optJSONObject("dialogue"))
        val videos = parseProjectVideosObject(obj.optJSONObject("videos"))
        val audioAdaptReport = obj.optJSONObject("lastAudioAdaptReport")?.let {
            parseAudioAdaptationReportObject(it)
        }

        val parsedDevApiVersion = obj.optInt("devApiVersion", 1).coerceAtLeast(1)
        val parsedCurrentDevApi = obj.optInt("currentDevApiVersion", 3).coerceAtLeast(1)
        val parsedDevApiLabel = obj.optString("devApiLabel", "").ifBlank {
            when {
                parsedDevApiVersion >= 3 -> "v3 · Semanas, Escenas y Eventos"
                parsedDevApiVersion == 2 -> "v2 · Scripting Pro & Multicámara"
                else -> "v1 · Base Inicial"
            }
        }
        val projectName = obj.optString("name", "Nuevo Mod")

        return ProjectSnapshot(
            id = obj.optString("id", ""),
            name = projectName,
            author = obj.optString("author", "Creador"),
            weekName = obj.optString("weekName", "").ifBlank { projectName },
            activeSongIndex = obj.optInt("activeSongIndex", 0).coerceAtLeast(0),
            activeSceneIndex = obj.optInt("activeSceneIndex", 0).coerceAtLeast(0),
            songs = songs,
            scenes = scenes,
            devApiVersion = parsedDevApiVersion,
            currentDevApiVersion = parsedCurrentDevApi,
            devApiLabel = parsedDevApiLabel,
            downscroll = obj.optBoolean("downscroll", false),
            controlMode = obj.optString("controlMode", "tap_arrows"),
            audioOffsetMs = obj.optDouble("audioOffsetMs", 0.0),
            autoAudioOffsetMs = obj.optDouble("autoAudioOffsetMs", 0.0),
            chart = chart,
            audioTracks = tracks,
            stageCamera = stageCamera,
            stageEntities = entities,
            scripts = scripts,
            arrowSkinName = obj.optString("arrowSkinName", "Original"),
            customArrowPaths = stringMap(obj.optJSONObject("customArrowPaths")),
            hasCustomPngArrowSkin = obj.optBoolean("hasCustomPngArrowSkin", false),
            healthBarSvgPath = optNullableString(obj, "healthBarSvgPath"),
            healthBar = healthBar,
            noteSplash = noteSplash,
            countdownSlots = countdownSlots,
            dialogue = dialogue,
            videos = videos,
            preferredRenderBackend = obj.optString("preferredRenderBackend", "gles3"),
            audioAdaptEnabled = obj.optBoolean("audioAdaptEnabled", true),
            lastCompileReport = compileReport,
            lastAudioAdaptReport = audioAdaptReport
        )
    }

    private fun parseHealthBarObject(hbObj: JSONObject?): HealthBarConfigSnapshot {
        if (hbObj == null) return HealthBarConfigSnapshot()
        val parsedInsets = floatList(hbObj.optJSONArray("fillInsets"))
        val safeInsets = if (parsedInsets.size == 4) parsedInsets else listOf(0.014f, 0.22f, 0.014f, 0.22f)
        return HealthBarConfigSnapshot(
            hasCustomFrame = hbObj.optBoolean("hasCustomFrame", false),
            isRaster = hbObj.optBoolean("isRaster", false),
            customFramePath = optNullableString(hbObj, "customFramePath"),
            customFrameName = optNullableString(hbObj, "customFrameName"),
            fillInsets = safeInsets,
            opponentColorHex = hbObj.optString("opponentColorHex", "#E11D48").ifBlank { "#E11D48" },
            playerColorHex = hbObj.optString("playerColorHex", "#22C55E").ifBlank { "#22C55E" },
            opponentOverrideHex = optNullableString(hbObj, "opponentOverrideHex"),
            playerOverrideHex = optNullableString(hbObj, "playerOverrideHex"),
            opponentEntityColorHex = optNullableString(hbObj, "opponentEntityColorHex"),
            playerEntityColorHex = optNullableString(hbObj, "playerEntityColorHex")
        )
    }

    private fun parseNoteSplashObject(nsObj: JSONObject?): NoteSplashSnapshot {
        if (nsObj == null) return NoteSplashSnapshot()
        val lanesArr = nsObj.optJSONArray("laneVariants")
        val lanes = List(4) { laneIdx ->
            val vArr = lanesArr?.optJSONArray(laneIdx)
            if (vArr == null) {
                emptyList()
            } else {
                buildList(vArr.length()) {
                    for (vi in 0 until vArr.length()) {
                        val vObj = vArr.optJSONObject(vi) ?: continue
                        val fArr = vObj.optJSONArray("frames") ?: JSONArray()
                        val frames = buildList(fArr.length()) {
                            for (fi in 0 until fArr.length()) {
                                val fObj = fArr.optJSONObject(fi) ?: continue
                                add(parseSparrowFrameObject(fObj))
                            }
                        }
                        add(
                            NoteSplashVariantSnapshot(
                                name = vObj.optString("name", ""),
                                prefix = vObj.optString("prefix", ""),
                                fps = vObj.optDouble("fps", 24.0).toFloat().coerceIn(4f, 120f),
                                offsetX = vObj.optDouble("offsetX", 0.0).toFloat(),
                                offsetY = vObj.optDouble("offsetY", 0.0).toFloat(),
                                frames = frames
                            )
                        )
                    }
                }
            }
        }
        return NoteSplashSnapshot(
            enabled = nsObj.optBoolean("enabled", true),
            hasCustomAtlas = nsObj.optBoolean("hasCustomAtlas", false),
            skinName = nsObj.optString("skinName", "Destello Vectorial FNF"),
            formatLabel = nsObj.optString("formatLabel", "Vectorial SVG"),
            imagePath = optNullableString(nsObj, "imagePath"),
            rawImagePath = optNullableString(nsObj, "rawImagePath"),
            xmlName = optNullableString(nsObj, "xmlName"),
            configName = optNullableString(nsObj, "configName"),
            fps = nsObj.optDouble("fps", 24.0).toFloat().coerceIn(4f, 120f),
            scale = nsObj.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 4.0f),
            alpha = nsObj.optDouble("alpha", 0.85).toFloat().coerceIn(0.05f, 1.0f),
            offsetX = nsObj.optDouble("offsetX", 0.0).toFloat(),
            offsetY = nsObj.optDouble("offsetY", 0.0).toFloat(),
            tintByLane = nsObj.optBoolean("tintByLane", true),
            antialiasing = nsObj.optBoolean("antialiasing", true),
            totalVariants = nsObj.optInt("totalVariants", 0),
            totalFrames = nsObj.optInt("totalFrames", 0),
            laneVariants = lanes
        )
    }

    private fun parseVideoSlotObject(slotObj: JSONObject?, defaultSkip: Boolean): VideoSlotSnapshot {
        if (slotObj == null) return VideoSlotSnapshot(skipAllowed = defaultSkip)
        return VideoSlotSnapshot(
            enabled = slotObj.optBoolean("enabled", false),
            filePath = optNullableString(slotObj, "filePath"),
            fileName = optNullableString(slotObj, "fileName"),
            skipAllowed = slotObj.optBoolean("skipAllowed", defaultSkip),
            muteAudio = slotObj.optBoolean("muteAudio", false),
            volume = slotObj.optDouble("volume", 1.0).toFloat().coerceIn(0f, 1f),
            fit16_9 = slotObj.optBoolean("fit16_9", true)
        )
    }

    private fun parseProjectVideosObject(videosObj: JSONObject?): ProjectVideosSnapshot {
        if (videosObj == null) return ProjectVideosSnapshot()
        val clipsArr = videosObj.optJSONArray("clips") ?: JSONArray()
        val clips = buildList {
            for (i in 0 until clipsArr.length()) {
                val c = clipsArr.optJSONObject(i) ?: continue
                add(
                    VideoClipSnapshot(
                        id = c.optString("id", ""),
                        name = c.optString("name", "Clip ${i + 1}"),
                        filePath = optNullableString(c, "filePath"),
                        fileName = optNullableString(c, "fileName"),
                        defaultLayer = c.optString("defaultLayer", "over_hud"),
                        defaultPauseSong = c.optBoolean("defaultPauseSong", false),
                        defaultMuteAudio = c.optBoolean("defaultMuteAudio", false),
                        defaultLoop = c.optBoolean("defaultLoop", false),
                        skipAllowed = c.optBoolean("skipAllowed", false),
                        volume = c.optDouble("volume", 1.0).toFloat().coerceIn(0f, 1f),
                        fit16_9 = c.optBoolean("fit16_9", true)
                    )
                )
            }
        }
        return ProjectVideosSnapshot(
            intro = parseVideoSlotObject(videosObj.optJSONObject("intro"), defaultSkip = true),
            outro = parseVideoSlotObject(videosObj.optJSONObject("outro"), defaultSkip = false),
            clips = clips
        )
    }

    private fun parseDialogueConfigObject(dlgObj: JSONObject?): DialogueConfigSnapshot {
        if (dlgObj == null) return DialogueConfigSnapshot()
        val linesArr = dlgObj.optJSONArray("lines") ?: JSONArray()
        val lines = buildList {
            for (i in 0 until linesArr.length()) {
                val l = linesArr.optJSONObject(i) ?: continue
                add(
                    DialogueLineSnapshot(
                        index = l.optInt("index", i),
                        speaker = l.optString("speaker", ""),
                        displayName = l.optString("displayName", ""),
                        side = l.optString("side", "left"),
                        text = l.optString("text", ""),
                        expression = l.optString("expression", "normal"),
                        boxState = l.optString("boxState", "normal"),
                        speed = l.optDouble("speed", 0.045).toFloat().coerceIn(0.008f, 0.25f),
                        sound = l.optString("sound", ""),
                        portraitEntityId = optNullableString(l, "portraitEntityId")
                    )
                )
            }
        }
        val portraitsArr = dlgObj.optJSONArray("portraits") ?: JSONArray()
        val portraits = buildList(portraitsArr.length()) {
            for (i in 0 until portraitsArr.length()) {
                val p = portraitsArr.optJSONObject(i) ?: continue
                val animsArr = p.optJSONArray("animations") ?: JSONArray()
                val anims = buildList(animsArr.length()) {
                    for (j in 0 until animsArr.length()) {
                        val a = animsArr.optJSONObject(j) ?: continue
                        val idleArr = a.optJSONArray("idleFrames") ?: JSONArray()
                        val idleFrames = buildList(idleArr.length()) {
                            for (k in 0 until idleArr.length()) {
                                val f = idleArr.optJSONObject(k) ?: continue
                                add(parseSparrowFrameObject(f))
                            }
                        }
                        val loopArr = a.optJSONArray("loopFrames") ?: JSONArray()
                        val loopFrames = buildList(loopArr.length()) {
                            for (k in 0 until loopArr.length()) {
                                val f = loopArr.optJSONObject(k) ?: continue
                                add(parseSparrowFrameObject(f))
                            }
                        }
                        add(
                            DialoguePortraitAnimSnapshot(
                                name = a.optString("name", "normal"),
                                idleName = a.optString("idleName", ""),
                                loopName = optNullableString(a, "loopName"),
                                idleOffsetX = a.optDouble("idleOffsetX", 0.0).toFloat(),
                                idleOffsetY = a.optDouble("idleOffsetY", 0.0).toFloat(),
                                loopOffsetX = a.optDouble("loopOffsetX", 0.0).toFloat(),
                                loopOffsetY = a.optDouble("loopOffsetY", 0.0).toFloat(),
                                fps = a.optDouble("fps", 24.0).toFloat().coerceIn(1f, 60f),
                                looped = a.optBoolean("looped", false),
                                idleFrames = idleFrames,
                                loopFrames = loopFrames
                            )
                        )
                    }
                }
                add(
                    DialoguePortraitSnapshot(
                        id = p.optString("id", ""),
                        displayName = p.optString("displayName", ""),
                        side = p.optString("side", "left"),
                        imageStem = optNullableString(p, "imageStem"),
                        imagePath = optNullableString(p, "imagePath"),
                        xmlName = optNullableString(p, "xmlName"),
                        configName = optNullableString(p, "configName"),
                        positionX = p.optDouble("positionX", 0.0).toFloat(),
                        positionY = p.optDouble("positionY", 0.0).toFloat(),
                        scale = p.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 6f),
                        flipX = p.optBoolean("flipX", false),
                        noAntialiasing = p.optBoolean("noAntialiasing", false),
                        sourceFormat = p.optString("sourceFormat", "psych_portrait"),
                        defaultFrame = p.optJSONObject("defaultFrame")?.let { parseSparrowFrameObject(it) },
                        animations = anims
                    )
                )
            }
        }
        val bubbleObj = dlgObj.optJSONObject("bubble")
        val bubble = if (bubbleObj != null) {
            val animsArr = bubbleObj.optJSONArray("animations") ?: JSONArray()
            val anims = buildList(animsArr.length()) {
                for (j in 0 until animsArr.length()) {
                    val a = animsArr.optJSONObject(j) ?: continue
                    val idleArr = a.optJSONArray("idleFrames") ?: JSONArray()
                    val idleFrames = buildList(idleArr.length()) {
                        for (k in 0 until idleArr.length()) {
                            val f = idleArr.optJSONObject(k) ?: continue
                            add(parseSparrowFrameObject(f))
                        }
                    }
                    val loopArr = a.optJSONArray("loopFrames") ?: JSONArray()
                    val loopFrames = buildList(loopArr.length()) {
                        for (k in 0 until loopArr.length()) {
                            val f = loopArr.optJSONObject(k) ?: continue
                            add(parseSparrowFrameObject(f))
                        }
                    }
                    add(
                        DialogueBubbleAnimSnapshot(
                            name = a.optString("name", "normal"),
                            idleName = a.optString("idleName", ""),
                            loopName = optNullableString(a, "loopName"),
                            idleOffsetX = a.optDouble("idleOffsetX", 0.0).toFloat(),
                            idleOffsetY = a.optDouble("idleOffsetY", 0.0).toFloat(),
                            loopOffsetX = a.optDouble("loopOffsetX", 0.0).toFloat(),
                            loopOffsetY = a.optDouble("loopOffsetY", 0.0).toFloat(),
                            fps = a.optDouble("fps", 24.0).toFloat().coerceIn(1f, 60f),
                            looped = a.optBoolean("looped", true),
                            idleFrames = idleFrames,
                            loopFrames = loopFrames
                        )
                    )
                }
            }
            DialogueBubbleSnapshot(
                imageStem = optNullableString(bubbleObj, "imageStem"),
                imagePath = optNullableString(bubbleObj, "imagePath"),
                xmlName = optNullableString(bubbleObj, "xmlName"),
                configName = optNullableString(bubbleObj, "configName"),
                positionX = bubbleObj.optDouble("positionX", 0.0).toFloat(),
                positionY = bubbleObj.optDouble("positionY", 0.0).toFloat(),
                textOffsetX = bubbleObj.optDouble("textOffsetX", 0.0).toFloat(),
                textOffsetY = bubbleObj.optDouble("textOffsetY", 0.0).toFloat(),
                scale = bubbleObj.optDouble("scale", 1.0).toFloat().coerceIn(0.1f, 6f),
                flipX = bubbleObj.optBoolean("flipX", false),
                noAntialiasing = bubbleObj.optBoolean("noAntialiasing", false),
                sourceFormat = bubbleObj.optString("sourceFormat", "psych"),
                defaultFrame = bubbleObj.optJSONObject("defaultFrame")?.let { parseSparrowFrameObject(it) },
                animations = anims
            )
        } else {
            null
        }
        return DialogueConfigSnapshot(
            enabled = dlgObj.optBoolean("enabled", false),
            skipAllowed = dlgObj.optBoolean("skipAllowed", true),
            boxStyle = dlgObj.optString("boxStyle", "normal"),
            sourceFormat = optNullableString(dlgObj, "sourceFormat"),
            sourceName = optNullableString(dlgObj, "sourceName"),
            activeAtStart = dlgObj.optBoolean("activeAtStart", false),
            lines = lines,
            portraits = portraits,
            bubble = bubble
        )
    }

    private fun parseChartObject(chartObj: JSONObject): ChartSnapshot {
        val secArr = chartObj.optJSONArray("sections") ?: JSONArray()
        val sections = buildList {
            for (i in 0 until secArr.length()) {
                val s = secArr.optJSONObject(i) ?: continue
                add(
                    ChartSectionSnapshot(
                        index = s.optInt("index", i),
                        startMs = s.optDouble("startMs", 0.0),
                        lengthInSteps = s.optInt("lengthInSteps", 16),
                        mustHitSection = s.optBoolean("mustHitSection", true),
                        bpm = s.optDouble("bpm", 120.0),
                        changeBpm = s.optBoolean("changeBpm", false),
                        altAnim = s.optBoolean("altAnim", false),
                        gfSection = s.optBoolean("gfSection", false),
                        cameraSlot = if (s.has("cameraSlot") && !s.isNull("cameraSlot")) s.optInt("cameraSlot", 0) else null
                    )
                )
            }
        }
        val chartNotesArr = chartObj.optJSONArray("notes") ?: JSONArray()
        val chartNotes = buildList {
            for (i in 0 until chartNotesArr.length()) {
                val n = chartNotesArr.optJSONObject(i) ?: continue
                add(
                    VisibleNote(
                        id = n.optLong("id", 0L),
                        timeMs = n.optDouble("timeMs", 0.0),
                        direction = n.optInt("direction", 0),
                        isPlayer = n.optBoolean("isPlayer", true),
                        sustainMs = n.optDouble("sustainMs", 0.0),
                        headHit = n.optBoolean("headHit", false),
                        noteType = n.optString("noteType", "default"),
                        noteKindCode = n.optInt("noteKindCode", 0)
                    )
                )
            }
        }
        val eventsArr = chartObj.optJSONArray("events") ?: JSONArray()
        val chartEvents = buildList {
            for (i in 0 until eventsArr.length()) {
                val ev = eventsArr.optJSONObject(i) ?: continue
                add(
                    ChartEventSnapshot(
                        timeMs = ev.optDouble("timeMs", 0.0),
                        name = ev.optString("name", ""),
                        value1 = ev.optString("value1", ""),
                        value2 = ev.optString("value2", "")
                    )
                )
            }
        }
        val introUiObj = chartObj.optJSONObject("introUi")
        val introUi = if (introUiObj != null) {
            ChartIntroUiSnapshot(
                startBlackout = introUiObj.optBoolean("startBlackout", false),
                blackoutAlpha = introUiObj.optDouble("blackoutAlpha", 1.0).toFloat().coerceIn(0f, 1f),
                hideHud = introUiObj.optBoolean("hideHud", false),
                hideArrows = introUiObj.optBoolean("hideArrows", false),
                revealOnSongStart = introUiObj.optBoolean("revealOnSongStart", true),
                revealDelayMs = introUiObj.optDouble("revealDelayMs", 0.0).coerceAtLeast(0.0),
                fadeSec = introUiObj.optDouble("fadeSec", 0.65).toFloat().coerceAtLeast(0f)
            )
        } else {
            ChartIntroUiSnapshot()
        }
        return ChartSnapshot(
            title = chartObj.optString("title", "Demo"),
            bpm = chartObj.optDouble("bpm", 120.0),
            speed = chartObj.optDouble("speed", 1.8),
            needsVoices = chartObj.optBoolean("needsVoices", true),
            player1 = chartObj.optString("player1", "player_main"),
            player2 = chartObj.optString("player2", "opponent_main"),
            gfVersion = chartObj.optString("gfVersion", "stage_speakers"),
            stage = chartObj.optString("stage", "main_stage"),
            sectionCount = chartObj.optInt("sectionCount", 0),
            totalNotes = chartObj.optInt("totalNotes", 0),
            playerNotes = chartObj.optInt("playerNotes", 0),
            opponentNotes = chartObj.optInt("opponentNotes", 0),
            sustainNotes = chartObj.optInt("sustainNotes", 0),
            durationMs = chartObj.optDouble("durationMs", 0.0),
            densityBuckets = intList(chartObj.optJSONArray("densityBuckets")),
            sourcePath = optNullableString(chartObj, "sourcePath"),
            introUi = introUi,
            sections = sections,
            notes = chartNotes,
            events = chartEvents
        )
    }

    fun parseSparrowFrameInfo(rawJson: String): SparrowFrameInfo {
        return try {
            parseSparrowFrameObject(JSONObject(rawJson))
        } catch (_: Exception) {
            SparrowFrameInfo()
        }
    }

    fun parseGameplayStep(rawJson: String): GameplayStep {
        return try {
            val obj = JSONObject(rawJson)
            val entArr = obj.optJSONArray("entities") ?: JSONArray()
            val entities = buildList {
                for (i in 0 until entArr.length()) {
                    val e = entArr.optJSONObject(i) ?: continue
                    val frameObj = e.optJSONObject("frame")
                    add(
                        GameplayEntityFrame(
                            id = e.optString("id", ""),
                            displayName = e.optString("displayName", ""),
                            role = e.optString("role", "decoration"),
                            x = e.optDouble("x", 0.0).toFloat(),
                            y = e.optDouble("y", 0.0).toFloat(),
                            width = e.optDouble("width", 200.0).toFloat(),
                            height = e.optDouble("height", 200.0).toFloat(),
                            scale = e.optDouble("scale", 1.0).toFloat(),
                            opacity = e.optDouble("opacity", 1.0).toFloat(),
                            rotationDeg = e.optDouble("rotationDeg", 0.0).toFloat(),
                            flipX = e.optBoolean("flipX", false),
                            visible = e.optBoolean("visible", true),
                            preloadRequested = e.optBoolean("preloadRequested", false),
                            retired = e.optBoolean("retired", false),
                            texturePath = optNullableString(e, "texturePath"),
                            frame = frameObj?.let { parseSparrowFrameObject(it) }
                        )
                    )
                }
            }

            val notesArr = obj.optJSONArray("visibleNotes") ?: JSONArray()
            val notes = buildList {
                for (i in 0 until notesArr.length()) {
                    val n = notesArr.optJSONObject(i) ?: continue
                    add(
                        VisibleNote(
                            id = n.optLong("id", 0L),
                            timeMs = n.optDouble("timeMs", 0.0),
                            direction = n.optInt("direction", 0),
                            isPlayer = n.optBoolean("isPlayer", true),
                            sustainMs = n.optDouble("sustainMs", 0.0),
                            headHit = n.optBoolean("headHit", false),
                            noteType = n.optString("noteType", "default"),
                            noteKindCode = n.optInt("noteKindCode", 0)
                        )
                    )
                }
            }

            val strumsArr = obj.optJSONArray("strumOverrides") ?: JSONArray()
            val strumOverrides = buildList {
                for (i in 0 until strumsArr.length()) {
                    val s = strumsArr.optJSONObject(i) ?: continue
                    add(
                        StrumOverrideSnapshot(
                            offsetX = s.optDouble("offsetX", 0.0).toFloat(),
                            offsetY = s.optDouble("offsetY", 0.0).toFloat(),
                            angle = s.optDouble("angle", 0.0).toFloat(),
                            scale = s.optDouble("scale", 1.0).toFloat(),
                            alpha = s.optDouble("alpha", 1.0).toFloat()
                        )
                    )
                }
            }

            val dynArr = obj.optJSONArray("dynamicItems") ?: JSONArray()
            val dynamicItems = buildList {
                for (i in 0 until dynArr.length()) {
                    val d = dynArr.optJSONObject(i) ?: continue
                    add(
                        DynamicScriptItemSnapshot(
                            id = d.optString("id", ""),
                            kind = d.optString("kind", "graphic"),
                            isHud = d.optBoolean("isHud", true),
                            visible = d.optBoolean("visible", true),
                            x = d.optDouble("x", 0.0).toFloat(),
                            y = d.optDouble("y", 0.0).toFloat(),
                            width = d.optDouble("width", 100.0).toFloat(),
                            height = d.optDouble("height", 100.0).toFloat(),
                            opacity = d.optDouble("opacity", 1.0).toFloat(),
                            angle = d.optDouble("angle", 0.0).toFloat(),
                            colorArgb = d.optLong("colorArgb", 0xFFFFFFFFL),
                            text = d.optString("text", "")
                        )
                    )
                }
            }

            val gpDialogueObj = obj.optJSONObject("dialogue")
            val gpDialogue = if (gpDialogueObj != null) {
                GameplayDialogueState(
                    active = gpDialogueObj.optBoolean("active", false),
                    lineIndex = gpDialogueObj.optInt("lineIndex", 0),
                    totalLines = gpDialogueObj.optInt("totalLines", 0),
                    skipAllowed = gpDialogueObj.optBoolean("skipAllowed", true),
                    speaker = gpDialogueObj.optString("speaker", ""),
                    displayName = gpDialogueObj.optString("displayName", ""),
                    side = gpDialogueObj.optString("side", "left"),
                    expression = gpDialogueObj.optString("expression", "normal"),
                    boxState = gpDialogueObj.optString("boxState", "normal"),
                    speed = gpDialogueObj.optDouble("speed", 0.045).toFloat().coerceIn(0.008f, 0.25f),
                    sound = gpDialogueObj.optString("sound", ""),
                    text = gpDialogueObj.optString("text", ""),
                    portraitEntityId = optNullableString(gpDialogueObj, "portraitEntityId")
                )
            } else {
                GameplayDialogueState()
            }

            val gpVideoObj = obj.optJSONObject("video")
            val gpVideo = if (gpVideoObj != null) {
                GameplayVideoState(
                    active = gpVideoObj.optBoolean("active", false),
                    phase = gpVideoObj.optInt("phase", 0),
                    clipId = gpVideoObj.optString("clipId", ""),
                    filePath = gpVideoObj.optString("filePath", ""),
                    layer = gpVideoObj.optInt("layer", 2),
                    pauseSong = gpVideoObj.optBoolean("pauseSong", false),
                    muteAudio = gpVideoObj.optBoolean("muteAudio", false),
                    loopClip = gpVideoObj.optBoolean("loopClip", false),
                    skipAllowed = gpVideoObj.optBoolean("skipAllowed", false),
                    fit16_9 = gpVideoObj.optBoolean("fit16_9", true),
                    volume = gpVideoObj.optDouble("volume", 1.0).toFloat().coerceIn(0f, 1f),
                    nonce = gpVideoObj.optInt("nonce", 0),
                    preloadClipId = gpVideoObj.optString("preloadClipId", ""),
                    preloadFilePath = gpVideoObj.optString("preloadFilePath", ""),
                    preloadNonce = gpVideoObj.optInt("preloadNonce", 0)
                )
            } else {
                GameplayVideoState()
            }

            GameplayStep(
                active = obj.optBoolean("active", false),
                songPosMs = obj.optDouble("songPosMs", 0.0),
                durationMs = obj.optDouble("durationMs", 0.0),
                scrollSpeed = obj.optDouble("scrollSpeed", 1.8),
                activeBpm = obj.optDouble("activeBpm", 120.0),
                beatPhase = obj.optDouble("beatPhase", 0.0).toFloat(),
                downscroll = obj.optBoolean("downscroll", false),
                controlMode = obj.optString("controlMode", "tap_arrows"),
                holdingLanesMask = obj.optInt("holdingLanesMask", 0),
                opponentHoldingLanesMask = obj.optInt("opponentHoldingLanesMask", 0),
                countdownStage = obj.optInt("countdownStage", -1),
                countdownLabel = obj.optString("countdownLabel", ""),
                countdownProgress = obj.optDouble("countdownProgress", 0.0).toFloat(),
                cameraZoom = obj.optDouble("cameraZoom", 1.0).toFloat(),
                cameraShake = obj.optDouble("cameraShake", 0.0).toFloat(),
                cameraX = obj.optDouble("cameraX", 640.0).toFloat(),
                cameraY = obj.optDouble("cameraY", 360.0).toFloat(),
                virtualWidth = obj.optDouble("virtualWidth", 1280.0).toFloat(),
                virtualHeight = obj.optDouble("virtualHeight", 720.0).toFloat(),
                score = obj.optLong("score", 0L),
                combo = obj.optInt("combo", 0),
                maxCombo = obj.optInt("maxCombo", 0),
                hits = obj.optInt("hits", 0),
                misses = obj.optInt("misses", 0),
                accuracyPct = obj.optDouble("accuracyPct", 100.0).toFloat(),
                health = obj.optDouble("health", 0.5).toFloat(),
                lastJudgement = obj.optString("lastJudgement", ""),
                ratingCode = obj.optInt("ratingCode", 0),
                ratingEventId = obj.optInt("ratingEventId", 0),
                splashEventId = obj.optInt("splashEventId", 0),
                splashLane = obj.optInt("splashLane", 0),
                splashLanesMask = obj.optInt("splashLanesMask", 0),
                hudVisible = obj.optBoolean("hudVisible", true),
                hudOpacity = obj.optDouble("hudOpacity", 1.0).toFloat(),
                hudZoom = obj.optDouble("hudZoom", 1.0).toFloat(),
                healthBarVisible = obj.optBoolean("healthBarVisible", true),
                healthBarAlpha = obj.optDouble("healthBarAlpha", 1.0).toFloat().coerceIn(0f, 1f),
                healthBarOffsetX = obj.optDouble("healthBarOffsetX", 0.0).toFloat(),
                healthBarOffsetY = obj.optDouble("healthBarOffsetY", 0.0).toFloat(),
                opponentHealthBarColorArgb = obj.optLong("opponentHealthBarColorArgb", 0xFFE11D48L),
                playerHealthBarColorArgb = obj.optLong("playerHealthBarColorArgb", 0xFF22C55EL),
                arrowsVisible = obj.optBoolean("arrowsVisible", true),
                arrowsOpacity = obj.optDouble("arrowsOpacity", 1.0).toFloat(),
                screenBlackoutAlpha = obj.optDouble("screenBlackoutAlpha", 0.0).toFloat(),
                flashColorArgb = obj.optLong("flashColorArgb", 0xFFFFFFFFL),
                flashAlpha = obj.optDouble("flashAlpha", 0.0).toFloat(),
                flashOverHud = obj.optBoolean("flashOverHud", false),
                vignetteColorArgb = obj.optLong("vignetteColorArgb", 0xFFEF4444L),
                vignetteAlpha = obj.optDouble("vignetteAlpha", 0.0).toFloat(),
                vignetteWidth = obj.optDouble("vignetteWidth", 0.24).toFloat(),
                vignettePulse = obj.optDouble("vignettePulse", 0.35).toFloat(),
                vignetteOverHud = obj.optBoolean("vignetteOverHud", false),
                activePlayerIdx = obj.optInt("activePlayerIdx", -1),
                activeOpponentIdx = obj.optInt("activeOpponentIdx", -1),
                paused = obj.optBoolean("paused", false),
                finished = obj.optBoolean("finished", false),
                gameOver = obj.optBoolean("gameOver", false),
                gameOverPhase = obj.optInt("gameOverPhase", 0),
                botplay = obj.optBoolean("botplay", false),
                practiceMode = obj.optBoolean("practiceMode", false),
                weekMode = obj.optBoolean("weekMode", false),
                weekName = obj.optString("weekName", ""),
                songTitle = obj.optString("songTitle", ""),
                weekSongIndex = obj.optInt("weekSongIndex", 0).coerceAtLeast(0),
                weekTotalSongs = obj.optInt("weekTotalSongs", 1).coerceAtLeast(1),
                hasNextWeekSong = obj.optBoolean("hasNextWeekSong", false),
                weekCumulativeScore = obj.optLong("weekCumulativeScore", 0L),
                weekCumulativeMisses = obj.optInt("weekCumulativeMisses", 0).coerceAtLeast(0),
                activeSceneIndex = obj.optInt("activeSceneIndex", 0).coerceAtLeast(0),
                activeSceneName = obj.optString("activeSceneName", "Escena 1"),
                sceneRevision = obj.optInt("sceneRevision", 0).coerceAtLeast(0),
                preloadSceneIndex = obj.optInt("preloadSceneIndex", -1),
                dialogue = gpDialogue,
                video = gpVideo,
                scriptErrors = stringList(obj.optJSONArray("scriptErrors")),
                scriptLogs = stringList(obj.optJSONArray("scriptLogs")),
                entities = entities,
                visibleNotes = notes,
                strumOverrides = strumOverrides,
                dynamicItems = dynamicItems
            )
        } catch (_: Exception) {
            GameplayStep()
        }
    }

    fun parseIconSheetSliceResult(rawJson: String): IconSheetSliceResult {
        return try {
            val obj = JSONObject(rawJson)
            val ok = obj.optBoolean("ok", false)
            val message = obj.optString("message", "")
            val data = obj.optJSONObject("data") ?: obj
            val itemsArr = data.optJSONArray("items") ?: JSONArray()
            val items = buildList(itemsArr.length()) {
                for (i in 0 until itemsArr.length()) {
                    val it = itemsArr.optJSONObject(i) ?: continue
                    val path = it.optString("filePath", "")
                    if (path.isBlank()) continue
                    add(
                        IconSheetSliceItem(
                            index = it.optInt("index", i),
                            label = it.optString("label", "Ícono #${i + 1}"),
                            filePath = path,
                            width = it.optInt("width", 0),
                            height = it.optInt("height", 0)
                        )
                    )
                }
            }
            IconSheetSliceResult(
                ok = ok,
                message = message,
                detectedCols = data.optInt("detectedCols", 0),
                detectedRows = data.optInt("detectedRows", 0),
                usedXml = data.optBoolean("usedXml", false),
                sheetWidth = data.optInt("sheetWidth", 0),
                sheetHeight = data.optInt("sheetHeight", 0),
                items = items
            )
        } catch (e: Exception) {
            IconSheetSliceResult(
                ok = false,
                message = "Error leyendo recorte de hoja de íconos: ${e.message}"
            )
        }
    }
}

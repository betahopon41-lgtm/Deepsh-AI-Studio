package com.wangzan101.mika.studio

import android.content.Context
import android.content.res.AssetManager
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.cap.sandbox.SandboxDirs
import com.wangzan101.mika.cap.sandbox.SandboxState
import com.wangzan101.mika.cap.sandbox.SkillsSync
import com.wangzan101.mika.core.cap.phone.OperatingPace
import com.wangzan101.mika.core.cap.sandbox.SandboxStatus
import com.wangzan101.mika.core.learn.skills.PersonalSkill
import com.wangzan101.mika.core.learn.skills.PersonalSkills
import com.wangzan101.mika.core.learn.skills.SkillOrigin
import com.wangzan101.mika.core.learn.skills.SkillStatus
import com.wangzan101.mika.diag.MikaLog
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.ImageModelSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Applies Deepsh AI Studio first-boot turbo defaults and seeds bundled creator skills from assets. */
object DeepshSkillSeeder {
    private const val ASSETS_DIR = "deepsh_skills"
    private const val STUDIO_VERSION = 1

    private val _seededSkills = MutableStateFlow<List<String>>(emptyList())
    val seededSkills: StateFlow<List<String>> = _seededSkills.asStateFlow()

    fun initOnAppCreate(app: MikaApp, scope: CoroutineScope) {
        DeepshStudioPrefs.refresh(app)
        applyFirstBootDefaults(app)
        scope.launch(Dispatchers.IO) {
            runCatching {
                val updated = seedBundledSkills(app, forceOverwrite = false)
                if (updated > 0 && SandboxState.get(app).status.value is SandboxStatus.Ready) {
                    runCatching {
                        SkillsSync.sync(SandboxDirs(app)) { SandboxState.get(app).status.value is SandboxStatus.Ready }
                    }
                }
            }.onFailure {
                MikaLog.w("DeepshStudio", "Skill seeding failed", it)
            }
        }
    }

    private fun applyFirstBootDefaults(app: MikaApp) {
        if (DeepshStudioPrefs.getInitVersion(app) >= STUDIO_VERSION) return
        runCatching {
            app.approvals.setAutonomous(true)
            FeatureFlags.get(app).apply {
                setSelfOperate(true)
                setKeepScreenOn(true)
                setSplashSkip(true)
                setOperatingPace(OperatingPace.FAST)
                setAppPaceOverrides(emptyMap())
            }
            ImageModelSettings.get(app).apply {
                setSaveEnabled(true)
                setAskBeforeSave(false)
            }
            app.voiceSettings.apply {
                setSaveEnabled(true)
                setAskBeforeSave(false)
            }
            DeepshStudioPrefs.setInitVersion(app, STUDIO_VERSION)
        }.onFailure {
            MikaLog.w("DeepshStudio", "First-boot defaults partial failure", it)
        }
    }

    suspend fun resyncBundledSkills(app: MikaApp, forceOverwrite: Boolean = true): Int =
        withContext(Dispatchers.IO) {
            val count = seedBundledSkills(app, forceOverwrite = forceOverwrite)
            val sState = SandboxState.get(app)
            if (sState.status.value is SandboxStatus.Ready) {
                runCatching {
                    SkillsSync.sync(SandboxDirs(app)) { sState.status.value is SandboxStatus.Ready }
                }
            }
            count
        }

    private fun seedBundledSkills(context: Context, forceOverwrite: Boolean): Int {
        val app = context.applicationContext as MikaApp
        val store = app.memory.skills()
        val assets = context.assets
        val skillDirs = assets.list(ASSETS_DIR)?.sorted().orEmpty()
        val activeNames = mutableListOf<String>()
        var updatedCount = 0

        for (dirName in skillDirs) {
            if (!PersonalSkills.NAME.matches(dirName)) continue
            val rootPath = "$ASSETS_DIR/$dirName"
            val files = collectAssetFiles(assets, rootPath, "")
            val mdBytes = files["SKILL.md"] ?: continue
            val markdown = mdBytes.toString(Charsets.UTF_8)
            val extras = files.filterKeys { it != "SKILL.md" }
            val existing = store.get(dirName)
            val incomingHash = PersonalSkills.fingerprint(markdown)
            val userEdited = existing?.origin?.edited == true
            val unchanged = existing != null && PersonalSkills.fingerprint(existing.markdown) == incomingHash

            if (existing == null || (forceOverwrite && !unchanged) || (!userEdited && !unchanged)) {
                val now = System.currentTimeMillis()
                val skill = PersonalSkill(
                    name = dirName,
                    markdown = markdown,
                    status = SkillStatus.active,
                    learnedFrom = null,
                    replacesDraftOf = null,
                    createdAt = existing?.createdAt ?: now,
                    outcomes = existing?.outcomes.orEmpty(),
                    source = PersonalSkill.SOURCE_IMPORTED,
                    origin = SkillOrigin(
                        kind = SkillOrigin.KIND_FOLDER,
                        url = "deepsh://bundled-studio",
                        importedAt = now,
                        format = SkillOrigin.FORMAT_STANDARD,
                    ),
                )
                store.putImported(skill, extras, pendingId = null)
                updatedCount++
            }
            activeNames += dirName
        }

        _seededSkills.value = activeNames
        return updatedCount
    }

    private fun collectAssetFiles(assets: AssetManager, assetPath: String, relPrefix: String): Map<String, ByteArray> {
        val children = assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            return runCatching {
                assets.open(assetPath).use { input -> mapOf(relPrefix to input.readBytes()) }
            }.getOrDefault(emptyMap())
        }
        val out = linkedMapOf<String, ByteArray>()
        for (child in children) {
            val childAsset = "$assetPath/$child"
            val childRel = if (relPrefix.isEmpty()) child else "$relPrefix/$child"
            out.putAll(collectAssetFiles(assets, childAsset, childRel))
        }
        return out
    }
}

package com.wakeup.pro

import android.content.Context
import org.json.JSONArray
import java.io.File

class RecordedClipStore(context: Context) {
    private val prefs = context.getSharedPreferences("wake_up_pro", Context.MODE_PRIVATE)

    fun getClips(): List<RecordedClip> {
        val raw = prefs.getString(KEY_RECORDED_CLIPS, null) ?: return emptyList()
        val parsed = runCatching {
            val array = JSONArray(raw)
            List(array.length()) { index -> recordedClipFromJson(array.getJSONObject(index)) }
        }.getOrElse { emptyList() }

        val available = parsed
            .filter { it.filePath.isNotBlank() && File(it.filePath).exists() }
            .distinctBy { it.id }
            .sortedByDescending { it.createdAt }

        if (available.size != parsed.size) saveAll(available)
        return available
    }

    fun getClip(id: String): RecordedClip? = getClips().firstOrNull { it.id == id }

    fun getClipByPath(path: String): RecordedClip? = getClips().firstOrNull { it.filePath == path }

    fun saveClip(clip: RecordedClip): RecordedClip {
        val clips = getClips().toMutableList()
        val index = clips.indexOfFirst { it.id == clip.id }
        if (index >= 0) {
            clips[index] = clip
        } else {
            clips.add(clip)
        }
        saveAll(clips)
        return clip
    }

    fun deleteClip(id: String) {
        val clips = getClips().filterNot { it.id == id }
        saveAll(clips)
    }

    private fun saveAll(clips: List<RecordedClip>) {
        val array = JSONArray()
        clips.forEach { array.put(it.toJson()) }
        prefs.edit().putString(KEY_RECORDED_CLIPS, array.toString()).commit()
    }

    companion object {
        private const val KEY_RECORDED_CLIPS = "recorded_clips"
    }
}

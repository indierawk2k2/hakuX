package com.rfandango.haku_x.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What a hotkey does in a game (NativeCoreActivity.runHotkey), by the id it's stored under. */
enum class HotkeyAction(val id: String) {
  /** Close the game, as the menu's Exit: back to the frontend that launched it, or the library. */
  EXIT("exit"),
  /** Open the game's menu (the game stops while it's open). */
  MENU("menu"),
  /** Save a state to the hotkeys' slot (Hotkeys.slot), as the menu's Save state does to the slot chosen. */
  SAVE_STATE("save_state"),
  /** Load the state in the hotkeys' slot, as the menu's Load state. */
  LOAD_STATE("load_state"),
  /** Show or hide the FPS counter for the rest of the game (the setting stays as it is). */
  FPS("fps"),
}

/**
 * The controllers' hotkeys: a modifier button (none: no hotkeys) and the
 * buttons that, pressed while it is held, run each action instead of
 * reaching the game (input/HotkeyLayer). The buttons are any controller's
 * Android inputs, as a mapping binds them (Binding: a key, or an axis's
 * direction such as a trigger's).
 *
 * Stored in hotkeys.json in the app's folder on the shared storage
 * (Android/data/<package>/files), read afresh as each game starts (the game
 * runs in its own process): a frontend's setup can write it there without
 * the app. Unknown action ids are kept as they are.
 */
data class Hotkeys(
  val modifier: Binding? = null,
  /** action id -> its buttons */
  val actions: Map<String, List<Binding>> = emptyMap(),
  /** The savestate slot Save state and Load state use (1-SaveStateStore.SLOTS). */
  val slot: Int = 1,
) {
  fun toJson(): JSONObject = JSONObject().apply {
    put("modifier", modifier?.encode() ?: "")
    put("slot", slot)
    put("actions", JSONObject().apply {
      for ((id, list) in actions) if (list.isNotEmpty()) put(id, JSONArray(list.map { it.encode() }))
    })
  }

  companion object {
    private const val FILE = "hotkeys.json"

    fun file(context: Context) = File(context.getExternalFilesDir(null) ?: context.filesDir, FILE)

    fun fromJson(o: JSONObject): Hotkeys {
      val a = o.optJSONObject("actions") ?: JSONObject()
      val actions = a.keys().asSequence().associateWith { id ->
        val arr = a.optJSONArray(id)
        if (arr == null) {
          listOfNotNull(Binding.decode(a.optString(id)))
        } else {
          (0 until arr.length()).mapNotNull { Binding.decode(arr.optString(it)) }
        }
      }
      val slot = o.optInt("slot", 1).coerceIn(1, SaveStateStore.SLOTS)
      return Hotkeys(Binding.decode(o.optString("modifier")), actions, slot)
    }

    fun load(context: Context): Hotkeys {
      val f = file(context)
      if (!f.exists()) return Hotkeys()
      return try {
        fromJson(JSONObject(f.readText()))
      } catch (_: Exception) {
        Hotkeys()
      }
    }

    fun save(context: Context, h: Hotkeys) {
      val f = file(context)
      val tmp = File(f.parentFile, "$FILE.tmp")
      tmp.writeText(h.toJson().toString(2))
      tmp.renameTo(f)
    }
  }
}

package com.biofeedback.kinematics.config

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

val AppJson = Json {
    prettyPrint = true
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/** Persistenza locale dei profili (file JSON nella memoria privata dell'app). */
class ProfileRepository(context: Context) {
    private val file = File(context.filesDir, "profiles.json")
    private val prefs = context.getSharedPreferences("biofeedback", Context.MODE_PRIVATE)
    private val ser = ListSerializer(Profile.serializer())

    fun load(): List<Profile> {
        val defaults = DefaultProfiles.all()
        val user = runCatching { AppJson.decodeFromString(ser, file.readText()) }.getOrDefault(emptyList())
        // i profili predefiniti non modificati restano allineati alla versione dell'app,
        // quelli modificati dall'utente (stesso id salvato) vengono mantenuti
        val userIds = user.map { it.id }.toSet()
        return user + defaults.filter { it.id !in userIds }
    }

    fun save(list: List<Profile>) {
        file.writeText(AppJson.encodeToString(ser, list))
    }

    var activeId: String
        get() = prefs.getString("active_profile", "builtin-demo") ?: "builtin-demo"
        set(v) { prefs.edit().putString("active_profile", v).apply() }

    var visibleTiles: Set<String>
        get() = prefs.getStringSet("tiles", null) ?: setOf("tilt", "angvel", "linacc", "angle", "osc", "disp")
        set(v) { prefs.edit().putStringSet("tiles", v).apply() }
}

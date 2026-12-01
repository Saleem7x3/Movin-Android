package com.example.backend

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.state.AppThemeMode
import java.security.SecureRandom
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.movinDataStore: DataStore<Preferences> by preferencesDataStore(name = "movin_prefs")

data class MovinStoredPrefs(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val isInitialized: Boolean = false,
    val rootStoragePath: String = "/sdcard/moving/media",
    val autoStartOnBoot: Boolean = true,
    val keepWifiAwake: Boolean = true,
    val mdnsEnabled: Boolean = true,
    val httpPort: Int = 8080,
    val sshPort: Int = 8022,
    val webDavUsername: String = "movin_admin",
    val webDavPassword: String = "",
    val apiToken: String = "",
)

class MovinPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val IS_INITIALIZED = booleanPreferencesKey("is_initialized")
        val ROOT_PATH = stringPreferencesKey("root_storage_path")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val KEEP_WIFI_AWAKE = booleanPreferencesKey("keep_wifi_awake")
        val MDNS_ENABLED = booleanPreferencesKey("mdns_enabled")
        val HTTP_PORT = intPreferencesKey("custom_http_port")
        val SSH_PORT = intPreferencesKey("custom_ssh_port")
        val WEBDAV_USER = stringPreferencesKey("webdav_username")
        val WEBDAV_PASS = stringPreferencesKey("webdav_password")
        val API_TOKEN = stringPreferencesKey("api_token")
    }

    val prefsFlow: Flow<MovinStoredPrefs> = context.movinDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: AppThemeMode.SYSTEM.name
        val theme = runCatching { AppThemeMode.valueOf(themeStr) }.getOrDefault(AppThemeMode.SYSTEM)
        MovinStoredPrefs(
            themeMode = theme,
            isInitialized = prefs[Keys.IS_INITIALIZED] ?: false,
            rootStoragePath = prefs[Keys.ROOT_PATH] ?: "/sdcard/moving/media",
            autoStartOnBoot = prefs[Keys.AUTO_START_BOOT] ?: true,
            keepWifiAwake = prefs[Keys.KEEP_WIFI_AWAKE] ?: true,
            mdnsEnabled = prefs[Keys.MDNS_ENABLED] ?: true,
            httpPort = prefs[Keys.HTTP_PORT] ?: 8080,
            sshPort = prefs[Keys.SSH_PORT] ?: 8022,
            webDavUsername = prefs[Keys.WEBDAV_USER] ?: "movin_admin",
            webDavPassword = prefs[Keys.WEBDAV_PASS] ?: "",
            apiToken = prefs[Keys.API_TOKEN] ?: "",
        )
    }

    suspend fun ensureGeneratedCredentials(): MovinStoredPrefs {
        context.movinDataStore.edit { prefs ->
            if (prefs[Keys.WEBDAV_PASS].isNullOrEmpty()) {
                prefs[Keys.WEBDAV_PASS] = generateRandomSecret(14)
            }
            if (prefs[Keys.API_TOKEN].isNullOrEmpty()) {
                prefs[Keys.API_TOKEN] = generateRandomSecret(32)
            }
            if (prefs[Keys.WEBDAV_USER].isNullOrEmpty()) {
                prefs[Keys.WEBDAV_USER] = "movin_admin"
            }
        }
        return prefsFlow.first()
    }

    suspend fun getSnapshot(): MovinStoredPrefs = ensureGeneratedCredentials()

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.movinDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setInitialized(initialized: Boolean) {
        context.movinDataStore.edit { it[Keys.IS_INITIALIZED] = initialized }
    }

    suspend fun setRootStoragePath(path: String) {
        context.movinDataStore.edit { it[Keys.ROOT_PATH] = path }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        context.movinDataStore.edit { it[Keys.AUTO_START_BOOT] = enabled }
    }

    suspend fun setKeepWifiAwake(enabled: Boolean) {
        context.movinDataStore.edit { it[Keys.KEEP_WIFI_AWAKE] = enabled }
    }

    suspend fun setMdnsEnabled(enabled: Boolean) {
        context.movinDataStore.edit { it[Keys.MDNS_ENABLED] = enabled }
    }

    suspend fun setCustomPorts(httpPort: Int, sshPort: Int) {
        context.movinDataStore.edit {
            it[Keys.HTTP_PORT] = httpPort
            it[Keys.SSH_PORT] = sshPort
        }
    }

    suspend fun clearAll() {
        context.movinDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    suspend fun resetAll(preserveTheme: AppThemeMode) {
        context.movinDataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.THEME_MODE] = preserveTheme.name
            prefs[Keys.WEBDAV_PASS] = generateRandomSecret(14)
            prefs[Keys.API_TOKEN] = generateRandomSecret(32)
            prefs[Keys.WEBDAV_USER] = "movin_admin"
        }
    }

    companion object {
        private const val SECRET_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
        private val secureRandom = SecureRandom()

        fun generateRandomSecret(length: Int): String = buildString(length) {
            repeat(length) {
                append(SECRET_ALPHABET[secureRandom.nextInt(SECRET_ALPHABET.length)])
            }
        }
    }
}

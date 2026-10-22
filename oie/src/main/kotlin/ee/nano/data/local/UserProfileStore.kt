package ee.nano.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ee.nano.domain.enum.DefaultTab
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UserProfileStore(context: Context) : ISyncProfileStore {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _showSymptomsFlow = MutableStateFlow(getShowSymptoms())
    override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()

    private val _themeModeFlow = MutableStateFlow(getThemeMode())
    override val themeModeFlow: StateFlow<ThemeMode> = _themeModeFlow.asStateFlow()

    private val lock = Any()

    private val _profileFlow = MutableStateFlow(get())
    override val profileFlow: StateFlow<UserProfile> = _profileFlow.asStateFlow()

    private val _languageFlow = MutableStateFlow(getLanguage())
    override val languageFlow: StateFlow<AppLanguage> = _languageFlow.asStateFlow()

    override fun get(): UserProfile = UserProfile(
        nickname         = prefs.getString(KEY_NICKNAME, "") ?: "",
        avatar           = prefs.getString(KEY_AVATAR, "🦊") ?: "🦊",
        role             = UserRole.fromKey(prefs.getString(KEY_ROLE, null)),
        firebaseUid      = prefs.getString(KEY_FIREBASE_UID, null),
        pairingCode      = prefs.getString(KEY_PAIRING_CODE, null),
        defaultTab       = DefaultTab.fromKeyOrNull(prefs.getString(KEY_DEFAULT_TAB, null)),
        selectedStation  = prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id),
        showSymptoms     = prefs.getBoolean(KEY_SHOW_SYMPTOMS, true),
        isInactive       = prefs.getBoolean(KEY_IS_INACTIVE, false),
        pendingDeletion  = prefs.getBoolean(KEY_PENDING_DELETION, false)
    )

    private inline fun write(block: () -> Unit) {
        synchronized(lock) {
            block()
            _profileFlow.value = get()
            _languageFlow.value = getLanguage()
        }
    }

    override fun getLanguage(): AppLanguage =
        if (prefs.getString(KEY_LANGUAGE, "et") == "en") AppLanguage.EN else AppLanguage.ET

    override fun setLanguage(lang: AppLanguage) = write {
        prefs.edit().putString(KEY_LANGUAGE, if (lang == AppLanguage.EN) "en" else "et").apply()
    }

    override fun save(profile: UserProfile) = write {
        val ed = prefs.edit()
        ed.putString(KEY_NICKNAME, profile.nickname)
        ed.putString(KEY_AVATAR, profile.avatar)
        ed.putString(KEY_ROLE, profile.role.key)
        if (profile.firebaseUid != null) ed.putString(KEY_FIREBASE_UID, profile.firebaseUid)
        else ed.remove(KEY_FIREBASE_UID)
        if (profile.pairingCode != null) ed.putString(KEY_PAIRING_CODE, profile.pairingCode)
        else ed.remove(KEY_PAIRING_CODE)
        ed.putString(KEY_DEFAULT_TAB, profile.defaultTab?.key.orEmpty())
        ed.putInt(KEY_SELECTED_STATION, profile.selectedStation)
        ed.putBoolean(KEY_SHOW_SYMPTOMS, profile.showSymptoms)
        ed.putBoolean(KEY_IS_INACTIVE, profile.isInactive)
        ed.putBoolean(KEY_PENDING_DELETION, profile.pendingDeletion)
        ed.apply()
        _showSymptomsFlow.value = profile.showSymptoms
    }

    override fun isSetupComplete(): Boolean =
        prefs.getString(KEY_NICKNAME, null)?.isNotBlank() == true

    override fun setFirebaseUid(uid: String) = write {
        val ed = prefs.edit().putString(KEY_FIREBASE_UID, uid)
        val stored = prefs.getString(KEY_FIREBASE_UID, null)
        if (stored != null && stored != uid) {
            ed.putBoolean(KEY_IS_INACTIVE, false)
            ed.putBoolean(KEY_PENDING_DELETION, false)
            ed.remove(KEY_PAIRING_CODE)
            ed.putStringSet(KEY_IDENTITY_SWITCH_FROM, pendingIdentitySwitches() + stored - uid)
        }
        ed.apply()
    }

    override fun pendingIdentitySwitches(): Set<String> = stringSet(KEY_IDENTITY_SWITCH_FROM)

    override fun dependentsToAdopt(): Set<String> = stringSet(KEY_DEPENDENTS_TO_ADOPT)

    override fun addDependentsToAdopt(ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) { prefs.edit(commit = true) { putStringSet(KEY_DEPENDENTS_TO_ADOPT, dependentsToAdopt() + ids) } }
    }

    override fun removeDependentToAdopt(id: String) {
        synchronized(lock) {
            val left = dependentsToAdopt() - id
            prefs.edit { if (left.isEmpty()) remove(KEY_DEPENDENTS_TO_ADOPT) else putStringSet(KEY_DEPENDENTS_TO_ADOPT, left) }
        }
    }

    override fun unlinkedChildIds(): Set<String> = stringSet(KEY_UNLINKED_CHILD_IDS)

    override fun addUnlinkedChildId(uid: String) {
        synchronized(lock) { prefs.edit { putStringSet(KEY_UNLINKED_CHILD_IDS, unlinkedChildIds() + uid) } }
    }

    override fun removeUnlinkedChildIds(ids: Set<String>) {
        synchronized(lock) {
            val current = unlinkedChildIds()
            if (ids.none { it in current }) return
            val left = current - ids
            prefs.edit { if (left.isEmpty()) remove(KEY_UNLINKED_CHILD_IDS) else putStringSet(KEY_UNLINKED_CHILD_IDS, left) }
        }
    }

    override fun finishIdentitySwitch(oldUids: Set<String>) {
        synchronized(lock) {
            val left = pendingIdentitySwitches() - oldUids
            prefs.edit {
                oldUids.forEach { remove(knownDependentIdsKey(it)).remove(shownMessageIdsKey(it)) }
                if (left.isEmpty()) remove(KEY_IDENTITY_SWITCH_FROM) else putStringSet(KEY_IDENTITY_SWITCH_FROM, left)
            }
        }
    }

    private fun stringSet(key: String): Set<String> = prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    override fun setPairingCode(code: String?) = write {
        if (code != null) prefs.edit().putString(KEY_PAIRING_CODE, code).apply()
        else              prefs.edit().remove(KEY_PAIRING_CODE).apply()
    }

    override fun setDefaultTab(tab: DefaultTab) = write {
        prefs.edit().putString(KEY_DEFAULT_TAB, tab.key).apply()
    }

    override fun savePersonName(uid: String, name: String) {
        prefs.edit().putString(personNameKey(uid), name).apply()
    }

    override fun savePersonInactive(uid: String, inactive: Boolean) {
        prefs.edit().putBoolean(personInactiveKey(uid), inactive).apply()
    }

    override fun isPersonInactive(uid: String): Boolean = prefs.getBoolean(personInactiveKey(uid), false)

    override fun getPersonName(uid: String?): String? {
        if (uid == null) return get().nickname
        return prefs.getString(personNameKey(uid), null)
    }

    override fun savePersonAvatar(uid: String, avatar: String) = prefs.edit { putString(personAvatarKey(uid), avatar) }

    override fun getPersonAvatar(uid: String): String? = prefs.getString(personAvatarKey(uid), null)

    override fun savePersonType(uid: String, type: String) {
        prefs.edit().putString(personTypeKey(uid), type).apply()
    }

    override fun getPersonType(uid: String): String? {
        return prefs.getString(personTypeKey(uid), null)
    }

    override fun clearPerson(uid: String) {
        prefs.edit()
            .remove(personNameKey(uid))
            .remove(personTypeKey(uid))
            .remove(personAvatarKey(uid))
            .remove(personInactiveKey(uid))
            .apply()
    }

    override fun removedDependentHeldSince(uid: String): Long? =
        personHeldKey(uid).let { key -> if (prefs.contains(key)) prefs.getLong(key, 0L) else null }

    override fun holdRemovedDependent(uid: String, sinceMillis: Long) = prefs.edit { putLong(personHeldKey(uid), sinceMillis) }

    override fun releaseRemovedDependent(uid: String) {
        if (prefs.contains(personHeldKey(uid))) prefs.edit { remove(personHeldKey(uid)) }
    }

    private fun personNameKey(uid: String) = "person_name_$uid"
    private fun personTypeKey(uid: String) = "person_type_$uid"
    private fun personInactiveKey(uid: String) = "person_inactive_$uid"
    private fun personAvatarKey(uid: String) = "person_avatar_$uid"
    private fun personHeldKey(uid: String) = "person_removal_held_$uid"

    override fun setSelectedStation(stationId: Int) = write {
        prefs.edit().putInt(KEY_SELECTED_STATION, stationId).apply()
    }

    override fun getSelectedStation(): OieStation =
        OieStation.fromIdOrDefault(prefs.getInt(KEY_SELECTED_STATION, OieStation.DEFAULT.id))

    override fun getShowSymptoms(): Boolean = prefs.getBoolean(KEY_SHOW_SYMPTOMS, true)

    override fun setShowSymptoms(show: Boolean) = write {
        prefs.edit().putBoolean(KEY_SHOW_SYMPTOMS, show).apply()
        _showSymptomsFlow.value = show
    }

    override fun getThemeMode(): ThemeMode = runCatching {
        when {
            prefs.contains(KEY_THEME_MODE) -> ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))
            prefs.contains(KEY_LEGACY_DARK_THEME) ->
                if (prefs.getBoolean(KEY_LEGACY_DARK_THEME, false)) ThemeMode.DARK else ThemeMode.LIGHT
            else -> ThemeMode.DEFAULT
        }
    }.getOrDefault(ThemeMode.DEFAULT)

    override fun setThemeMode(mode: ThemeMode) = write {
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.key)
            .putBoolean(KEY_LEGACY_DARK_THEME, mode == ThemeMode.DARK)
            .apply()
        _themeModeFlow.value = mode
    }

    override fun clearProfile() = write {
        val lang = prefs.getString(KEY_LANGUAGE, "et") ?: "et"
        val themeKeys = prefs.all.filterKeys { it == KEY_THEME_MODE || it == KEY_LEGACY_DARK_THEME }
        val edit = prefs.edit().clear()
            .putString(KEY_LANGUAGE, lang)
            .putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
        themeKeys.forEach { (key, value) ->
            when (value) {
                is String  -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
            }
        }
        edit.apply()
        _showSymptomsFlow.value = true
    }

    override fun getMonitoredSymptomIds(): Set<Long> {
        val s = prefs.getString(KEY_MONITORED_SYMPTOM_IDS, null) ?: return emptySet()
        return s.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    }

    override fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (ids.isEmpty()) {
            prefs.edit().remove(KEY_MONITORED_SYMPTOM_IDS).apply()
        } else {
            prefs.edit().putString(KEY_MONITORED_SYMPTOM_IDS, ids.joinToString(",")).apply()
        }
    }

    override fun getShownMessageIds(uid: String): Set<String> =
        prefs.getStringSet(shownMessageIdsKey(uid), emptySet())?.toSet() ?: emptySet()

    override fun setShownMessageIds(uid: String, ids: Set<String>) {
        prefs.edit().putStringSet(shownMessageIdsKey(uid), ids.toSet()).apply()
    }

    private fun shownMessageIdsKey(uid: String) = "${KEY_SHOWN_MESSAGE_IDS}_$uid"

    override fun getKnownDependentIds(parentUid: String): Set<String> =
        prefs.getStringSet(knownDependentIdsKey(parentUid), emptySet())?.toSet() ?: emptySet()

    override fun setKnownDependentIds(parentUid: String, ids: Set<String>) {
        prefs.edit().putStringSet(knownDependentIdsKey(parentUid), ids.toSet()).apply()
    }

    private fun knownDependentIdsKey(parentUid: String) = "known_dependent_ids_$parentUid"

    private fun restoreFromBackup() = write {
        prefs.edit().also { ed ->
            ed.putString(KEY_NICKNAME,    prefs.getString(KEY_BACKUP_NICKNAME, "") ?: "")
            ed.putString(KEY_AVATAR,      prefs.getString(KEY_BACKUP_AVATAR, "🦊") ?: "🦊")
            ed.putString(KEY_ROLE,        prefs.getString(KEY_BACKUP_ROLE, UserRole.CHILD.key) ?: UserRole.CHILD.key)
            val backupUid = prefs.getString(KEY_BACKUP_FIREBASE_UID, null)
            if (backupUid != null) ed.putString(KEY_FIREBASE_UID, backupUid) else ed.remove(KEY_FIREBASE_UID)
            val backupCode = prefs.getString(KEY_BACKUP_PAIRING_CODE, null)
            if (backupCode != null) ed.putString(KEY_PAIRING_CODE, backupCode) else ed.remove(KEY_PAIRING_CODE)
            ed.putString(KEY_DEFAULT_TAB,     prefs.getString(KEY_BACKUP_DEFAULT_TAB, "") ?: "")
            ed.putInt(KEY_SELECTED_STATION,   prefs.getInt(KEY_BACKUP_SELECTED_STATION, OieStation.DEFAULT.id))
            ed.putBoolean(KEY_SHOW_SYMPTOMS,  prefs.getBoolean(KEY_BACKUP_SHOW_SYMPTOMS, true))
            ed.putString(KEY_LANGUAGE,        prefs.getString(KEY_BACKUP_LANGUAGE, "et") ?: "et")
            if (prefs.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)) {
                val monitoredSymptomIds = prefs.getString(KEY_BACKUP_MONITORED_SYMPTOM_IDS, "")
                if (!monitoredSymptomIds.isNullOrBlank()) ed.putString(KEY_MONITORED_SYMPTOM_IDS, monitoredSymptomIds)
                else ed.remove(KEY_MONITORED_SYMPTOM_IDS)
            } else {
                ed.remove(KEY_MONITORED_SYMPTOM_IDS)
            }
            ed.putBoolean(KEY_IS_INACTIVE, false)
            ed.putBoolean(KEY_PENDING_DELETION, false)
            clearBackupKeys(ed)
            ed.putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
        }.apply()
    }

    override fun restoreLegacyGuestBackup() {
        if (prefs.getInt(KEY_PREFS_SCHEMA_VERSION, 0) >= PREFS_SCHEMA_VERSION) return
        val wasGuestSession = prefs.getBoolean(KEY_IS_GUEST_SESSION, false)
        if (wasGuestSession && hasGuestBackup()) {
            restoreFromBackup()
        } else {
            prefs.edit()
                .also { clearBackupKeys(it) }
                .putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
                .apply()
        }
    }

    override fun neutralizeLegacyGuestSession(): Boolean {
        restoreLegacyGuestBackup()
        val wasGuestSession = prefs.getBoolean(KEY_IS_GUEST_SESSION, false)
        if (wasGuestSession) prefs.edit().putBoolean(KEY_IS_GUEST_SESSION, false).apply()
        return wasGuestSession
    }

    private fun hasGuestBackup(): Boolean =
        prefs.contains(KEY_BACKUP_NICKNAME) ||
            prefs.contains(KEY_BACKUP_AVATAR) ||
            prefs.contains(KEY_BACKUP_ROLE) ||
            prefs.contains(KEY_BACKUP_FIREBASE_UID) ||
            prefs.contains(KEY_BACKUP_PAIRING_CODE) ||
            prefs.contains(KEY_BACKUP_DEFAULT_TAB) ||
            prefs.contains(KEY_BACKUP_SELECTED_STATION) ||
            prefs.contains(KEY_BACKUP_SHOW_SYMPTOMS) ||
            prefs.contains(KEY_BACKUP_LANGUAGE) ||
            prefs.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)

    private fun clearBackupKeys(ed: android.content.SharedPreferences.Editor) {
        ed.remove(KEY_BACKUP_NICKNAME)
        ed.remove(KEY_BACKUP_AVATAR)
        ed.remove(KEY_BACKUP_ROLE)
        ed.remove(KEY_BACKUP_FIREBASE_UID)
        ed.remove(KEY_BACKUP_PAIRING_CODE)
        ed.remove(KEY_BACKUP_DEFAULT_TAB)
        ed.remove(KEY_BACKUP_SELECTED_STATION)
        ed.remove(KEY_BACKUP_SHOW_SYMPTOMS)
        ed.remove(KEY_BACKUP_LANGUAGE)
        ed.remove(KEY_BACKUP_MONITORED_SYMPTOM_IDS)
    }

    private companion object {
        const val PREFS_NAME                  = "user_profile"

        const val KEY_PREFS_SCHEMA_VERSION    = "prefs_schema_version"
        const val PREFS_SCHEMA_VERSION        = 1

        const val KEY_NICKNAME                = "nickname"
        const val KEY_AVATAR                  = "avatar"
        const val KEY_ROLE                    = "role"
        const val KEY_FIREBASE_UID            = "firebase_uid"
        const val KEY_PAIRING_CODE            = "pairing_code"
        const val KEY_SHOWN_MESSAGE_IDS       = "shown_message_ids"
        const val KEY_DEFAULT_TAB             = "default_tab"
        const val KEY_SELECTED_STATION        = "selected_station"
        const val KEY_SHOW_SYMPTOMS           = "show_symptoms"
        const val KEY_LANGUAGE                = "language"
        const val KEY_THEME_MODE              = "theme_mode"
        const val KEY_LEGACY_DARK_THEME       = "dark_theme"
        const val KEY_MONITORED_SYMPTOM_IDS   = "monitored_symptom_ids"
        const val KEY_IS_INACTIVE             = "is_inactive"
        const val KEY_PENDING_DELETION        = "pending_deletion"
        const val KEY_IDENTITY_SWITCH_FROM    = "identity_switch_from"
        const val KEY_DEPENDENTS_TO_ADOPT     = "identity_switch_dependents_to_adopt"
        const val KEY_UNLINKED_CHILD_IDS      = "unlinked_child_ids"
        const val KEY_IS_GUEST_SESSION        = "is_guest_session"
        const val KEY_BACKUP_NICKNAME         = "backup_nickname"
        const val KEY_BACKUP_AVATAR           = "backup_avatar"
        const val KEY_BACKUP_ROLE             = "backup_role"
        const val KEY_BACKUP_FIREBASE_UID     = "backup_firebase_uid"
        const val KEY_BACKUP_PAIRING_CODE     = "backup_pairing_code"
        const val KEY_BACKUP_DEFAULT_TAB      = "backup_default_tab"
        const val KEY_BACKUP_SELECTED_STATION = "backup_selected_station"
        const val KEY_BACKUP_SHOW_SYMPTOMS    = "backup_show_symptoms"
        const val KEY_BACKUP_LANGUAGE         = "backup_language"
        const val KEY_BACKUP_MONITORED_SYMPTOM_IDS = "backup_monitored_symptom_ids"
    }
}

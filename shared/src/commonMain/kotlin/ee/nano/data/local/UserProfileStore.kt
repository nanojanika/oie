package ee.nano.data.local

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.ThemeMode.DARK
import ee.nano.domain.enum.ThemeMode.LIGHT
import ee.nano.domain.enum.UserRole
import ee.nano.domain.enum.UserRole.CHILD
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.UserProfile
import ee.nano.domain.model.personTargetFromSavedKey
import ee.nano.domain.model.toSavedKey
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class UserProfileStore(private val store: KeyValueStore) : ISyncProfileStore {

    private val _showSymptomsFlow = MutableStateFlow(getShowSymptoms())
    override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()

    private val _themeModeFlow = MutableStateFlow(getThemeMode())
    override val themeModeFlow: StateFlow<ThemeMode> = _themeModeFlow.asStateFlow()

    private val lock = SynchronizedObject()

    private val _profileFlow = MutableStateFlow(get())
    override val profileFlow: StateFlow<UserProfile> = _profileFlow.asStateFlow()

    private val _languageFlow = MutableStateFlow(getLanguage())
    override val languageFlow: StateFlow<AppLanguage> = _languageFlow.asStateFlow()

    override fun get(): UserProfile = UserProfile(
        nickname         = store.getString(KEY_NICKNAME, "") ?: "",
        avatar           = store.getString(KEY_AVATAR, "🦊") ?: "🦊",
        role             = UserRole.fromKey(store.getString(KEY_ROLE, null)),
        firebaseUid      = store.getString(KEY_FIREBASE_UID, null),
        pairingCode      = store.getString(KEY_PAIRING_CODE, null),
        startView        = storedStartView(),
        diaryTab         = storedDiaryTab(),
        selectedStation  = store.getInt(KEY_SELECTED_STATION, PollenStation.DEFAULT.id),
        showSymptoms     = store.getBoolean(KEY_SHOW_SYMPTOMS, true),
        isInactive       = store.getBoolean(KEY_IS_INACTIVE, false),
        pendingDeletion  = store.getBoolean(KEY_PENDING_DELETION, false)
    )

    private fun storedStartView(): StartView? =
        if (store.contains(KEY_START_VIEW)) StartView.fromKeyOrNull(store.getString(KEY_START_VIEW, null))
        else LegacyDefaultTab(store.getString(KEY_LEGACY_DEFAULT_TAB, null)).startView

    private fun storedDiaryTab(): DiarySubTab =
        if (store.contains(KEY_DIARY_TAB)) DiarySubTab.fromKey(store.getString(KEY_DIARY_TAB, null))
        else LegacyDefaultTab(store.getString(KEY_LEGACY_DEFAULT_TAB, null)).diaryTab

    private fun KeyValueEditor.putOpeningViews(startView: StartView?, diaryTab: DiarySubTab) {
        putString(KEY_START_VIEW, startView?.key.orEmpty())
        putString(KEY_DIARY_TAB, diaryTab.key)
        remove(KEY_LEGACY_DEFAULT_TAB)
    }

    private inline fun write(block: () -> Unit) {
        synchronized(lock) {
            block()
            _profileFlow.value = get()
            _languageFlow.value = getLanguage()
        }
    }

    override fun getLanguage(): AppLanguage =
        if (store.getString(KEY_LANGUAGE, "et") == "en") EN else ET

    override fun setLanguage(lang: AppLanguage) = write {
        store.edit { putString(KEY_LANGUAGE, if (lang == EN) "en" else "et") }
    }

    override fun save(profile: UserProfile) = write {
        store.edit {
            putString(KEY_NICKNAME, profile.nickname)
            putString(KEY_AVATAR, profile.avatar)
            putString(KEY_ROLE, profile.role.key)
            if (profile.firebaseUid != null) putString(KEY_FIREBASE_UID, profile.firebaseUid)
            else remove(KEY_FIREBASE_UID)
            if (profile.pairingCode != null) putString(KEY_PAIRING_CODE, profile.pairingCode)
            else remove(KEY_PAIRING_CODE)
            putOpeningViews(profile.startView, profile.diaryTab)
            putInt(KEY_SELECTED_STATION, profile.selectedStation)
            putBoolean(KEY_SHOW_SYMPTOMS, profile.showSymptoms)
            putBoolean(KEY_IS_INACTIVE, profile.isInactive)
            putBoolean(KEY_PENDING_DELETION, profile.pendingDeletion)
        }
        _showSymptomsFlow.value = profile.showSymptoms
    }

    override fun isSetupComplete(): Boolean =
        store.getString(KEY_NICKNAME, null)?.isNotBlank() == true

    override fun setFirebaseUid(uid: String) = write {
        store.edit {
            putString(KEY_FIREBASE_UID, uid)
            val stored = store.getString(KEY_FIREBASE_UID, null)
            if (stored != null && stored != uid) {
                putBoolean(KEY_IS_INACTIVE, false)
                putBoolean(KEY_PENDING_DELETION, false)
                remove(KEY_PAIRING_CODE)
                putStringSet(KEY_IDENTITY_SWITCH_FROM, pendingIdentitySwitches() + stored - uid)
            }
        }
    }

    override fun pendingIdentitySwitches(): Set<String> = stringSet(KEY_IDENTITY_SWITCH_FROM)

    override fun dependentsToAdopt(): Set<String> = stringSet(KEY_DEPENDENTS_TO_ADOPT)

    override fun addDependentsToAdopt(ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) { store.commitEdit { putStringSet(KEY_DEPENDENTS_TO_ADOPT, dependentsToAdopt() + ids) } }
    }

    override fun removeDependentToAdopt(id: String) {
        synchronized(lock) {
            val left = dependentsToAdopt() - id
            store.edit { if (left.isEmpty()) remove(KEY_DEPENDENTS_TO_ADOPT) else putStringSet(KEY_DEPENDENTS_TO_ADOPT, left) }
        }
    }

    override fun unlinkedChildIds(): Set<String> = stringSet(KEY_UNLINKED_CHILD_IDS)

    override fun addUnlinkedChildId(uid: String) {
        synchronized(lock) { store.edit { putStringSet(KEY_UNLINKED_CHILD_IDS, unlinkedChildIds() + uid) } }
    }

    override fun removeUnlinkedChildIds(ids: Set<String>) {
        synchronized(lock) {
            val current = unlinkedChildIds()
            if (ids.none { it in current }) return
            val left = current - ids
            store.edit { if (left.isEmpty()) remove(KEY_UNLINKED_CHILD_IDS) else putStringSet(KEY_UNLINKED_CHILD_IDS, left) }
        }
    }

    override fun finishIdentitySwitch(oldUids: Set<String>) {
        synchronized(lock) {
            val left = pendingIdentitySwitches() - oldUids
            store.edit {
                oldUids.forEach { remove(knownDependentIdsKey(it)).remove(shownMessageIdsKey(it)) }
                if (left.isEmpty()) remove(KEY_IDENTITY_SWITCH_FROM) else putStringSet(KEY_IDENTITY_SWITCH_FROM, left)
            }
        }
    }

    private fun stringSet(key: String): Set<String> = store.getStringSet(key, emptySet())?.toSet() ?: emptySet()

    override fun setPairingCode(code: String?) = write {
        if (code != null) store.edit { putString(KEY_PAIRING_CODE, code) }
        else              store.edit { remove(KEY_PAIRING_CODE) }
    }

    override fun setStartView(view: StartView) = write {
        val diaryTab = storedDiaryTab()
        store.edit { putOpeningViews(view, diaryTab) }
    }

    override fun setDiaryTab(tab: DiarySubTab) = write {
        val startView = storedStartView()
        store.edit { putOpeningViews(startView, tab) }
    }

    override fun savePersonName(uid: String, name: String) {
        store.edit { putString(personNameKey(uid), name) }
    }

    override fun savePersonInactive(uid: String, inactive: Boolean) {
        store.edit { putBoolean(personInactiveKey(uid), inactive) }
    }

    override fun isPersonInactive(uid: String): Boolean = store.getBoolean(personInactiveKey(uid), false)

    override fun getPersonName(uid: String?): String? {
        if (uid == null) return get().nickname
        return store.getString(personNameKey(uid), null)
    }

    override fun savePersonAvatar(uid: String, avatar: String) = store.edit { putString(personAvatarKey(uid), avatar) }

    override fun getPersonAvatar(uid: String): String? = store.getString(personAvatarKey(uid), null)

    override fun savePersonType(uid: String, type: String) {
        store.edit { putString(personTypeKey(uid), type) }
    }

    override fun getPersonType(uid: String): String? {
        return store.getString(personTypeKey(uid), null)
    }

    override fun clearPerson(uid: String) {
        store.edit {
            remove(personNameKey(uid))
            remove(personTypeKey(uid))
            remove(personAvatarKey(uid))
            remove(personInactiveKey(uid))
        }
    }

    override fun removedDependentHeldSince(uid: String): Long? =
        personHeldKey(uid).let { key -> if (store.contains(key)) store.getLong(key, 0L) else null }

    override fun holdRemovedDependent(uid: String, sinceMillis: Long) = store.edit { putLong(personHeldKey(uid), sinceMillis) }

    override fun releaseRemovedDependent(uid: String) {
        if (store.contains(personHeldKey(uid))) store.edit { remove(personHeldKey(uid)) }
    }

    private fun personNameKey(uid: String) = "person_name_$uid"
    private fun personTypeKey(uid: String) = "person_type_$uid"
    private fun personInactiveKey(uid: String) = "person_inactive_$uid"
    private fun personAvatarKey(uid: String) = "person_avatar_$uid"
    private fun personHeldKey(uid: String) = "person_removal_held_$uid"

    override fun setSelectedStation(stationId: Int) = write {
        store.edit { putInt(KEY_SELECTED_STATION, stationId) }
    }

    override fun getSelectedStation(): PollenStation =
        PollenStation.fromIdOrDefault(store.getInt(KEY_SELECTED_STATION, PollenStation.DEFAULT.id))

    override fun getShowSymptoms(): Boolean = store.getBoolean(KEY_SHOW_SYMPTOMS, true)

    override fun setShowSymptoms(show: Boolean) = write {
        store.edit { putBoolean(KEY_SHOW_SYMPTOMS, show) }
        _showSymptomsFlow.value = show
    }

    override fun getThemeMode(): ThemeMode = runCatching {
        when {
            store.contains(KEY_THEME_MODE) -> ThemeMode.fromKey(store.getString(KEY_THEME_MODE, null))
            store.contains(KEY_LEGACY_DARK_THEME) ->
                if (store.getBoolean(KEY_LEGACY_DARK_THEME, false)) DARK else LIGHT
            else -> ThemeMode.DEFAULT
        }
    }.getOrDefault(ThemeMode.DEFAULT)

    override fun setThemeMode(mode: ThemeMode) = write {
        store.edit {
            putString(KEY_THEME_MODE, mode.key)
            putBoolean(KEY_LEGACY_DARK_THEME, mode == DARK)
        }
        _themeModeFlow.value = mode
    }

    override fun clearProfile() = write {
        val lang = store.getString(KEY_LANGUAGE, "et") ?: "et"
        val themeKeys = store.all().filterKeys { it == KEY_THEME_MODE || it == KEY_LEGACY_DARK_THEME }
        store.edit {
            clear()
            putString(KEY_LANGUAGE, lang)
            putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
            themeKeys.forEach { (key, value) ->
                when (value) {
                    is String  -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                }
            }
        }
        _showSymptomsFlow.value = true
    }

    override fun getMonitoredSymptomIds(): Set<Long> {
        val s = store.getString(KEY_MONITORED_SYMPTOM_IDS, null) ?: return emptySet()
        return s.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    }

    override fun setMonitoredSymptomIds(ids: Set<Long>) {
        if (ids.isEmpty()) {
            store.edit { remove(KEY_MONITORED_SYMPTOM_IDS) }
        } else {
            store.edit { putString(KEY_MONITORED_SYMPTOM_IDS, ids.joinToString(",")) }
        }
    }

    override fun getChosenCourses(): Map<PersonTarget, Set<Long>> =
        stringSet(KEY_CHOSEN_COURSES).mapNotNull { saved ->
            val person = personTargetFromSavedKey(saved.substringBeforeLast(COURSE_SEPARATOR, ""))
            val courseId = saved.substringAfterLast(COURSE_SEPARATOR).toLongOrNull()
            if (person == null || courseId == null) null else person to courseId
        }.groupBy({ it.first }, { it.second }).mapValues { (_, ids) -> ids.toSet() }

    override fun setChosenCourses(chosen: Map<PersonTarget, Set<Long>>) {
        val saved = chosen.flatMap { (person, ids) -> ids.map { person.toSavedKey() + COURSE_SEPARATOR + it } }.toSet()
        store.edit { if (saved.isEmpty()) remove(KEY_CHOSEN_COURSES) else putStringSet(KEY_CHOSEN_COURSES, saved) }
    }

    override fun getShownMessageIds(uid: String): Set<String> =
        store.getStringSet(shownMessageIdsKey(uid), emptySet())?.toSet() ?: emptySet()

    override fun setShownMessageIds(uid: String, ids: Set<String>) {
        store.edit { putStringSet(shownMessageIdsKey(uid), ids.toSet()) }
    }

    private fun shownMessageIdsKey(uid: String) = "${KEY_SHOWN_MESSAGE_IDS}_$uid"

    override fun getKnownDependentIds(parentUid: String): Set<String> =
        store.getStringSet(knownDependentIdsKey(parentUid), emptySet())?.toSet() ?: emptySet()

    override fun setKnownDependentIds(parentUid: String, ids: Set<String>) {
        store.edit { putStringSet(knownDependentIdsKey(parentUid), ids.toSet()) }
    }

    private fun knownDependentIdsKey(parentUid: String) = "known_dependent_ids_$parentUid"

    private fun restoreFromBackup() = write {
        store.edit {
            putString(KEY_NICKNAME,    store.getString(KEY_BACKUP_NICKNAME, "") ?: "")
            putString(KEY_AVATAR,      store.getString(KEY_BACKUP_AVATAR, "🦊") ?: "🦊")
            putString(KEY_ROLE,        store.getString(KEY_BACKUP_ROLE, CHILD.key) ?: CHILD.key)
            val backupUid = store.getString(KEY_BACKUP_FIREBASE_UID, null)
            if (backupUid != null) putString(KEY_FIREBASE_UID, backupUid) else remove(KEY_FIREBASE_UID)
            val backupCode = store.getString(KEY_BACKUP_PAIRING_CODE, null)
            if (backupCode != null) putString(KEY_PAIRING_CODE, backupCode) else remove(KEY_PAIRING_CODE)
            LegacyDefaultTab(store.getString(KEY_BACKUP_DEFAULT_TAB, null)).let { putOpeningViews(it.startView, it.diaryTab) }
            putInt(KEY_SELECTED_STATION,   store.getInt(KEY_BACKUP_SELECTED_STATION, PollenStation.DEFAULT.id))
            putBoolean(KEY_SHOW_SYMPTOMS,  store.getBoolean(KEY_BACKUP_SHOW_SYMPTOMS, true))
            putString(KEY_LANGUAGE,        store.getString(KEY_BACKUP_LANGUAGE, "et") ?: "et")
            if (store.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)) {
                val monitoredSymptomIds = store.getString(KEY_BACKUP_MONITORED_SYMPTOM_IDS, "")
                if (!monitoredSymptomIds.isNullOrBlank()) putString(KEY_MONITORED_SYMPTOM_IDS, monitoredSymptomIds)
                else remove(KEY_MONITORED_SYMPTOM_IDS)
            } else {
                remove(KEY_MONITORED_SYMPTOM_IDS)
            }
            putBoolean(KEY_IS_INACTIVE, false)
            putBoolean(KEY_PENDING_DELETION, false)
            clearBackupKeys(this)
            putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
        }
    }

    override fun restoreLegacyGuestBackup() {
        if (store.getInt(KEY_PREFS_SCHEMA_VERSION, 0) >= PREFS_SCHEMA_VERSION) return
        val wasGuestSession = store.getBoolean(KEY_IS_GUEST_SESSION, false)
        if (wasGuestSession && hasGuestBackup()) {
            restoreFromBackup()
        } else {
            store.edit {
                clearBackupKeys(this)
                putInt(KEY_PREFS_SCHEMA_VERSION, PREFS_SCHEMA_VERSION)
            }
        }
    }

    override fun neutralizeLegacyGuestSession(): Boolean {
        restoreLegacyGuestBackup()
        val wasGuestSession = store.getBoolean(KEY_IS_GUEST_SESSION, false)
        if (wasGuestSession) store.edit { putBoolean(KEY_IS_GUEST_SESSION, false) }
        return wasGuestSession
    }

    private fun hasGuestBackup(): Boolean =
        store.contains(KEY_BACKUP_NICKNAME) ||
            store.contains(KEY_BACKUP_AVATAR) ||
            store.contains(KEY_BACKUP_ROLE) ||
            store.contains(KEY_BACKUP_FIREBASE_UID) ||
            store.contains(KEY_BACKUP_PAIRING_CODE) ||
            store.contains(KEY_BACKUP_DEFAULT_TAB) ||
            store.contains(KEY_BACKUP_SELECTED_STATION) ||
            store.contains(KEY_BACKUP_SHOW_SYMPTOMS) ||
            store.contains(KEY_BACKUP_LANGUAGE) ||
            store.contains(KEY_BACKUP_MONITORED_SYMPTOM_IDS)

    private fun clearBackupKeys(ed: KeyValueEditor) {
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

    internal companion object {
        const val PREFS_NAME                  = "user_profile"

        const val KEY_PREFS_SCHEMA_VERSION    = "prefs_schema_version"
        const val PREFS_SCHEMA_VERSION        = 1

        const val KEY_NICKNAME                = "nickname"
        const val KEY_AVATAR                  = "avatar"
        const val KEY_ROLE                    = "role"
        const val KEY_FIREBASE_UID            = "firebase_uid"
        const val KEY_PAIRING_CODE            = "pairing_code"
        const val KEY_SHOWN_MESSAGE_IDS       = "shown_message_ids"
        const val KEY_START_VIEW              = "start_view"
        const val KEY_DIARY_TAB               = "diary_tab"
        const val KEY_LEGACY_DEFAULT_TAB      = "default_tab"
        const val KEY_SELECTED_STATION        = "selected_station"
        const val KEY_SHOW_SYMPTOMS           = "show_symptoms"
        const val KEY_LANGUAGE                = "language"
        const val KEY_THEME_MODE              = "theme_mode"
        const val KEY_LEGACY_DARK_THEME       = "dark_theme"
        const val KEY_MONITORED_SYMPTOM_IDS   = "monitored_symptom_ids"
        const val KEY_CHOSEN_COURSES          = "chosen_medication_courses"
        const val COURSE_SEPARATOR            = "|"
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

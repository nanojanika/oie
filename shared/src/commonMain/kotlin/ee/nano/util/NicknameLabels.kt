package ee.nano.util

enum class NicknameKind(val labelKey: String, val legacyFallback: String) {
    CHILD("setup.role.child", "Laps"),
    PARENT("setup.role.parent", "Vanem"),
    PERSON("context.person", "Isik")
}

fun displayNickname(nickname: String?, kind: NicknameKind, lang: AppLanguage): String =
    nickname?.takeUnless { isMissingNickname(it, kind) } ?: AppStrings.get(kind.labelKey, lang)

fun isMissingNickname(nickname: String?, kind: NicknameKind): Boolean =
    nickname.isNullOrBlank() || nickname.trim() == kind.legacyFallback

fun ownDisplayName(nickname: String?, lang: AppLanguage): String =
    nickname?.ifBlank { null } ?: AppStrings.get("pollen.mine", lang)

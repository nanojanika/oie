package ee.nano.data.remote

import dev.gitlive.firebase.firestore.DocumentSnapshot
import dev.gitlive.firebase.firestore.FieldValue
import ee.nano.data.remote.FirestoreFields as F
import ee.nano.domain.enum.UserRole
import ee.nano.domain.model.AccountDeletionRequest
import ee.nano.domain.model.RoleChangeRequest

private const val DEFAULT_AVATAR = "🦊"

fun profileCardToFirestore(nickname: String, avatar: String, pairingCode: String? = null): Map<String, Any> =
    buildMap {
        put(F.NICKNAME, nickname)
        put(F.AVATAR, avatar)
        pairingCode?.let { put(F.PAIRING_CODE, it) }
    }

fun linkedParentToFirestore(nickname: String, avatar: String, pairingCode: String? = null): Map<String, Any> =
    profileCardToFirestore(sharedText(nickname), sharedText(avatar), pairingCode)

fun ownProfileToFirestore(nickname: String, avatar: String, role: UserRole?): Map<String, Any> =
    profileCardToFirestore(nickname, avatar) + (role?.let { mapOf(F.ROLE to it.key) } ?: emptyMap())

fun pairingCodeToFirestore(uid: String, nickname: String, avatar: String): Map<String, Any> =
    mapOf(F.UID to uid, F.NICKNAME to sharedText(nickname), F.AVATAR to sharedText(avatar), F.CREATED_AT to FieldValue.serverTimestamp)

fun linkedChildToFirestore(nickname: String, avatar: String): Map<String, String> =
    if (nickname.isBlank()) mapOf(F.AVATAR to avatar) else mapOf(F.NICKNAME to nickname, F.AVATAR to avatar)

fun relationRequestToFirestore(nickname: String, avatar: String): Map<String, Any> =
    mapOf(F.NICKNAME to sharedText(nickname), F.AVATAR to sharedText(avatar), F.TIMESTAMP to FieldValue.serverTimestamp)

fun parentMessageToFirestore(type: String, childUid: String, childNickname: String?): Map<String, Any> =
    buildMap {
        put(F.TYPE, type)
        put(F.CHILD_UID, childUid)
        childNickname?.let { put(F.CHILD_NICKNAME, sharedText(it)) }
        put(F.TIMESTAMP, FieldValue.serverTimestamp)
    }

fun childMessageToFirestore(type: String): Map<String, Any> =
    mapOf(F.TYPE to type, F.TIMESTAMP to FieldValue.serverTimestamp)

fun DocumentSnapshot.toRoleChangeRequest(): RoleChangeRequest =
    RoleChangeRequest(id, getTextOrNull(F.NICKNAME) ?: "", getTextOrNull(F.AVATAR) ?: DEFAULT_AVATAR, getSafeTimestamp(F.TIMESTAMP))

fun DocumentSnapshot.toAccountDeletionRequest(): AccountDeletionRequest =
    AccountDeletionRequest(id, getTextOrNull(F.NICKNAME) ?: "", getTextOrNull(F.AVATAR) ?: DEFAULT_AVATAR, getSafeTimestamp(F.TIMESTAMP))

package id.pulzzstore.asistenjp.core

import android.graphics.Rect

data class KeyConfig(
    val useBuiltinKeys: Boolean,
    val useCustomKeys: Boolean,
    val requirePhone: Boolean,
    val builtinJasunKeys: List<String>,
    val builtinSerba3kKeys: List<String>,
    val builtinStoreKeys: List<String>,
    val builtinFormatMarkers: List<String>,
    val builtinPhones: List<String>,
    val builtinHardBlocked: List<String>,
    val customProductRules: Map<String, List<String>>,
    val customContentKeys: List<String>,
    val customFormatMarkers: List<String>,
    val customPhones: List<String>,
    val customHardBlocked: List<String>
)

data class MatchResult(
    val matched: Boolean,
    val productKey: String,
    val matchedSource: String,
    val matchedPhone: String,
    val matchedContentKeys: List<String>,
    val matchedMarkers: List<String>,
    val contentHash: String,
    val reason: String
)

data class KnownAdminRecord(
    val key: String,
    val displayName: String,
    val products: Set<String>,
    val lastSeenMs: Long,
    val totalForwards: Int
)

enum class WaScreenType {
    CHAT_LIST,
    CHAT_ROOM,
    FORWARD_PICKER,
    ALERT_LIMIT_DIALOG,
    UNKNOWN
}

data class ChatListItem(
    val displayName: String,
    val normalizedKey: String,
    val subtitle: String,
    val isArchiveRow: Boolean,
    val isLikelyGroup: Boolean,
    val bounds: Rect
)

data class BubbleCandidate(
    val text: String,
    val match: MatchResult,
    val bubbleBounds: Rect,
    val isOutgoingRightAligned: Boolean
)

package ee.nano.ui.common

import androidx.compose.runtime.saveable.Saver

enum class ContextMenu {
    PERSON,
    PLACE;

    companion object {
        val Saver: Saver<ContextMenu?, String> = Saver(
            save = { it?.name.orEmpty() },
            restore = { name -> entries.firstOrNull { it.name == name } }
        )
    }
}

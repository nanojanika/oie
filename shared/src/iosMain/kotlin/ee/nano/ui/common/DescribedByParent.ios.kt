package ee.nano.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics

actual fun Modifier.describedByParent(enabled: Boolean): Modifier =
    if (enabled) this.clearAndSetSemantics { } else this

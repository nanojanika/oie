package ee.nano.ui.common

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics

fun Modifier.describedByParent(enabled: Boolean = true): Modifier =
    if (enabled) this.semantics { hideFromAccessibility() } else this

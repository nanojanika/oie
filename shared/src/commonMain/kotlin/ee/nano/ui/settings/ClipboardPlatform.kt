package ee.nano.ui.settings

import androidx.compose.runtime.Composable

@Composable
internal expect fun rememberClipboardWriter(): (String) -> Unit

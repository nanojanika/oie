package ee.nano.domain.repository

import ee.nano.domain.model.SelectedAppContext
import kotlinx.coroutines.flow.StateFlow

interface ISelectedContextRepository {
    val selectedContext: StateFlow<SelectedAppContext>
    fun updateContext(context: SelectedAppContext)

    fun transformContext(transform: (SelectedAppContext) -> SelectedAppContext) {
        updateContext(transform(selectedContext.value))
    }
}

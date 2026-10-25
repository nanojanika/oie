package ee.nano.testsupport

import ee.nano.app.PollenApp
import ee.nano.sync.FirebaseProviderImpl

internal val PollenApp.firebaseAvailable: Boolean
    get() = FirebaseProviderImpl(flags).isAvailable

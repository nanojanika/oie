package ee.nano.di

import ee.nano.app.BuildFlags
import ee.nano.data.remote.KtorPollenApiService
import ee.nano.data.remote.KtorPollenForecastApiService
import ee.nano.data.remote.OpenMeteoRemoteDataSource
import ee.nano.data.remote.PollenApiService
import ee.nano.data.remote.PollenForecastApiService
import ee.nano.data.remote.buildHttpClient
import ee.nano.di.metro.appGraph
import ee.nano.util.IClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import org.koin.core.qualifier.named
import org.koin.dsl.module

val dataModule = module {

    single<IClock> { appGraph.clock }

    single<HttpClient> { buildHttpClient(get<HttpClientEngine>(), get<BuildFlags>().debug) }

    single<PollenApiService> { KtorPollenApiService(get()) }

    single<PollenForecastApiService>(named("openMeteo")) { KtorPollenForecastApiService(get()) }

    single { OpenMeteoRemoteDataSource(apiService = get(named("openMeteo")), clock = get()) }
}

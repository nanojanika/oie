package ee.nano.data.remote

import okhttp3.Interceptor
import okhttp3.OkHttp

internal val POLLEN_USER_AGENT: String = "okhttp/${OkHttp.VERSION}"

internal val okHttpUserAgentInterceptor: Interceptor = Interceptor { chain ->
    chain.proceed(chain.request().newBuilder().header("User-Agent", POLLEN_USER_AGENT).build())
}

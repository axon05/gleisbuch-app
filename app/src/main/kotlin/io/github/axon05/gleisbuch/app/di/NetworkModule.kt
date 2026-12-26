package io.github.axon05.gleisbuch.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.github.axon05.gleisbuch.app.data.NetworkLog
import io.github.axon05.gleisbuch.app.data.USER_AGENT
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import javax.inject.Singleton

/** Erklärt Hilt, wie der HTTP-Client für Bilder gebaut wird. Träwelling hat seinen eigenen, siehe TraewellingApi. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun imageClient(): HttpClient = HttpClient(OkHttp) {
        engine { addInterceptor(io.github.axon05.gleisbuch.app.data.DemoMode.interceptor) }
        // Ein erkennbarer Client mit Kontakt, aber ohne Gerät. Eine Anmeldung geht hier nie mit.
        defaultRequest { header(HttpHeaders.UserAgent, USER_AGENT) }
        install(NetworkLog)
        install(HttpTimeout) { requestTimeoutMillis = 15_000 }
        expectSuccess = true
    }
}

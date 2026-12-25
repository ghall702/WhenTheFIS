package uk.georgehall.whenthefis.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.local.HubDao
import uk.georgehall.whenthefis.data.local.HubDatabase
import uk.georgehall.whenthefis.data.remote.AuthEvents
import uk.georgehall.whenthefis.data.remote.HeadersInterceptor
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.TokenAuthenticator
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        encodeDefaults = true
        isLenient = true
    }

    /**
     * HTTP cache for conditional GETs: the API sends an ETag with "private, no-cache", so OkHttp stores the
     * body, revalidates every GET with If-None-Match and serves the cached copy on 304 Not Modified.
     */
    @Provides @Singleton
    fun cache(@ApplicationContext ctx: Context): Cache = Cache(File(ctx.cacheDir, "http"), 20L * 1024 * 1024)

    @Provides @Singleton
    fun okHttp(store: SessionStore, json: Json, events: AuthEvents, cache: Cache): OkHttpClient {
        val base = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS) // Copilot can take a while
            .writeTimeout(90, TimeUnit.SECONDS)
            .addInterceptor(HeadersInterceptor(store))
            .apply {
                if (BuildConfig.DEBUG) addInterceptor(HttpLoggingInterceptor().setLevel(HttpLoggingInterceptor.Level.BASIC))
            }
            .build()
        lateinit var refreshClient: OkHttpClient
        refreshClient = base
        return base.newBuilder()
            .cache(cache)
            .authenticator(TokenAuthenticator(store, json, events) { refreshClient })
            .build()
    }

    @Provides @Singleton
    fun retrofit(client: OkHttpClient, json: Json): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.DEFAULT_BASE_URL)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()

    @Provides @Singleton
    fun api(retrofit: Retrofit): HubApi = retrofit.create(HubApi::class.java)

    @Provides @Singleton
    fun db(@ApplicationContext ctx: Context): HubDatabase =
        Room.databaseBuilder(ctx, HubDatabase::class.java, "hub.db").addMigrations(HubDatabase.MIGRATION_1_2, HubDatabase.MIGRATION_2_3, HubDatabase.MIGRATION_3_4, HubDatabase.MIGRATION_4_5).fallbackToDestructiveMigration().build()

    @Provides
    fun dao(db: HubDatabase): HubDao = db.dao()
}

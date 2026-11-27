package com.tripnavigator.app

import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.tripnavigator.app.data.ApiBudget
import com.tripnavigator.app.data.TripRepository
import com.tripnavigator.app.data.db.AppDatabase
import com.tripnavigator.app.data.enrich.EnrichNotifier
import com.tripnavigator.app.data.enrich.EnrichScheduler
import com.tripnavigator.app.data.enrich.Enricher
import com.tripnavigator.app.data.enrich.PhotoStore
import com.tripnavigator.app.data.net.AppIdentity
import com.tripnavigator.app.data.net.Http
import com.tripnavigator.app.data.net.PlacesClient
import com.tripnavigator.app.data.net.RoutesClient
import com.tripnavigator.app.data.net.WikiClient
import com.tripnavigator.app.data.settings.KeystoreCipher
import com.tripnavigator.app.data.settings.SettingsStore
import com.tripnavigator.app.importer.ImportSession
import com.tripnavigator.app.importer.PlanLoader

/** Hand-wired dependencies; small enough not to need a DI framework. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val db = AppDatabase.create(appContext)
    val settings = SettingsStore(appContext, KeystoreCipher(), BuildConfig.DEFAULT_MAPS_API_KEY)
    val http = Http.client()
    private val identity = AppIdentity.of(appContext)
    val photoStore = PhotoStore(appContext.filesDir)
    val budget = ApiBudget(db.usage(), monthlyLimit = { settings.current().monthlyLimit })
    val scheduler = EnrichScheduler(appContext)
    val enricher = Enricher(
        db = db,
        places = PlacesClient(http, identity),
        routes = RoutesClient(http, identity),
        wiki = WikiClient(http),
        http = http,
        photoStore = photoStore,
        budget = budget,
        settings = { settings.current() },
    )
    val repository = TripRepository(db, scheduler, photoStore)
    val importSession = ImportSession()
    val planLoader = PlanLoader(appContext)
}

class TripNavigatorApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        EnrichNotifier.createChannel(this)
    }

    /** Photos are local files; no network image loading is needed. */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context).build()
}

val Context.container: AppContainer get() = (applicationContext as TripNavigatorApp).container

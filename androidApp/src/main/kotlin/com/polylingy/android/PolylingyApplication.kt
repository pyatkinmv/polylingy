package com.polylingy.android

import android.app.Application
import com.polylingy.app.AppContainer
import com.polylingy.client.FileCoverStore
import com.polylingy.client.FileImageStore
import com.polylingy.client.HttpAccountApi
import com.polylingy.client.HttpCatalogApi
import com.polylingy.client.HttpImageFetcher
import com.polylingy.client.HttpSyncServer
import com.polylingy.client.CourseArchive
import com.polylingy.client.LocalStorage
import com.polylingy.client.db.PolylingyDb
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

/** The server the app talks to (docs/vm-deploy.md). */
private const val SERVER = "https://polylingy.com"

/** Lives as long as the process: the database and the services are built once and shared by every start of the screen. */
class PolylingyApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val storage = // A course is one row (its whole JSON, megabytes for a big one); Android reads rows through a window of 2 MB by default, which such a row does not fit.
        LocalStorage(AndroidSqliteDriver(PolylingyDb.Schema, this, "polylingy.db", windowSizeBytes = 64L * 1024 * 1024))
        val files = filesDir.toPath()
        container = AppContainer(
            storage,
            FileImageStore(files.resolve("images")),
            HttpImageFetcher(),
            CourseArchive,
            AndroidImageDecoder,
            sound = AndroidSound(this),
            accountApi = HttpAccountApi(SERVER),
            serverFor = { HttpSyncServer(SERVER, it) },
            catalogApi = HttpCatalogApi(SERVER),
            googleSignIn = AndroidGoogleSignIn(this, BuildConfig.GOOGLE_WEB_CLIENT_ID),
            coverStore = FileCoverStore(files.resolve("covers")),
        )
        container.accountController.start()
    }
}

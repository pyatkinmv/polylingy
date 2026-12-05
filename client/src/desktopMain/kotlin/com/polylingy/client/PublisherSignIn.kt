package com.polylingy.client

import java.awt.Desktop
import java.net.URI
import java.nio.file.Files
import kotlin.io.path.writeText
import kotlin.system.exitProcess
import kotlin.uuid.Uuid

/**
 * `./gradlew :client:signIn -Pserver=https://polylingy.com`: signs in with Google in the browser (as the app does) as a device named "curl"
 * and writes its session token to `<data dir>/publisher-session.txt`, never to the screen. With that token `curl` can publish
 * (`PUT /api/v1/publish`) when the account has the right to (`users.can_publish`); the session shows in the app's list of devices and is
 * ended from there like any other.
 */
object PublisherSignIn {
    @JvmStatic
    fun main(args: Array<String>) {
        val server = args.firstOrNull()?.trimEnd('/') ?: run { System.err.println("Usage: ./gradlew :client:signIn -Pserver=https://polylingy.com"); exitProcess(2) }
        val dataDir = DesktopStorage.defaultDataDir()
        val config = GoogleOAuthConfig.find(dataDir) ?: run { System.err.println("No Google client is set up (google-oauth.json)."); exitProcess(1) }
        val idToken = GoogleBrowserSignIn(config, { Desktop.getDesktop().browse(URI(it)) }).idToken()
        val session = HttpAccountApi(server).use { it.signInWithGoogle(idToken, Uuid.random(), "curl") }
        Files.createDirectories(dataDir)
        val file = dataDir.resolve("publisher-session.txt")
        file.writeText(session.token)
        println("Signed in as ${session.email}. The session is in $file (a device named \"curl\" in the app's list).")
        println("""Publish: curl -X PUT $server/api/v1/publish -H "Authorization: Bearer ${'$'}(cat '$file')" --data-binary @course.zip""")
    }
}

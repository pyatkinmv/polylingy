package com.polylingy.server.files

import com.google.auth.oauth2.GoogleCredentials
import com.google.cloud.storage.BlobId
import com.google.cloud.storage.BlobInfo
import com.google.cloud.storage.Storage
import com.google.cloud.storage.StorageOptions
import com.polylingy.server.files.api.FileStore
import com.polylingy.server.files.api.StoredFile
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** [FileStore] in a Google Cloud Storage bucket (D39): the key is the name of the object. Objects are written whole, so a reader never sees half of one. */
class GcsFileStore(private val bucket: String, private val storage: Storage) : FileStore {
    private fun id(key: String): BlobId {
        require(key.isNotEmpty() && !key.startsWith("/") && ".." !in key.split('/')) { "Not a file key: $key" }
        return BlobId.of(bucket, key)
    }

    override fun put(key: String, bytes: ByteArray) {
        storage.create(BlobInfo.newBuilder(id(key)).setContentType("application/octet-stream").build(), bytes)
    }

    override fun put(key: String, file: java.nio.file.Path) {
        storage.createFrom(BlobInfo.newBuilder(id(key)).setContentType("application/octet-stream").build(), file, UPLOAD_BUFFER_BYTES)
    }

    override fun get(key: String): ByteArray? = storage.get(id(key))?.getContent()

    private companion object {
        /** What one upload may hold in memory: the client's default is 15 MiB per upload, which is a lot for a server of 384 MB. A multiple of 256 KiB, as a resumable upload wants. */
        const val UPLOAD_BUFFER_BYTES = 2 * 1024 * 1024
    }

    override fun open(key: String): StoredFile? =
        storage.get(id(key))?.let { StoredFile(it.size, java.nio.channels.Channels.newInputStream(it.reader())) }

    override fun exists(key: String) = storage.get(id(key)) != null
}

/**
 * Takes the bucket when `polylingy.files.bucket` (POLYLINGY_FILES_BUCKET) is set, the disk otherwise (see [DiskFileStore]): tests and a run from the
 * sources never set it, so they never reach the cloud. The account is a key of its own (`polylingy.files.gcs-key`, the JSON of a service account that
 * may touch this bucket only), not the account of the machine, which may touch every bucket of the project.
 */
@Configuration
class GcsFileStoreConfig {
    @Bean
    @ConditionalOnExpression("!'\${polylingy.files.bucket:}'.isEmpty()")
    fun gcsFileStore(@Value("\${polylingy.files.bucket}") bucket: String, @Value("\${polylingy.files.gcs-key:}") key: String): FileStore {
        require(key.isNotBlank()) { "polylingy.files.bucket is set, but polylingy.files.gcs-key (POLYLINGY_FILES_GCS_KEY) is not" }
        val credentials = GoogleCredentials.fromStream(key.byteInputStream()).createScoped("https://www.googleapis.com/auth/devstorage.read_write")
        return GcsFileStore(bucket, StorageOptions.newBuilder().setCredentials(credentials).build().service)
    }
}

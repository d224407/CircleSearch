package dev.app.circlesearch.data

import android.graphics.Bitmap
import dev.app.circlesearch.LensMetadata
import dev.app.circlesearch.lensMetadata
import dev.app.circlesearch.lensTranslate
import dev.app.circlesearch.lensUpload
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface LensRepository {
    // Returns the result page URL
    suspend fun upload(image: Bitmap, userAgent: String, width: Int, height: Int): String

    suspend fun metadata(resultUrl: String, userAgent: String): LensMetadata

    suspend fun translate(resultUrl: String, target: String, userAgent: String): Bitmap
}

class DefaultLensRepository(private val io: CoroutineDispatcher = Dispatchers.IO) : LensRepository {
    override suspend fun upload(image: Bitmap, userAgent: String, width: Int, height: Int) =
        withContext(io) { lensUpload(image, userAgent, width, height) }

    override suspend fun metadata(resultUrl: String, userAgent: String) =
        withContext(io) { lensMetadata(resultUrl, userAgent) }

    override suspend fun translate(resultUrl: String, target: String, userAgent: String) =
        withContext(io) { lensTranslate(resultUrl, target, userAgent) }
}

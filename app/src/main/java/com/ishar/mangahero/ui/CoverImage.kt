package com.ishar.mangahero.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.asImage
import coil3.compose.AsyncImage
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.Options
import com.ishar.mangahero.data.MangaBook
import com.ishar.mangahero.data.MangaRepository
import java.io.File
import okio.Path.Companion.toOkioPath

/**
 * 1.10.0: covers load through Coil 3 (memory + disk cache, request
 * cancellation). The fetcher delegates to the repository's
 * existing cover decoder, so CBZ/SAF handling is unchanged; the custom
 * band-slicing page pipeline does not use Coil at all. No coil-network
 * artifact is on the classpath and the app still has no INTERNET permission.
 */
internal class CoverModel(
    val repository: MangaRepository,
    val book: MangaBook,
    val maxDimension: Int
) {
    val cacheKey: String =
        "${book.file.absolutePath}|${book.file.length()}|${book.file.lastModified()}|${book.pageCount}|$maxDimension"

    override fun equals(other: Any?): Boolean =
        other is CoverModel && other.cacheKey == cacheKey

    override fun hashCode(): Int = cacheKey.hashCode()
}

private class CoverFetcher(private val model: CoverModel) : Fetcher {
    override suspend fun fetch(): FetchResult? {
        // A cover decode failure must show the placeholder, never crash.
        val bitmap = try {
            model.repository.decodeCover(model.book, model.maxDimension)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return null
        return ImageFetchResult(
            image = bitmap.asImage(),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory : Fetcher.Factory<CoverModel> {
        override fun create(data: CoverModel, options: Options, imageLoader: ImageLoader): Fetcher =
            CoverFetcher(data)
    }
}

private fun coverImageLoader(context: Context): ImageLoader =
    ImageLoader.Builder(context.applicationContext)
        .components { add(CoverFetcher.Factory()) }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context.applicationContext, 0.20)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(File(context.applicationContext.cacheDir, "coil-covers").toOkioPath())
                .maxSizeBytes(64L * 1024 * 1024)
                .build()
        }
        .build()

@Composable
internal fun rememberCoverImageLoader(): ImageLoader {
    val context = LocalContext.current
    return remember(context) { coverImageLoader(context) }
}

@Composable
internal fun CoilCover(
    book: MangaBook,
    repository: MangaRepository,
    modifier: Modifier,
    maxDimension: Int,
    contentDescription: String?
) {
    val context = LocalContext.current
    val imageLoader = rememberCoverImageLoader()
    val model = remember(book.file.absolutePath, book.file.length(), book.file.lastModified(), book.pageCount, maxDimension) {
        CoverModel(repository, book, maxDimension)
    }
    val request = remember(model) {
        ImageRequest.Builder(context)
            .data(model)
            .memoryCacheKey(model.cacheKey)
            .diskCacheKey(model.cacheKey)
            .build()
    }
    AsyncImage(
        model = request,
        imageLoader = imageLoader,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

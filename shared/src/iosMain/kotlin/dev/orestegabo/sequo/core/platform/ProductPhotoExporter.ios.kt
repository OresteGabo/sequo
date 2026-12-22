package dev.orestegabo.sequo.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import platform.CoreGraphics.CGRectGetMidX
import platform.CoreGraphics.CGRectGetMidY
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.create
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIImage
import platform.UIKit.popoverPresentationController
import sequo.shared.generated.resources.Res
import sequo.shared.generated.resources.photo_export_ios_save_pending
import sequo.shared.generated.resources.photo_export_opening_share
import sequo.shared.generated.resources.photo_export_share_failed

@Composable
internal actual fun rememberProductPhotoExporter(): ProductPhotoExporter =
    remember { IosProductPhotoExporter() }

private class IosProductPhotoExporter : ProductPhotoExporter {
    override suspend fun saveWatermarkedPhoto(
        image: ImageBitmap,
        fileName: String,
        productName: String,
    ): ProductPhotoExportResult =
        ProductPhotoExportResult(
            success = false,
            message = Res.string.photo_export_ios_save_pending,
        )

    @OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
    override suspend fun sharePhoto(
        image: ImageBitmap,
        fileName: String,
        productName: String,
    ): ProductPhotoExportResult = try {
        val jpeg = withContext(Dispatchers.Default) {
            Image.makeFromBitmap(image.asSkiaBitmap()).use { skiaImage ->
                checkNotNull(skiaImage.encodeToData(EncodedImageFormat.JPEG, 94)).use { data -> data.bytes }
            }
        }
        val data = jpeg.usePinned { NSData.create(bytes = it.addressOf(0), length = jpeg.size.toULong()) }
        withContext(Dispatchers.Main) {
            val presenter = checkNotNull(topViewController())
            val photo = checkNotNull(UIImage.imageWithData(data))
            val activity = UIActivityViewController(listOf(photo), applicationActivities = null)
            activity.popoverPresentationController?.let { popover ->
                val anchor = presenter.view
                popover.sourceView = anchor
                val bounds = anchor.bounds
                popover.sourceRect = CGRectMake(CGRectGetMidX(bounds), CGRectGetMidY(bounds), 1.0, 1.0)
            }
            presenter.presentViewController(activity, animated = true, completion = null)
        }
        ProductPhotoExportResult(true, Res.string.photo_export_opening_share)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        ProductPhotoExportResult(false, Res.string.photo_export_share_failed)
    }
}

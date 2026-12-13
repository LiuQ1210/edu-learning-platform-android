package com.github.learningplatform.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.graphics.scale
import com.github.learningplatform.core.network.okBody
import com.github.learningplatform.core.network.payload
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.remote.FileApi
import com.github.learningplatform.data.remote.dto.UploadFileDto
import com.github.learningplatform.data.remote.dto.UploadScene
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 文件上传仓库（接口文档 v3.1 增补 15.1）。
 *
 * 客户端职责（增补 15.3 的落地约定）：
 *  1. 上传前本地压缩：图片长边压到 ≤ 1600px、JPEG 质量 85，
 *     避免把手机原图（5-10 MB）直接推上去；
 *  2. 字段名必须是 `file`；
 *  3. 上传成功只认服务端返回的 `url`，不自己拼 CDN 前缀；
 *  4. 上传与业务写入是两步，调用方拿到 url 后再调业务接口。
 */
@Singleton
class FileRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val fileApi: FileApi
) {

    /** 图片压缩目标：长边上限（px） */
    private val maxImageEdge = 1600

    /** JPEG 压缩质量 */
    private val jpegQuality = 85

    /**
     * 上传文件。
     *
     * @param rawFile 原始文件（相机/相册返回的临时文件）
     * @param scene 业务场景，决定服务端归档目录与大小上限
     * @return 服务端返回的 url；调用方拿到后再调业务接口落库
     * @throws IllegalArgumentException 文件为空或超过该 scene 的大小上限
     */
    suspend fun upload(rawFile: File, scene: UploadScene): UploadFileDto {
        require(rawFile.exists() && rawFile.length() > 0L) { "文件不存在或内容为空" }

        // 图片先压缩再上传；非图片（资源文件）原样上传
        val isImage = rawFile.extension.lowercase() in IMAGE_EXTENSIONS
        val file = if (isImage) compressImage(rawFile) else rawFile

        val limit = scene.maxBytes
        require(file.length() <= limit) {
            "文件超过上限（${limit / 1024 / 1024} MB），请重新选择"
        }

        val part = MultipartBody.Part.createFormData(
            "file",
            file.name,
            file.asRequestBody(mimeTypeOf(file).toMediaTypeOrNull())
        )

        // 后端 POST /api/v1/upload 只认 file 字段，返回平铺的 {code,msg,url,fileName}
        val data = fileApi.upload(part).okBody().payload()
        return UploadFileDto(
            url = data.str("url"),
            fileName = data.str("fileName").ifEmpty { file.name }
        )
    }

    /**
     * 把相册/相机返回的 content Uri 复制成缓存目录下的临时文件，供 [upload] 读取。
     *
     * Multipart 上传需要真实文件路径，content:// Uri 无法直接作为文件提交，
     * 所以先通过 ContentResolver 落一份到缓存目录，上传完由系统缓存自行回收。
     */
    suspend fun uriToCacheFile(uri: Uri): File = withContext(Dispatchers.IO) {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val ext = when (mime) {
            "image/png" -> "png"
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            else -> "jpg"
        }
        val target = File(context.cacheDir, "avatar_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        } ?: throw IllegalArgumentException("无法读取所选图片，请重新选择")
        require(target.exists() && target.length() > 0L) { "所选图片内容为空" }
        target
    }

    /**
     * 删除文件。
     *
     * 后端未提供 `DELETE /api/v1/files/{fileId}`，这里保持空实现，
     * 避免发出必然 404 的请求。替换头像/封面时旧文件交由服务端自行清理。
     */
    suspend fun delete(fileId: String) {
        if (fileId.isBlank()) return
    }

    /**
     * 聊天图片上传前的规范化。
     *
     * 服务端 `/api/v1/upload/image` 有两条硬限制：单张 ≤ 5MB、按文件头只认
     * JPEG/PNG/GIF/WebP。手机相册里的原图经常踩中：
     *  - 4000×3000 的相机照片 5~12MB，直接被判「图片不能超过 5MB」；
     *  - 相机「高效存储」拍出来的 HEIC/HEIF，文件头不在白名单，被判「只支持…图片」；
     *  - 相机原图靠 EXIF 记方向，直接上传模型看到的是横躺/倒置的图，识别效果差。
     *
     * 所以这里在 [uriToCacheFile] 之后、上传之前统一兜底：格式/体积/方向都正常就原样上传
     * （截图不重编码，文字更清晰），否则解码后摆正、长边压到 1600、转成 JPEG。
     */
    suspend fun prepareChatImage(rawFile: File): File = withContext(Dispatchers.IO) {
        require(rawFile.exists() && rawFile.length() > 0L) { "图片不存在或内容为空" }
        val sniffed = sniffImageType(rawFile)
        val tooLarge = rawFile.length() > CHAT_IMAGE_COMPRESS_THRESHOLD
        val sideways = exifOrientationOf(rawFile) != ExifInterface.ORIENTATION_NORMAL
        if (sniffed != null && !tooLarge && !sideways) return@withContext rawFile

        // 压缩失败（例如低版本系统解不了 HEIC）就退回原文件，让服务端给出明确报错
        val normalized = runCatching { compressImage(rawFile, keepSmallerSource = false) }.getOrNull()
        normalized?.takeIf { it.length() > 0L } ?: rawFile
    }

    /**
     * 图片压缩。
     *
     * 用 BitmapFactory 的 inSampleSize 做粗采样，再按长边缩放、按 EXIF 摆正，
     * 全程在 IO 线程执行；压缩失败时退回原文件，不阻断上传。
     *
     * @param keepSmallerSource 压缩结果反而比原图大时是否保留原图。
     *   头像/文章插图保留原图（不占便宜就不重编码）；聊天图片传 false，
     *   因为 HEIC 转 JPEG 后经常更大，但只有 JPEG 才会被聊天图片接口接收。
     */
    private suspend fun compressImage(
        source: File,
        keepSmallerSource: Boolean = true
    ): File = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching source

            // 粗采样：先按 2 的幂次把尺寸降到目标附近，减少内存峰值
            val options = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight)
            }
            val decoded = BitmapFactory.decodeFile(source.absolutePath, options)
                ?: return@runCatching source

            // 精修：按长边缩放到上限（androidx.core 的 Bitmap.scale 即 createScaledBitmap 的 KTX 封装）
            val longEdge = maxOf(decoded.width, decoded.height)
            val scaled = if (longEdge > maxImageEdge) {
                val ratio = maxImageEdge.toFloat() / longEdge
                decoded.scale(
                    (decoded.width * ratio).toInt().coerceAtLeast(1),
                    (decoded.height * ratio).toInt().coerceAtLeast(1)
                )
            } else {
                decoded
            }
            val upright = rotateByExif(scaled, exifOrientationOf(source))
            // 带透明通道的 PNG 直接压 JPEG 会变黑底，深色文字会糊掉，先铺白底
            val flattened = flattenTransparency(upright)

            val target = File(context.cacheDir, "upload_${System.currentTimeMillis()}.jpg")
            FileOutputStream(target).use { out ->
                flattened.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out)
            }
            listOf(decoded, scaled, upright, flattened).distinct().forEach { it.recycle() }
            if (target.length() <= 0L) return@runCatching source

            // 压缩反而变大（已是小图）时按调用方约定决定是否保留原文件
            if (keepSmallerSource && target.length() >= source.length()) source else target
        }.getOrDefault(source)
    }

    /**
     * 按文件头判断真实图片类型，与服务端聊天图片接口的白名单保持一致。
     *
     * 不能看扩展名：相册 Uri 复制出来的缓存文件可能叫 `avatar_xxx.jpg`，
     * 内容却是 HEIC 或 BMP，服务端会拒收。
     */
    private fun sniffImageType(file: File): String? = runCatching {
        file.inputStream().use { input ->
            val head = ByteArray(12)
            val read = input.read(head)
            if (read < 3) return@use null
            fun byteAt(index: Int): Int = head[index].toInt() and 0xFF
            when {
                read >= 3 && byteAt(0) == 0xFF && byteAt(1) == 0xD8 && byteAt(2) == 0xFF -> "jpg"
                read >= 8 && byteAt(0) == 0x89 && byteAt(1) == 'P'.code &&
                    byteAt(2) == 'N'.code && byteAt(3) == 'G'.code -> "png"
                read >= 6 && byteAt(0) == 'G'.code && byteAt(1) == 'I'.code &&
                    byteAt(2) == 'F'.code && byteAt(3) == '8'.code -> "gif"
                read >= 12 && byteAt(0) == 'R'.code && byteAt(1) == 'I'.code &&
                    byteAt(2) == 'F'.code && byteAt(3) == 'F'.code &&
                    byteAt(8) == 'W'.code && byteAt(9) == 'E'.code &&
                    byteAt(10) == 'B'.code && byteAt(11) == 'P'.code -> "webp"
                else -> null
            }
        }
    }.getOrNull()

    /** 读 EXIF 方向；读不到按正常方向处理（非相机图通常没有这个字段） */
    private fun exifOrientationOf(file: File): Int = runCatching {
        @Suppress("DEPRECATION")
        ExifInterface(file.absolutePath)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    /** 按 EXIF 方向把位图摆正；方向正常时原样返回，不额外拷贝 */
    private fun rotateByExif(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    /** 有透明通道时铺白底，避免 JPEG 把透明区域压成黑底 */
    private fun flattenTransparency(bitmap: Bitmap): Bitmap {
        if (!bitmap.hasAlpha()) return bitmap
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        return out
    }

    private fun calculateInSampleSize(width: Int, height: Int): Int {
        var sample = 1
        var longEdge = maxOf(width, height)
        while (longEdge / 2 >= maxImageEdge) {
            longEdge /= 2
            sample *= 2
        }
        return sample
    }

    private fun mimeTypeOf(file: File): String = when (file.extension.lowercase()) {
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "jpg", "jpeg" -> "image/jpeg"
        "pdf" -> "application/pdf"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }

    private companion object {
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif")

        /**
         * 聊天图片超过这个体积就先压缩再上传。
         *
         * 服务端上限是 5MB，留 1MB 余量给 multipart 头和网络抖动；
         * 相机原图基本都在这个阈值之上，截图/表情包则原样上传。
         */
        const val CHAT_IMAGE_COMPRESS_THRESHOLD = 4L * 1024 * 1024
    }
}
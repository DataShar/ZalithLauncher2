/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.layer_controller.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * 控件背景图片的最长边（像素），超出时会等比缩小，避免布局文件过大
 */
const val STYLE_IMAGE_MAX_SIZE = 256

private val imageCache = object : LruCache<String, ImageBitmap>(64) {}

/**
 * 将 Base64 编码的图片解码为 ImageBitmap（带缓存），解码失败时返回 null
 */
fun decodeStyleImage(base64: String?): ImageBitmap? {
    if (base64.isNullOrEmpty()) return null
    imageCache.get(base64)?.let { return it }
    return try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        bitmap.asImageBitmap().also { imageCache.put(base64, it) }
    } catch (_: Exception) {
        null
    }
}

/**
 * 读取用户选择的图片，等比缩小到最长边不超过 [maxSize]，再编码为 PNG 的 Base64 字符串
 * @return 编码后的字符串，读取失败时返回 null
 */
suspend fun encodeStyleImage(
    context: Context,
    uri: Uri,
    maxSize: Int = STYLE_IMAGE_MAX_SIZE
): String? = withContext(Dispatchers.IO) {
    try {
        val resolver = context.contentResolver

        //先只读取尺寸
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        //按 2 的幂次降采样，避免大图直接解码导致内存溢出
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return@withContext null

        val longest = max(decoded.width, decoded.height)
        val bitmap = if (longest > maxSize) {
            val scale = maxSize.toFloat() / longest
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else decoded

        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (_: Exception) {
        null
    }
}

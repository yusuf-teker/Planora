package com.yusufteker.planora.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.preat.peekaboo.image.picker.ResizeOptions
import com.preat.peekaboo.image.picker.SelectionMode
import com.preat.peekaboo.image.picker.rememberImagePickerLauncher

@Composable
actual fun rememberAppImagePickerLauncher(
    maxDimension: Int,
    compressionQuality: Int,
    onResult: (ByteArray?) -> Unit
): AppImagePickerLauncher {
    val coroutineScope = rememberCoroutineScope()
    val safeDim = maxDimension.coerceAtLeast(1)
    val safeQuality = compressionQuality.coerceIn(1, 100) / 100.0
    val peekabooLauncher = rememberImagePickerLauncher(
        selectionMode = SelectionMode.Single,
        scope = coroutineScope,
        resizeOptions = ResizeOptions(width = safeDim, height = safeDim, compressionQuality = safeQuality),
        onResult = { byteArrays ->
            onResult(byteArrays.firstOrNull())
        }
    )

    return remember(peekabooLauncher) {
        object : AppImagePickerLauncher {
            override fun launch() {
                peekabooLauncher.launch()
            }
        }
    }
}

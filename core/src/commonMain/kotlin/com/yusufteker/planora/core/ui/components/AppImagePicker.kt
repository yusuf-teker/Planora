package com.yusufteker.planora.core.ui.components

import androidx.compose.runtime.Composable

interface AppImagePickerLauncher {
    fun launch()
}

/**
 * Robust cross-platform Image Picker for KMP.
 * On Android, uses PhotoPicker with automatic fallback to GetContent if ActivityNotFoundException occurs.
 * On iOS, uses PHPickerViewController.
 *
 * @param maxDimension Maximum width/height in pixels when resizing the selected image before upload.
 * @param compressionQuality JPEG compression quality percentage in `1..100`.
 * @param onResult Callback receiving the compressed image bytes, or `null` if cancelled/failed.
 * @return An [AppImagePickerLauncher] instance whose `launch()` method opens the system picker.
 */
@Composable
expect fun rememberAppImagePickerLauncher(
    maxDimension: Int = 800,
    compressionQuality: Int = 80,
    onResult: (ByteArray?) -> Unit
): AppImagePickerLauncher

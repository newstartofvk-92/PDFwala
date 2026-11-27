package com.example.pdfwala.data.reader

import android.graphics.Bitmap

sealed interface RenderResult {
    data class Success(
        val bitmap: Bitmap,
        val pageIndex: Int,
        val width: Int,
        val height: Int
    ) : RenderResult

    data class Error(val throwable: Throwable) : RenderResult
    object PasswordRequired : RenderResult
    object UnsupportedPasswordProtected : RenderResult
}

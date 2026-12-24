package com.trendoc.pdflite.util

import com.trendoc.pdflite.R
import androidx.annotation.StringRes
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException

object PdfErrorMessages {

    @StringRes val PASSWORD_PROTECTED = R.string.error_password_protected
    @StringRes val CORRUPTED_OR_PASSWORD_PROTECTED = R.string.error_unreadable
    @StringRes val SAVE_FAILED_SINGLE = R.string.error_save_failed_single
    @StringRes val SAVE_FAILED_PLURAL = R.string.error_save_failed_plural
    @StringRes val WRITE_FAILED = R.string.error_write_failed

    @StringRes val SAVE_FAILED_OUTPUT_FOLDER =
        R.string.error_save_failed_output_folder

    @StringRes
    fun forOpenFailure(error: Throwable): Int = when (error) {
        is InvalidPasswordException, is SecurityException -> PASSWORD_PROTECTED
        else -> CORRUPTED_OR_PASSWORD_PROTECTED
    }
}

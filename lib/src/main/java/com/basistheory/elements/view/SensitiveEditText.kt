package com.basistheory.elements.view

import android.content.Context
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import androidx.appcompat.widget.AppCompatEditText
import com.basistheory.elements.BuildConfig
import java.lang.Exception

internal class SensitiveEditText(
    context: Context
) : AppCompatEditText(context, null, androidx.appcompat.R.attr.editTextStyle) {

    var allowTextAccess: Boolean = false
        internal set

    // AppCompat installs its own watchers before subclass initialization.
    private val debugWatchers: MutableList<TextWatcher>? = mutableListOf<TextWatcher>()
    private var scanProtected = false

    fun protectScanInput() {
        scanProtected = true
        debugWatchers?.forEach { super.removeTextChangedListener(it) }
        debugWatchers?.clear()
        isLongClickable = false
        imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }

    override fun onTextContextMenuItem(id: Int): Boolean {
        if (scanProtected && id != android.R.id.paste && id != android.R.id.pasteAsPlainText) return false
        return super.onTextContextMenuItem(id)
    }

    override fun addTextChangedListener(watcher: TextWatcher?) {
        if (allowTextAccess || (BuildConfig.DEBUG && !scanProtected)) {
            if (!allowTextAccess && watcher != null) debugWatchers?.add(watcher)
            super.addTextChangedListener(watcher)
        }
    }

    override fun removeTextChangedListener(watcher: TextWatcher?) {
        if (watcher != null) debugWatchers?.remove(watcher)
        super.removeTextChangedListener(watcher)
    }

    override fun getText(): Editable? {
        var isInternalInvocation: Boolean = false
        try {
            val stackTrace = Thread.currentThread().stackTrace
            val indexOfBtEditText =
                stackTrace.indexOfLast { e -> e.className == "com.basistheory.elements.view.SensitiveEditText" }
            isInternalInvocation =
                stackTrace[indexOfBtEditText + 1].className.startsWith("android.widget.") || stackTrace[indexOfBtEditText + 1].className.startsWith(
                    "android.view."
                )
        } catch (_: Exception) { }

        val text = super.getText()
        return if (allowTextAccess || text.isNullOrBlank() || isInternalInvocation || (BuildConfig.DEBUG && !scanProtected)) {
            text
        } else {
            SpannableStringBuilder("*".repeat(text.length))
        }
    }
}
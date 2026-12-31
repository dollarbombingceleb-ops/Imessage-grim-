package com.grimsystems.imessage

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** The optional iPhone-style keyboard for other apps. The user turns it on in Android settings. */
class KeyboardService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    private var change by mutableIntStateOf(0)

    override fun onCreate() {
        super.onCreate()
        saved.performRestore(null)
        registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override fun onDestroy() { registry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY); super.onDestroy() }
    override fun onWindowShown() { super.onWindowShown(); registry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    override fun onWindowHidden() { super.onWindowHidden(); registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP) }
    override fun onEvaluateFullscreenMode() = false
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) { super.onStartInputView(info, restarting); change++ }
    override fun onUpdateSelection(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int) {
        super.onUpdateSelection(a, b, c, d, e, f); change++
    }

    private fun isPassword(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        val v = type and InputType.TYPE_MASK_VARIATION
        return v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
            v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            (type and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
    }

    private fun delete() {
        val input = currentInputConnection ?: return
        if (!input.getSelectedText(0).isNullOrEmpty()) { input.commitText("", 1); return }
        val before = input.getTextBeforeCursor(32, 0)?.toString() ?: ""
        if (before.isEmpty()) return
        val after = backspace(before, before.length, before.length).text
        input.deleteSurroundingText(before.length - after.length, 0)
    }

    private fun type(s: String) {
        val input = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val multiline = info != null && info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (s == "\n" && !multiline) { if (!sendDefaultEditorAction(true)) input.commitText(s, 1) } else input.commitText(s, 1)
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setContent {
                val prefs = remember { Prefs(this@KeyboardService) }
                val dark = when (prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
                CompositionLocalProvider(LocalColors provides if (dark) Dark else Light) {
                    val tick = change
                    val before = remember(tick) { currentInputConnection?.getTextBeforeCursor(64, 0)?.toString() ?: "" }
                    val caps = remember(tick) {
                        (currentInputConnection?.getCursorCapsMode(currentInputEditorInfo?.inputType ?: 0) ?: 0) != 0
                    }
                    IosKeyboard(caps, prefs.haptics, if (isPassword()) emptyList() else suggest(before),
                        onSuggestion = { word ->
                            currentInputConnection?.deleteSurroundingText(currentWord(before).length, 0)
                            currentInputConnection?.commitText("$word ", 1)
                        },
                        onText = { type(it) }, onDelete = { delete() },
                        onGlobe = {
                            if (Build.VERSION.SDK_INT < 28 || !switchToNextInputMethod(false))
                                getSystemService(InputMethodManager::class.java).showInputMethodPicker()
                        },
                        onMic = null)
                }
            }
        }
    }
}

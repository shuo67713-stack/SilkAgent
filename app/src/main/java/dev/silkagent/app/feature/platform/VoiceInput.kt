package dev.silkagent.app.feature.platform

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * 语音输入封装：系统 SpeechRecognizer 听写，结果回填 Composer。
 *
 * 整合点：
 * 1. Manifest 增加 `<uses-permission android:name=
 *    "android.permission.RECORD_AUDIO" />`，并建议加
 *    `<queries><intent><action android:name=
 *    "android.speech.RecognitionService" /></intent></queries>`
 *    （Android 11+ 包可见性，否则 isRecognitionAvailable 可能误报 false）。
 *    本文件不改 Manifest。
 * 2. 运行时权限由整合者在点麦克风时申请 RECORD_AUDIO；未授予时
 *    [start] 直接走 onError 回调，不崩溃。
 * 3. 必须在主线程构造与调用（SpeechRecognizer 要求）；Compose 里用
 *    remember 创建、DisposableEffect 里 [destroy]。
 * 4. Composer 麦克风按钮：[isAvailable] 为 false 时隐藏或禁用；
 *    onPartial 做实时上屏，onResult 定稿。
 */
enum class VoiceInputState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR,
}

class VoiceInputController(
    private val context: Context,
    private val onResult: (String) -> Unit,
    private val onPartial: (String) -> Unit = {},
    private val onError: (Int, String) -> Unit = { _, _ -> },
    private val onStateChanged: (VoiceInputState) -> Unit = {},
) : RecognitionListener {

    private var recognizer: SpeechRecognizer? = null

    var state: VoiceInputState = VoiceInputState.IDLE
        private set

    /** 设备是否有可用的语音识别服务。 */
    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * 开始听写。[languageTag] 默认中文普通话；离线识别取决于设备
     * 语音包，无网且无离线包时走 onError。
     */
    fun start(languageTag: String = "zh-CN") {
        if (!isAvailable()) {
            fail(SpeechRecognizer.ERROR_CLIENT, "设备没有可用的语音识别服务")
            return
        }
        if (!hasMicPermission()) {
            fail(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, "未授予录音权限")
            return
        }
        stopInternal()
        val speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = speechRecognizer
        speechRecognizer.setRecognitionListener(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        setState(VoiceInputState.LISTENING)
        speechRecognizer.startListening(intent)
    }

    /** 停止并等待最终结果。 */
    fun stop() {
        recognizer?.stopListening()
        if (state == VoiceInputState.LISTENING) setState(VoiceInputState.PROCESSING)
    }

    /** 取消本次听写，不产出结果。 */
    fun cancel() {
        recognizer?.cancel()
        setState(VoiceInputState.IDLE)
    }

    /** 释放识别器；页面销毁时必须调用。 */
    fun destroy() {
        stopInternal()
        setState(VoiceInputState.IDLE)
    }

    private fun stopInternal() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun setState(next: VoiceInputState) {
        state = next
        onStateChanged(next)
    }

    private fun fail(code: Int, message: String) {
        setState(VoiceInputState.ERROR)
        onError(code, message)
    }

    // ---- RecognitionListener ----

    override fun onReadyForSpeech(params: Bundle?) = Unit

    override fun onBeginningOfSpeech() = Unit

    override fun onRmsChanged(rmsdB: Float) = Unit

    override fun onBufferReceived(buffer: ByteArray?) = Unit

    override fun onEndOfSpeech() {
        if (state == VoiceInputState.LISTENING) setState(VoiceInputState.PROCESSING)
    }

    override fun onError(error: Int) {
        fail(error, errorMessage(error))
    }

    override fun onResults(results: Bundle?) {
        val text = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
        setState(VoiceInputState.IDLE)
        if (text.isNotBlank()) onResult(text)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val text = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            .orEmpty()
        if (text.isNotBlank()) onPartial(text)
    }

    override fun onEvent(eventType: Int, params: Bundle?) = Unit

    companion object {
        fun errorMessage(code: Int): String = when (code) {
            SpeechRecognizer.ERROR_AUDIO -> "录音失败"
            SpeechRecognizer.ERROR_CLIENT -> "语音识别客户端错误"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "未授予录音权限"
            SpeechRecognizer.ERROR_NETWORK -> "网络错误，语音识别需要联网或离线语音包"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络超时"
            SpeechRecognizer.ERROR_NO_MATCH -> "没听清，请再说一次"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "语音识别忙，请稍后再试"
            SpeechRecognizer.ERROR_SERVER -> "语音识别服务错误"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没听到声音"
            else -> "语音识别失败（代码 $code）"
        }
    }
}

package com.jarvis.assistant.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

interface AudioController {
    val audioInterruptions: SharedFlow<Unit>
    val audioStatusSummary: StateFlow<String>
    val hasOutputDevice: StateFlow<Boolean>
    fun requestListeningFocus(): Boolean
    fun requestSpeakingFocus(): Boolean
    fun abandonAudioFocus()
    fun setSpeakerOutput(enabled: Boolean)
    fun refreshAudioDeviceStatus()
}

class AudioStateManager(context: Context) : AudioController {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val _audioInterruptions = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val audioInterruptions: SharedFlow<Unit> = _audioInterruptions.asSharedFlow()

    private val _audioStatusSummary = MutableStateFlow("Standard Audio Ready")
    override val audioStatusSummary: StateFlow<String> = _audioStatusSummary.asStateFlow()

    private val _hasOutputDevice = MutableStateFlow(true)
    override val hasOutputDevice: StateFlow<Boolean> = _hasOutputDevice.asStateFlow()

    private var activeFocusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                _audioStatusSummary.value = "Audio interrupted by system or another app"
                _audioInterruptions.tryEmit(Unit)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                refreshAudioDeviceStatus()
            }
        }
    }

    init {
        refreshAudioDeviceStatus()
    }

    override fun requestListeningFocus(): Boolean {
        val am = audioManager ?: return true
        return requestFocusInternal(am, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
    }

    override fun requestSpeakingFocus(): Boolean {
        val am = audioManager ?: return true
        return requestFocusInternal(am, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
    }

    private fun requestFocusInternal(am: AudioManager, gainHint: Int): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(gainHint)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            activeFocusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                gainHint
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    override fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            activeFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusChangeListener)
        }
    }

    override fun setSpeakerOutput(enabled: Boolean) {
        val am = audioManager ?: return
        @Suppress("DEPRECATION")
        runCatching {
            am.isSpeakerphoneOn = enabled
        }
        refreshAudioDeviceStatus()
    }

    override fun refreshAudioDeviceStatus() {
        val am = audioManager
        if (am == null) {
            _audioStatusSummary.value = "AudioManager unavailable"
            _hasOutputDevice.value = false
            return
        }
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        _hasOutputDevice.value = outputs.isNotEmpty()
        val hasBt = outputs.any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        val hasWired = outputs.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
        _audioStatusSummary.value = when {
            hasBt -> "Bluetooth Audio Connected"
            hasWired -> "Wired Headset Connected"
            am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION ->
                "Call / Communication Mode Active"
            else -> "Device Speaker & Microphone"
        }
    }
}

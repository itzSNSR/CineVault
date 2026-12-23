package com.example.music

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** One real connected sink reported by Android's AudioManager. */
data class MusicAudioOutput(
    val id: Int,
    val name: String,
    val kind: String,
    val priority: Int,
    /** Short device caption (product name such as "BLAUPUNKT BH", else the friendly kind). */
    val caption: String = name
)

/**
 * Real device media-volume and connected audio-output inspection.
 *
 * - Volume changes the actual Android media stream (STREAM_MUSIC), never a fake slider.
 * - Outputs come from AudioManager.getDevices(GET_DEVICES_OUTPUTS); no route is invented.
 *   The highest-priority connected sink is shown as the current output, while the
 *   Audio output sheet lists every connected sink honestly without pretending to force routing.
 */
object MusicDeviceAudio {
    private fun manager(context: Context): AudioManager? =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    fun mediaVolume(context: Context): Pair<Int, Int> {
        val am = manager(context) ?: return 0 to 15
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return current to max
    }

    fun setMediaVolume(context: Context, value: Int) {
        val am = manager(context) ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, max), 0)
        }
    }

    /** Accessible one-step media volume adjustment. */
    fun stepMediaVolume(context: Context, direction: Int) {
        val (current, max) = mediaVolume(context)
        setMediaVolume(context, (current + direction).coerceIn(0, max))
    }

    private fun isRelevantType(type: Int): Boolean = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_USB_DEVICE,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_DOCK -> true
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                type == AudioDeviceInfo.TYPE_BLE_SPEAKER || type == AudioDeviceInfo.TYPE_BLE_HEADSET
            } else false
        }
    }

    private fun kindAndLabel(type: Int): Pair<String, String> = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth" to "Bluetooth audio"
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired" to "Wired headphones"
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB" to "USB audio"
        AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing aid" to "Hearing aid"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker" to "Phone speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece" to "Phone earpiece"
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI" to "HDMI audio"
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_DOCK -> "Line" to "Line output"
        else -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_SPEAKER || type == AudioDeviceInfo.TYPE_BLE_HEADSET)
            ) {
                "Bluetooth LE" to "Bluetooth LE audio"
            } else "Audio" to "Connected audio"
        }
    }

    private fun priorityFor(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 110
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 105
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 100
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE -> 95
        AudioDeviceInfo.TYPE_HEARING_AID -> 90
        AudioDeviceInfo.TYPE_HDMI,
        AudioDeviceInfo.TYPE_HDMI_ARC -> 80
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_LINE_DIGITAL,
        AudioDeviceInfo.TYPE_AUX_LINE,
        AudioDeviceInfo.TYPE_DOCK -> 70
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 20
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> 10
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_SPEAKER || type == AudioDeviceInfo.TYPE_BLE_HEADSET)
        ) 108 else 15
    }

    private fun productOrBlank(device: AudioDeviceInfo): String {
        val product = runCatching { device.productName?.toString()?.trim().orEmpty() }.getOrDefault("")
        val generic = product.isBlank() ||
            product.equals("speaker", true) ||
            product.equals("built-in speaker", true) ||
            product.equals("audio", true) ||
            product.equals("unknown", true)
        return if (generic) "" else product
    }

    private fun displayName(device: AudioDeviceInfo): String {
        val (_, friendly) = kindAndLabel(device.type)
        val product = productOrBlank(device)
        return if (product.isBlank()) friendly else "$friendly · $product"
    }

    /** Just the product name when Android reports one (e.g. "BLAUPUNKT BH"), else the friendly kind. */
    private fun captionName(device: AudioDeviceInfo): String {
        val (_, friendly) = kindAndLabel(device.type)
        return productOrBlank(device).ifBlank { friendly }
    }

    /** All real connected output sinks, most specific first. */
    fun connectedOutputs(context: Context): List<MusicAudioOutput> {
        val am = manager(context) ?: return emptyList()
        val devices = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }
            .getOrDefault(emptyList())
        return devices
            .filter { it.isSink && isRelevantType(it.type) }
            .map { d ->
                MusicAudioOutput(
                    id = d.id,
                    name = displayName(d),
                    kind = kindAndLabel(d.type).first,
                    priority = priorityFor(d.type) + if (d.isSink) 1 else 0,
                    caption = captionName(d)
                )
            }
            .distinctBy { it.id }
            .sortedByDescending { it.priority }
    }

    fun currentOutputName(context: Context): String =
        connectedOutputs(context).firstOrNull()?.name ?: "Device audio"

    fun currentOutputCaption(context: Context): String =
        connectedOutputs(context).firstOrNull()?.caption ?: "Phone speaker"
}

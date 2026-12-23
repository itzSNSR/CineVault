package com.example.ui.music

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.data.network.LrcLibClient
import com.example.music.MusicPlayerController
import com.example.music.VocalRemoverState
import com.example.ui.theme.*
import com.example.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.sqrt

/**
 * Universal Karaoke + Experimental Vocal Remover + Private Voice Recording
 *.
 *
 * - Works on ANY song without switching providers or adding a karaoke provider.
 * - Microphone is OFF by default; permission requested ONLY on deliberate mic tap.
 * - Compact **Vocal Remover** row with visible **Experimental** badge & switch (OFF by default);
 *   strength slider appears ONLY when enabled; bypasses automatically on exit/song change/mono.
 * - Immediately releases mic & saves/stops recording on Stop, Pause, Back, exit, or background.
 */
@Composable
fun MusicKaraokeScreen(
    viewModel: MusicViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val track by MusicPlayerController.currentTrack.collectAsState()
    val lyrics by MusicPlayerController.lyrics.collectAsState()
    val lyricsLoading by MusicPlayerController.isLyricsLoading.collectAsState()
    val positionMs by MusicPlayerController.positionMs.collectAsState()
    val isPlaying by MusicPlayerController.isPlaying.collectAsState()

    val vrEnabled by VocalRemoverState.enabled.collectAsState()
    val vrStrength by VocalRemoverState.strength.collectAsState()
    val vrSupported by VocalRemoverState.supported.collectAsState()
    val vrReason by VocalRemoverState.unavailableReason.collectAsState()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var micOn by remember { mutableStateOf(false) }
    var micLevel by remember { mutableFloatStateOf(0f) }
    var voiceVolume by remember { mutableFloatStateOf(0.75f) }
    var isRecording by remember { mutableStateOf(false) }
    var recordElapsedSec by remember { mutableIntStateOf(0) }
    var mediaRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }

    fun stopRecordingAndMic(showSavedToast: Boolean) {
        if (isRecording) {
            runCatching {
                mediaRecorder?.stop()
                mediaRecorder?.release()
            }
            mediaRecorder = null
            isRecording = false
            recordElapsedSec = 0
            val f = recordingFile
            recordingFile = null
            if (showSavedToast && f != null && f.isFile && f.length() > 1024L) {
                viewModel.refreshKaraokeRecordings()
                Toast.makeText(context, "Saved to Library → Karaoke", Toast.LENGTH_SHORT).show()
            } else {
                f?.delete()
            }
        }
        micOn = false
        micLevel = 0f
    }

    fun exitScreen() {
        stopRecordingAndMic(showSavedToast = isRecording)
        VocalRemoverState.resetBypass()
        onClose()
    }

    BackHandler { exitScreen() }

    // Immediately release mic and bypass vocal remover when backgrounded or disposed.
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopRecordingAndMic(showSavedToast = isRecording)
                VocalRemoverState.resetBypass()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            stopRecordingAndMic(showSavedToast = isRecording)
            VocalRemoverState.resetBypass()
        }
    }

    // Live mic meter via AudioRecord ONLY when mic is on and NOT actively holding MediaRecorder.
    LaunchedEffect(micOn, isRecording, hasMicPermission) {
        if (!micOn || isRecording || !hasMicPermission) {
            micLevel = 0f
            return@LaunchedEffect
        }
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1024)
        val recorder = runCatching {
            AudioRecord(MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
        }.getOrNull() ?: return@LaunchedEffect
        try {
            recorder.startRecording()
            val buf = ShortArray(512)
            while (isActive && micOn && !isRecording) {
                val read = recorder.read(buf, 0, buf.size)
                if (read > 0) {
                    var sum = 0.0
                    for (i in 0 until read) sum += buf[i].toDouble() * buf[i].toDouble()
                    val rms = sqrt(sum / read)
                    micLevel = (rms / 9000.0).toFloat().coerceIn(0f, 1f)
                }
                delay(60)
            }
        } finally {
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            micLevel = 0f
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) return@LaunchedEffect
        while (isActive && isRecording) {
            delay(1000)
            recordElapsedSec++
            micLevel = 0.35f + (recordElapsedSec % 3) * 0.15f
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) micOn = true
        else Toast.makeText(context, "Mic access denied. Lyrics and backing remain available.", Toast.LENGTH_SHORT).show()
    }

    fun startVoiceRecording() {
        if (!hasMicPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val title = track?.title?.replace(Regex("[^a-zA-Z0-9]+"), "_")?.take(28).orEmpty().ifBlank { "Take" }
        val dir = File(context.filesDir, "CineMusic/karaoke").apply { mkdirs() }
        val file = File(dir, "${System.currentTimeMillis()}__${title}.m4a")
        runCatching {
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context)
            else @Suppress("DEPRECATION") MediaRecorder()
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioEncodingBitRate(128_000)
            rec.setAudioSamplingRate(44_100)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recordingFile = file
            mediaRecorder = rec
            isRecording = true
            recordElapsedSec = 0
        }.onFailure {
            runCatching { file.delete() }
            Toast.makeText(context, "Could not start recording on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    val current = track
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF281920), Color(0xFF0E0D11))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {})
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { exitScreen() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close Karaoke", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Karaoke", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (current != null) {
                        Text(current.title, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(
                    onClick = {
                        if (isPlaying) {
                            stopRecordingAndMic(showSavedToast = isRecording)
                            MusicPlayerController.togglePlayPause(context)
                        } else {
                            MusicPlayerController.togglePlayPause(context)
                        }
                    },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White
                    )
                }
            }

            // Lyrics viewport
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                if (lyricsLoading) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                } else if (lyrics == null || (lyrics!!.syncedLines.isEmpty() && lyrics!!.plainText.isBlank())) {
                    Text(
                        "Lyrics not available for this track.\nYou can still sing along or use Vocal Remover.",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                } else {
                    val lines = remember(lyrics) {
                        if (lyrics!!.syncedLines.isNotEmpty()) lyrics!!.syncedLines
                        else lyrics!!.plainText.lines().filter { it.isNotBlank() }.map { com.example.data.model.LrcLine(-1L, it) }
                    }
                    val activeIdx = remember(lines, positionMs, lyrics!!.isSynced) {
                        if (lyrics!!.isSynced) LrcLibClient.findActiveLineIndex(lines, positionMs) else -1
                    }
                    val listState = rememberLazyListState()
                    LaunchedEffect(activeIdx) {
                        if (lyrics!!.isSynced && activeIdx >= 0) {
                            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
                        }
                    }
                    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(lines) { idx, line ->
                            val active = lyrics!!.isSynced && idx == activeIdx
                            Text(
                                text = line.text,
                                color = if (active) Color.White else Color.White.copy(alpha = 0.45f),
                                fontSize = if (active) 22.sp else 16.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // Compact Experimental Vocal Remover card (OFF by default, slider hidden when off!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Vocal Remover", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF4A3A1A))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Experimental", color = Color(0xFFFFD07A), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    Switch(
                        checked = vrEnabled,
                        enabled = vrSupported,
                        onCheckedChange = { VocalRemoverState.setEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = BrandMusicGreen)
                    )
                }
                if (!vrSupported && vrReason != null) {
                    Text(vrReason.orEmpty(), color = Color(0xFFFF9A9A), fontSize = 11.sp)
                } else if (vrEnabled) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reduction", color = Color.White.copy(alpha = 0.78f), fontSize = 12.sp, modifier = Modifier.width(68.dp))
                        Slider(
                            value = vrStrength,
                            onValueChange = { VocalRemoverState.setStrength(it) },
                            colors = SliderDefaults.colors(thumbColor = BrandMusicGreen, activeTrackColor = BrandMusicGreen),
                            modifier = Modifier.weight(1f)
                        )
                        Text("${(vrStrength * 100).toInt()}%", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(38.dp))
                    }
                }
                Text(
                    "Experimental feature. Vocal removal may be incomplete and may affect audio quality. Headphones recommended.",
                    color = Color.White.copy(alpha = 0.58f),
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }

            // Mic & Recording panel (Mic OFF by default, deliberate opt-in!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.09f))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (micOn || isRecording) Icons.Filled.Mic else Icons.Filled.MicOff, contentDescription = null, tint = if (isRecording) Color(0xFFFF6B6B) else if (micOn) BrandMusicGreen else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        when {
                            isRecording -> "Recording voice · ${formatMusicDuration(recordElapsedSec.toLong())}"
                            micOn -> "Microphone on"
                            else -> "Microphone off"
                        },
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (micOn || isRecording) {
                    LinearProgressIndicator(
                        progress = { micLevel },
                        color = if (isRecording) Color(0xFFFF6B6B) else BrandMusicGreen,
                        trackColor = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
                    )
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Voice level", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                        Slider(
                            value = voiceVolume,
                            onValueChange = { voiceVolume = it },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                        )
                        Text("${(voiceVolume * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            if (isRecording) stopRecordingAndMic(showSavedToast = true)
                            else if (micOn) micOn = false
                            else if (hasMicPermission) micOn = true
                            else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text(if (micOn) "Mute mic" else "Turn on mic", color = Color.White, fontSize = 13.sp)
                    }
                    Button(
                        onClick = {
                            if (isRecording) stopRecordingAndMic(showSavedToast = true)
                            else startVoiceRecording()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) Color(0xFFFF6B6B) else Color.White,
                            contentColor = Color(0xFF1A1214)
                        ),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text(if (isRecording) "Stop & save" else "Record", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

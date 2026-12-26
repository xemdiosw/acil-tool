package com.mehmet_emin.basictool

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private enum class FlashMode(val label: String) {
    OFF("Kapalı"),
    SOLID("Sabit"),
    SOS("SOS"),
    STROBE("Çakar"),
    SYNC("Ritim")
}

private enum class SoundMode(val label: String) {
    OFF("Kapalı"),
    SIREN("Siren"),
    ALARM("Alarm"),
    MORSE("Mors"),
    SWEEP("Tarama"),
    NOISE("Gürültü")
}

private data class PresetItem(
    val title: String,
    val subtitle: String,
    val flash: FlashMode,
    val sound: SoundMode,
    val vibrate: Boolean,
    val accent: Color
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scheme = darkColorScheme(
            primary = Color(0xFF4FC3F7),
            surface = Color(0xFF0E1116),
            background = Color(0xFF0E1116)
        )
        setContent {
            MaterialTheme(colorScheme = scheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MultiToolScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MultiToolScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isRunning by remember { mutableStateOf(false) }
    var flashMode by remember { mutableStateOf(FlashMode.SOS) }
    var soundMode by remember { mutableStateOf(SoundMode.SIREN) }
    var vibrateEnabled by remember { mutableStateOf(true) }

    var volume by remember { mutableFloatStateOf(0.8f) }
    var strobeMs by remember { mutableFloatStateOf(110f) }
    var morseText by remember { mutableStateOf("SOS") }

    var flashJob by remember { mutableStateOf<Job?>(null) }
    var soundJob by remember { mutableStateOf<Job?>(null) }

    val cameraManager = remember {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }
    val flashCameraId = remember {
        runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    fun setFlash(on: Boolean) {
        val id = flashCameraId ?: return
        runCatching { cameraManager.setTorchMode(id, on) }
    }

    fun vibratePulse(ms: Long) {
        if (!vibrateEnabled) return
        runCatching {
            val dur = ms.coerceAtLeast(25L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(dur, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(dur)
            }
        }
    }

    fun applyAlarmVolume(fraction: Float) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = (max * fraction).toInt().coerceIn(0, max)
            am.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
        }
    }

    fun playCleanTone(
        startHz: Double,
        endHz: Double,
        durationMs: Int,
        amp: Float,
        noise: Boolean,
        dualTone: Boolean = false
    ) {
        runCatching {
            val sampleRate = 44100
            val count = (sampleRate * (durationMs / 1000.0)).toInt().coerceAtLeast(1)
            val pcm = ShortArray(count)
            val fadeSamples = min(count / 8, (sampleRate * 0.015).toInt()).coerceAtLeast(1)
            var phase1 = 0.0
            var phase2 = 0.0
            var prevNoise = 0.0

            for (i in 0 until count) {
                val progress = i.toDouble() / count.coerceAtLeast(1)
                val envelope = when {
                    i < fadeSamples -> i.toDouble() / fadeSamples
                    i > count - fadeSamples -> (count - i).toDouble() / fadeSamples
                    else -> 1.0
                }

                val rawSample = if (noise) {
                    val white = Random.nextDouble(-1.0, 1.0)
                    prevNoise = 0.72 * prevNoise + 0.28 * white
                    prevNoise * 1.4
                } else {
                    val freq = startHz + (endHz - startHz) * progress
                    phase1 += 2.0 * PI * freq / sampleRate
                    val wave1 = sin(phase1)
                    if (dualTone) {
                        phase2 += 2.0 * PI * (freq * 1.25) / sampleRate
                        0.65 * wave1 + 0.35 * sin(phase2)
                    } else {
                        wave1
                    }
                }

                val scaled = (rawSample * envelope * amp.coerceIn(0f, 1f) * 0.85)
                    .coerceIn(-1.0, 1.0)
                pcm[i] = (scaled * Short.MAX_VALUE).toInt().toShort()
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(durationMs.toLong())
            runCatching { track.stop() }
            track.release()
        }
    }

    fun buildMorse(text: String): List<Pair<Boolean, Long>> {
        val table = mapOf(
            'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
            'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
            'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
            'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
            'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
            'Z' to "--..", '0' to "-----", '1' to ".----", '2' to "..---",
            '3' to "...--", '4' to "....-", '5' to ".....", '6' to "-....",
            '7' to "--...", '8' to "---..", '9' to "----."
        )
        val unit = 165L
        val clean = text.uppercase().filter { it in table || it == ' ' }.ifBlank { "SOS" }
        val steps = mutableListOf<Pair<Boolean, Long>>()
        for (ch in clean) {
            if (ch == ' ') {
                steps += false to unit * 4
                continue
            }
            val code = table[ch].orEmpty()
            code.forEachIndexed { idx, c ->
                val dur = if (c == '-') unit * 3 else unit
                steps += true to dur
                if (idx < code.lastIndex) steps += false to unit
            }
            steps += false to unit * 3
        }
        steps += false to unit * 5
        return steps
    }

    fun stopAll() {
        flashJob?.cancel()
        soundJob?.cancel()
        flashJob = null
        soundJob = null
        setFlash(false)
        runCatching { vibrator.cancel() }
        isRunning = false
    }

    fun startAll() {
        stopAll()
        isRunning = true

        if (soundMode != SoundMode.OFF) {
            applyAlarmVolume(volume)
        }

        flashJob = scope.launch(Dispatchers.IO) {
            try {
                when (flashMode) {
                    FlashMode.OFF -> setFlash(false)
                    FlashMode.SOLID -> {
                        setFlash(true)
                        vibratePulse(450L)
                        while (isActive) delay(1000L)
                    }
                    FlashMode.STROBE -> {
                        while (isActive) {
                            val d = strobeMs.toLong().coerceAtLeast(50L)
                            setFlash(true)
                            vibratePulse(d)
                            delay(d)
                            setFlash(false)
                            delay(d)
                        }
                    }
                    FlashMode.SOS -> {
                        val steps = buildMorse(morseText)
                        while (isActive) {
                            for ((on, dur) in steps) {
                                if (!isActive) break
                                setFlash(on)
                                if (on) vibratePulse(dur)
                                delay(dur)
                            }
                        }
                    }
                    FlashMode.SYNC -> {
                        while (isActive) {
                            setFlash(true)
                            vibratePulse(220L)
                            delay(240L)
                            setFlash(false)
                            delay(240L)
                        }
                    }
                }
            } finally {
                setFlash(false)
            }
        }

        soundJob = scope.launch(Dispatchers.IO) {
            when (soundMode) {
                SoundMode.OFF -> Unit
                SoundMode.SIREN -> {
                    while (isActive) {
                        playCleanTone(580.0, 1480.0, 480, volume, noise = false, dualTone = true)
                        if (!isActive) break
                        playCleanTone(1480.0, 580.0, 480, volume, noise = false, dualTone = true)
                    }
                }
                SoundMode.ALARM -> {
                    while (isActive) {
                        playCleanTone(1750.0, 1750.0, 240, volume, noise = false, dualTone = true)
                        if (!isActive) break
                        delay(150L)
                    }
                }
                SoundMode.MORSE -> {
                    val steps = buildMorse(morseText)
                    while (isActive) {
                        for ((on, dur) in steps) {
                            if (!isActive) break
                            if (on) {
                                playCleanTone(980.0, 980.0, dur.toInt().coerceAtMost(850), volume, noise = false)
                            } else {
                                delay(dur)
                            }
                        }
                    }
                }
                SoundMode.SWEEP -> {
                    while (isActive) {
                        playCleanTone(320.0, 2200.0, 950, volume, noise = false)
                    }
                }
                SoundMode.NOISE -> {
                    while (isActive) {
                        playCleanTone(0.0, 0.0, 450, volume, noise = true)
                    }
                }
            }
        }
    }

    fun applyPreset(item: PresetItem) {
        flashMode = item.flash
        soundMode = item.sound
        vibrateEnabled = item.vibrate
        startAll()
    }

    DisposableEffect(Unit) {
        onDispose { stopAll() }
    }

    val presets = remember {
        listOf(
            PresetItem("SOS Tam", "Flaş + Mors + Titreşim", FlashMode.SOS, SoundMode.MORSE, true, Color(0xFFD84315)),
            PresetItem("Siren + Çakar", "Yüksek Uyarı", FlashMode.STROBE, SoundMode.SIREN, true, Color(0xFFC62828)),
            PresetItem("Alarm", "Kesikli Çift Ton", FlashMode.SYNC, SoundMode.ALARM, true, Color(0xFFEF6C00)),
            PresetItem("Sade Fener", "Sadece Işık", FlashMode.SOLID, SoundMode.OFF, false, Color(0xFF2E7D32))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Flash & Sound Tool",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Flaş: ${flashMode.label}  •  Ses: ${soundMode.label}",
                                fontSize = 13.sp,
                                color = Color(0xFFB0BEC5)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            color = if (isRunning) Color(0x33FF5252) else Color(0x2290A4AE),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isRunning) Color(0xFFFF5252) else Color(0xFF607D8B)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            if (isRunning) Color(0xFFFF5252) else Color(0xFF90A4AE),
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isRunning) "AKTİF" else "HAZIR",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text("Hızlı Modlar", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE0E6ED))
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    maxItemsInEachRow = 2,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    presets.forEach { preset ->
                        Surface(
                            onClick = { applyPreset(preset) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = preset.accent.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, preset.accent.copy(alpha = 0.7f))
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    preset.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    preset.subtitle,
                                    fontSize = 12.sp,
                                    color = Color(0xFFCFD8DC)
                                )
                            }
                        }
                    }
                }
            }

            item {
                SectionCard {
                    Text("Flaş Kanalı", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FlashMode.entries.forEach { mode ->
                            ModeChip(
                                label = mode.label,
                                selected = flashMode == mode,
                                onClick = {
                                    flashMode = mode
                                    if (isRunning) startAll()
                                }
                            )
                        }
                    }
                }
            }

            item {
                SectionCard {
                    Text("Hoparlör Kanalı", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SoundMode.entries.forEach { mode ->
                            ModeChip(
                                label = mode.label,
                                selected = soundMode == mode,
                                onClick = {
                                    soundMode = mode
                                    if (isRunning) startAll()
                                }
                            )
                        }
                    }
                }
            }

            item {
                SectionCard {
                    Text("Ayarlar", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))

                    ModeChip(
                        label = if (vibrateEnabled) "Titreşim Açık" else "Titreşim Kapalı",
                        selected = vibrateEnabled,
                        onClick = { vibrateEnabled = !vibrateEnabled }
                    )

                    Spacer(Modifier.height(10.dp))
                    Text("Alarm Ses Seviyesi: ${(volume * 100).toInt()}%", fontSize = 13.sp, color = Color(0xFFCFD8DC))
                    Slider(
                        value = volume,
                        onValueChange = {
                            volume = it
                            applyAlarmVolume(it)
                        },
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF4FC3F7))
                    )

                    Text("Çakar Hızı: ${strobeMs.toInt()} ms", fontSize = 13.sp, color = Color(0xFFCFD8DC))
                    Slider(
                        value = strobeMs,
                        onValueChange = { strobeMs = it },
                        valueRange = 50f..300f,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFF4FC3F7))
                    )

                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = morseText,
                        onValueChange = { morseText = it },
                        label = { Text("Mors Metni (örn. SOS)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Surface(
            color = Color(0xFF151922),
            tonalElevation = 4.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { startAll() },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0288D1),
                        contentColor = Color.White
                    )
                ) {
                    Text("BAŞLAT", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
                OutlinedButton(
                    onClick = { stopAll() },
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, Color(0xFF546E7A))
                ) {
                    Text("DURDUR", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF161B24),
        border = BorderStroke(1.dp, Color(0xFF263040))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color(0xFF1E2633),
            labelColor = Color(0xFFCFD8DC),
            selectedContainerColor = Color(0xFF0288D1),
            selectedLabelColor = Color.White
        )
    )
}
package com.focusflight.core.designsystem

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * One-shot sound effects. Each maps to candidate file names under assets/sfx/ (ogg, loudness-normalised);
 * the first one present wins. When none is bundled the procedural [FFSound] synth plays a stand-in, so
 * every cue is audible even without the sound pack.
 */
enum class Sfx(val gain: Float, vararg val files: String) {
    // UI
    Tap(0.55f, "ui_tap"),
    TapSoft(0.5f, "ui_tap_soft", "ui_tap"),
    Select(0.6f, "map_select", "ui_tap"),
    ToggleOn(0.7f, "ui_toggle_on"),
    ToggleOff(0.7f, "ui_toggle_off"),
    Confirm(0.75f, "ui_tap", "ui_success"),
    Back(0.5f, "ui_tap_soft"),
    Swipe(0.6f, "ui_swipe"),
    PageFlip(0.7f, "ui_page_flip"),
    FolderOpen(0.8f, "ui_folder_open"),
    FolderClose(0.8f, "ui_folder_close"),
    Error(0.7f, "ui_error"),
    Success(0.8f, "ui_success"),
    Tick(0.45f, "ruler_tick"),
    MapSelect(0.75f, "map_select"),
    GlobeSpin(0.6f, "globe_spin"),
    // tickets
    CardFlip(0.75f, "card_flip_metal"),
    Stamp(0.85f, "stamp"),
    PaperTear(0.9f, "paper_tear"),
    PaperFall(0.8f, "paper_fall"),
    LetterOpen(0.85f, "letter_open"),
    // cabin / flight
    SeatSelect(0.75f, "seat_select"),
    SeatbeltClick(0.85f, "seatbelt_click"),
    WindowShade(0.8f, "window_shade"),
    Chime(0.85f, "cabin_chime"),
    Boarding(0.85f, "boarding_announce_chime", "cabin_chime"),
    DoorClose(0.85f, "door_close"),
    EngineSpool(0.9f, "engine_spool"),
    Takeoff(0.95f, "takeoff_roll"),
    GearUp(0.75f, "landing_gear"),
    Touchdown(0.9f, "touchdown"),
    // focus / membership
    FocusComplete(0.85f, "focus_complete"),
    Pause(0.75f, "focus_pause"),
    Resume(0.6f, "ui_toggle_on"),
    Reminder(0.75f, "reminder_soft"),
    Unlock(0.9f, "invite_unlock"),
    ;
    /** Long cues stream through MediaPlayer (SoundPool caps decoded sample size on some devices). */
    val long: Boolean get() = this == EngineSpool || this == Takeoff || this == Touchdown || this == GearUp || this == FocusComplete
}

/** Looping beds (MediaPlayer, sample-exact Ogg loops cross-faded offline). */
enum class Loop(val gain: Float, vararg val files: String) {
    Cabin(0.6f, "cabin_ambience_loop"),
    Wind(0.45f, "wind_cloud_loop"),
    Rain(0.5f, "rain_window_loop"),
}

object FFAudio {
    @Volatile var enabled = true
    @Volatile var volume = 0.8f
    private var pool: SoundPool? = null
    private val ids = ConcurrentHashMap<String, Int>()
    private val loaded = ConcurrentHashMap.newKeySet<Int>()
    private var files: Set<String> = emptySet()
    private var app: Context? = null
    private val loops = HashMap<Loop, MediaPlayer>()
    private val loopGain = HashMap<Loop, Float>()
    private val lastPlay = ConcurrentHashMap<Sfx, Long>()

    /** Indexes assets/sfx and preloads every one-shot into a SoundPool. Safe to call more than once. */
    fun init(context: Context) {
        if (pool != null) return
        val ctx = context.applicationContext
        app = ctx
        files = runCatching { ctx.assets.list("sfx")?.toSet() ?: emptySet() }.getOrDefault(emptySet())
        val sp = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
        ).build()
        sp.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded.add(id) }
        pool = sp
        Thread {
            Sfx.entries.flatMap { it.files.toList() }.distinct().forEach { name ->
                val f = fileFor(name) ?: return@forEach
                runCatching { ctx.assets.openFd("sfx/$f").use { fd -> ids[name] = sp.load(fd, 1) } }
            }
        }.apply { isDaemon = true; name = "ff-sfx-load" }.start()
    }

    private fun fileFor(name: String): String? = listOf("$name.ogg", "$name.wav", "$name.mp3").firstOrNull { it in files }

    /** True when the sound pack provides this cue (otherwise the synth stands in). */
    fun has(s: Sfx) = s.files.any { fileFor(it) != null }

    fun play(s: Sfx, gain: Float = 1f, rate: Float = 1f) {
        if (!enabled || volume <= 0.001f) return
        val now = SystemClock.uptimeMillis()
        if (now - (lastPlay[s] ?: 0L) < 40) return // de-bounce rapid repeats
        lastPlay[s] = now
        val sp = pool
        val id = s.files.firstNotNullOfOrNull { n -> ids[n]?.takeIf { it in loaded } }
        val v = (volume * s.gain * gain).coerceIn(0f, 1f)
        if (s.long) { playStream(s, v); return }
        if (sp != null && id != null) { sp.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f)); return }
        synth(s, gain)
    }

    private val streams = java.util.Collections.synchronizedList(ArrayList<MediaPlayer>())

    private fun playStream(s: Sfx, v: Float) {
        val ctx = app ?: return
        val f = s.files.firstNotNullOfOrNull { fileFor(it) } ?: return synth(s, 1f)
        runCatching {
            val mp = MediaPlayer()
            ctx.assets.openFd("sfx/$f").use { fd -> mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            mp.setVolume(v, v)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { streams.remove(it); it.release() }
            streams.add(mp)
            mp.prepareAsync()
        }
    }

    /** Stops long one-shots (e.g. leaving the takeoff before the roar ends). */
    fun stopStreams() { synchronized(streams) { streams.forEach { runCatching { it.stop(); it.release() } }; streams.clear() } }

    private fun synth(s: Sfx, gain: Float) {
        FFSound.enabled = enabled
        when (s) {
            Sfx.Chime, Sfx.Boarding, Sfx.Unlock, Sfx.FocusComplete -> FFSound.chime()
            Sfx.PaperTear -> FFSound.rip()
            Sfx.Tap, Sfx.TapSoft, Sfx.Select, Sfx.ToggleOn, Sfx.ToggleOff, Sfx.SeatSelect, Sfx.Tick, Sfx.Confirm -> FFSound.click(volume * s.gain * gain)
            else -> Unit
        }
    }

    fun isLooping(l: Loop) = loops.containsKey(l)

    fun startLoop(l: Loop) {
        if (!enabled) return
        val ctx = app ?: return
        if (loops.containsKey(l)) return
        val f = l.files.firstNotNullOfOrNull { fileFor(it) }
        if (f == null) { if (l == Loop.Cabin) { FFSound.ambienceEnabled = true; FFSound.startAmbience() }; return }
        // fade in over 1.2 s so a bed never starts with a jump
        runCatching {
            val mp = MediaPlayer()
            ctx.assets.openFd("sfx/$f").use { fd -> mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.isLooping = true
            val v = (volume * l.gain * (loopGain[l] ?: 1f)).coerceIn(0f, 1f)
            mp.setVolume(0f, 0f)
            android.util.Log.i("FFAudio", "loop start $f")
            mp.setOnPreparedListener { p ->
                p.start()
                val h = android.os.Handler(android.os.Looper.getMainLooper())
                for (i in 1..12) h.postDelayed({ if (loops[l] === p) runCatching { val k = v * i / 12f; p.setVolume(k, k) } }, i * 100L)
            }
            mp.prepareAsync()
            loops[l] = mp
        }
    }

    fun stopLoop(l: Loop) {
        loops.remove(l)?.let { mp ->
            // short fade out, then release
            val h = android.os.Handler(android.os.Looper.getMainLooper())
            val v = (volume * l.gain).coerceIn(0f, 1f)
            for (i in 1..6) h.postDelayed({ runCatching { val k = v * (6 - i) / 6f; mp.setVolume(k, k) } }, i * 60L)
            h.postDelayed({ runCatching { mp.stop(); mp.release() } }, 420L)
        }
        if (l == Loop.Cabin) FFSound.stopAmbience()
    }

    fun stopAllLoops() { Loop.entries.forEach { stopLoop(it) } }

    /** Re-applies the volume to running loops. */
    fun applyVolume() { loops.forEach { (l, mp) -> val v = (volume * l.gain * (loopGain[l] ?: 1f)).coerceIn(0f, 1f); runCatching { mp.setVolume(v, v) } } }

    /** Ducks / restores one bed (e.g. 30 % while the flight is paused). */
    fun setLoopGain(l: Loop, k: Float) { loopGain[l] = k.coerceIn(0f, 1f); applyVolume() }
}

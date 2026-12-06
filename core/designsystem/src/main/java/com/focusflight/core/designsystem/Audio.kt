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
    Tap(0.35f, "ui_tap", "ui_click"),
    Select(0.4f, "ui_select", "ui_tick", "ui_tap"),
    Toggle(0.5f, "ui_toggle", "ui_switch"),
    Confirm(0.6f, "ui_confirm", "ui_tap"),
    Back(0.4f, "ui_back", "ui_tap"),
    SheetOpen(0.45f, "ui_sheet_open", "sheet_open", "ui_swoosh"),
    SheetClose(0.4f, "ui_sheet_close", "sheet_close", "ui_swoosh"),
    Swipe(0.4f, "ui_swipe", "ui_swoosh"),
    Error(0.55f, "ui_error", "ui_denied"),
    Tick(0.25f, "ruler_tick", "ui_tick"),
    TicketPrint(0.6f, "ticket_print", "printer"),
    Stamp(0.7f, "stamp", "boarding_stamp", "passport_stamp"),
    PaperTear(0.55f, "paper_tear", "tear_notch"),
    PaperRip(0.8f, "paper_rip", "ticket_rip", "paper_tear"),
    PaperFlutter(0.5f, "paper_flutter", "paper_fall"),
    SeatSelect(0.5f, "seat_select", "seat_click", "ui_select"),
    Chime(0.8f, "seatbelt_chime", "cabin_chime", "chime"),
    Boarding(0.7f, "boarding_announce", "boarding_chime", "seatbelt_chime"),
    EngineSpool(0.85f, "engine_spool", "engine_start"),
    Takeoff(0.9f, "takeoff_roar", "takeoff", "engine_roar"),
    GearUp(0.6f, "gear_up", "landing_gear"),
    CloudWhoosh(0.5f, "cloud_whoosh", "wind_gust"),
    Touchdown(0.8f, "landing_touchdown", "touchdown", "landing"),
    Arrival(0.8f, "arrival_chime", "landing_chime", "seatbelt_chime"),
    Pause(0.5f, "flight_pause", "pause"),
    Resume(0.5f, "flight_resume", "resume"),
    WindowShade(0.6f, "window_shade", "shade_slide"),
    EnvelopeOpen(0.7f, "envelope_open", "letter_open", "paper_unfold"),
    WaxSeal(0.75f, "wax_seal_break", "seal_crack", "wax_seal"),
    CardReveal(0.7f, "card_reveal", "card_flip", "metal_card"),
    Unlock(0.8f, "membership_unlock", "unlock", "success"),
    Success(0.7f, "success", "ui_success"),
    Download(0.5f, "download_done", "success"),
    Notify(0.6f, "notification", "ui_notify"),
}

/** Looping beds (MediaPlayer). */
enum class Loop(val gain: Float, vararg val files: String) {
    Cabin(0.55f, "cabin_ambience_loop", "cabin_loop"),
    Engine(0.45f, "engine_cruise_loop", "engine_loop", "engine_hum_loop"),
    Rain(0.4f, "rain_window_loop", "rain_loop"),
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
        if (!enabled) return
        val now = SystemClock.uptimeMillis()
        if (now - (lastPlay[s] ?: 0L) < 40) return // de-bounce rapid repeats
        lastPlay[s] = now
        val sp = pool
        val id = s.files.firstNotNullOfOrNull { n -> ids[n]?.takeIf { it in loaded } }
        val v = (volume * s.gain * gain).coerceIn(0f, 1f)
        if (sp != null && id != null) { sp.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f)); return }
        synth(s, gain)
    }

    private fun synth(s: Sfx, gain: Float) {
        FFSound.enabled = enabled
        when (s) {
            Sfx.Chime, Sfx.Boarding, Sfx.Arrival, Sfx.Unlock -> FFSound.chime()
            Sfx.PaperTear -> FFSound.tear(0.6f * gain)
            Sfx.PaperRip, Sfx.WaxSeal -> FFSound.rip()
            Sfx.Tap, Sfx.Select, Sfx.Toggle, Sfx.SeatSelect, Sfx.Tick, Sfx.Confirm -> FFSound.click(volume * s.gain * gain)
            else -> Unit
        }
    }

    fun startLoop(l: Loop) {
        if (!enabled) return
        val ctx = app ?: return
        if (loops.containsKey(l)) return
        val f = l.files.firstNotNullOfOrNull { fileFor(it) }
        if (f == null) { if (l == Loop.Cabin) { FFSound.ambienceEnabled = true; FFSound.startAmbience() }; return }
        runCatching {
            val mp = MediaPlayer()
            ctx.assets.openFd("sfx/$f").use { fd -> mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            mp.isLooping = true
            val v = (volume * l.gain).coerceIn(0f, 1f)
            mp.setVolume(v, v)
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
            loops[l] = mp
        }
    }

    fun stopLoop(l: Loop) {
        loops.remove(l)?.let { runCatching { it.stop(); it.release() } }
        if (l == Loop.Cabin) FFSound.stopAmbience()
    }

    fun stopAllLoops() { Loop.entries.forEach { stopLoop(it) } }

    /** Re-applies the volume to running loops. */
    fun applyVolume() { loops.forEach { (l, mp) -> val v = (volume * l.gain).coerceIn(0f, 1f); runCatching { mp.setVolume(v, v) } } }
}

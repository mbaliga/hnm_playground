package dev.hnm.workbench.core.design

import dev.hnm.workbench.core.ir.AudioTrack
import dev.hnm.workbench.core.ir.Continuous
import dev.hnm.workbench.core.ir.ControlPoint
import dev.hnm.workbench.core.ir.CurveParam
import dev.hnm.workbench.core.ir.Envelope
import dev.hnm.workbench.core.ir.Filter
import dev.hnm.workbench.core.ir.FilterType
import dev.hnm.workbench.core.ir.HapticAudioPattern
import dev.hnm.workbench.core.ir.HapticTrack
import dev.hnm.workbench.core.ir.OscEvent
import dev.hnm.workbench.core.ir.ParameterCurve
import dev.hnm.workbench.core.ir.Transient
import dev.hnm.workbench.core.ir.Waveform
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Things people actually name when asked what something should feel like — rain, a purr, footsteps, a
 * heavy switch — written as hits and swells rather than as one generic tap. The same words always give
 * the same effect, and how it changes over time ("speeds up", "fades out") is part of the description.
 */
internal object SceneSynth {

    /** One contact: a tap for the motor and a matching short sound. */
    private data class Hit(val time: Double, val level: Double, val sharp: Double)

    /** A sustained layer: its level and sharpness over a duration, on evenly spaced points. */
    private class Swell(val seconds: Double, val sharp: Double, val points: Int = 48, val level: (Double) -> Double)

    private class Scene(val label: String, val seconds: Double, val hits: List<Hit> = emptyList(), val swell: Swell? = null)

    fun generate(prompt: String, name: String): GenerationResult? {
        val p = prompt.lowercase()
        val random = Random(p.hashCode())
        val quickens = says(p, "speed", "accelerat", "quicken", "faster and faster")
        val slackens = !quickens && says(p, "slows", "slowing", "slower and slower")
        val scene = sceneFor(p, random, if (quickens || slackens) 2 else 1) ?: return null

        val notes = mutableListOf<String>()
        val pace = when {
            says(p, "slow", "lazy", "calm", "sleepy") && !slackens -> 1.5.also { notes += "slow" }
            says(p, "fast", "quick", "racing", "rapid", "frantic") && !quickens -> 0.6.also { notes += "fast" }
            else -> 1.0
        }
        val grows = says(p, "fades in$", "fading in$", "grow", "build", "getting louder", "gets louder", "getting stronger", "gets stronger", "approach", "closer")
        val fades = !grows && says(p, "fade", "fading", "dies away", "dying", "disappear", "into the distance")
        if (quickens) notes += "speeding up"
        if (slackens) notes += "slowing down"
        if (grows) notes += "building up"
        if (fades) notes += "fading out"
        fun bend(u: Double) = when {
            quickens -> 1.55 * u - 0.55 * u * u
            slackens -> 0.45 * u + 0.55 * u * u
            else -> u
        }
        fun fade(u: Double) = when {
            grows -> 0.2 + 0.8 * u
            fades -> 1.0 - 0.85 * u
            else -> 1.0
        }
        val strength = when {
            says(p, "soft", "gentle", "light", "faint", "subtle", "quiet", "distant") -> 0.55
            says(p, "heavy", "strong", "hard", "loud", "powerful", "huge", "violent") -> 1.25
            else -> 1.0
        }

        val total = scene.seconds * pace
        fun at(time: Double) = total * bend((time / scene.seconds).coerceIn(0.0, 1.0))
        fun level(time: Double, value: Double) = (value * strength * fade((time / scene.seconds).coerceIn(0.0, 1.0))).coerceIn(0.0, 1.0)

        val taps = scene.hits.sortedBy { it.time }
            .map { Transient(round(at(it.time)), round(level(it.time, it.level)), it.sharp.coerceIn(0.0, 1.0)) }
            .filter { it.intensity > 0.02 }
        val swell = scene.swell
        val shape = swell?.let { s ->
            (0..s.points).map { i ->
                val u = i.toDouble() / s.points
                ControlPoint(round(at(u * s.seconds)), round(level(u * s.seconds, s.level(u).coerceIn(0.0, 1.0))))
            }
        }
        val tracks = buildList {
            add(
                HapticTrack(
                    id = "h1",
                    events = buildList {
                        if (swell != null) add(Continuous(0.0, round(at(swell.seconds)), 1.0, swell.sharp))
                        addAll(taps)
                    }.sortedBy { it.time },
                    curves = shape?.let { listOf(ParameterCurve(CurveParam.HAPTIC_INTENSITY, it)) }.orEmpty(),
                ),
            )
            if (taps.isNotEmpty()) add(AudioTrack(id = "a1", name = "Hits", events = taps.map(::sound)))
            if (swell != null && shape != null) add(
                AudioTrack(
                    id = "a2",
                    name = "Bed",
                    events = listOf(
                        OscEvent(
                            time = 0.0, duration = round(at(swell.seconds)), waveform = Waveform.NOISE, frequencyHz = 0.0, gain = 0.30,
                            envelope = Envelope(attack = 0.01, release = 0.05),
                            filter = Filter(FilterType.LOWPASS, 140.0 + 2_400.0 * swell.sharp * swell.sharp),
                        ),
                    ),
                    curves = listOf(ParameterCurve(CurveParam.AUDIO_GAIN, shape)),
                ),
            )
        }
        val how = if (notes.isEmpty()) "" else ", ${notes.joinToString(" and ")}"
        return GenerationResult(
            HapticAudioPattern(name = name, tracks = tracks),
            "Built ${scene.label}$how. Ask for \"softer\", \"sharper\", \"longer\" or \"slower\" to change it.",
            "on-device",
        )
    }

    /** Dull hits thump, sharp hits tick: the sound follows the same axis as the motor. */
    private fun sound(tap: Transient): OscEvent = if (tap.sharpness < 0.45) {
        OscEvent(tap.time, 0.05, Waveform.SINE, 70.0 + 130.0 * tap.sharpness, 0.5 * tap.intensity,
            Envelope(attack = 0.002, decay = 0.04, sustain = 0.2, release = 0.06))
    } else {
        OscEvent(tap.time, 0.008, Waveform.NOISE, 0.0, 0.35 * tap.intensity,
            Envelope(attack = 0.001, decay = 0.006, sustain = 0.2, release = 0.02),
            Filter(FilterType.BANDPASS, 900.0 + 5_000.0 * tap.sharpness, 1.2))
    }

    private fun sceneFor(p: String, random: Random, stretch: Int): Scene? = when {
        says(p, "rain", "drizzle", "hail", "sleet") -> {
            val tin = says(p, "tin", "metal", "roof", "window", "hail")
            Scene("rain${if (tin) " on something hard" else ""}: scattered drops, no two alike", 2.5,
                hits = scatter(random, 2.5, if (says(p, "drizzle", "light")) 7.0 else 15.0, 0.18, 0.75, if (tin) 0.9 else 0.65))
        }
        says(p, "thunder", "avalanche", "earthquake", "landslide") -> Scene("a crack and a long rolling rumble", 2.8,
            hits = listOf(Hit(0.0, 1.0, 0.35), Hit(0.09, 0.8, 0.2)),
            swell = Swell(2.8, 0.08) { u -> exp(-2.2 * u) * (0.65 + 0.35 * sin(2 * PI * (5 * u + 1.5 * u * u))) })
        says(p, "explo", "boom", "bomb", "cannon") -> Scene("one hard hit with a falling rumble behind it", 1.2,
            hits = listOf(Hit(0.0, 1.0, 0.2)), swell = Swell(1.2, 0.1) { u -> exp(-4.0 * u) })
        says(p, "purr", "snor") -> Scene("a purr: a low flutter that breathes in and out", 2.8,
            swell = Swell(2.8, 0.15, 180) { u -> (0.35 + 0.3 * sin(PI * 4 * u - PI / 2)) * (0.6 + 0.4 * sin(2 * PI * 22 * 2.8 * u)) })
        says(p, "engine", "motor$", "tractor", "car$", "truck", "helicopter") -> Scene("an engine: an even, heavy chug", 2.4,
            swell = Swell(2.4, 0.2, 180) { u -> 0.6 + 0.35 * sin(2 * PI * 14 * 2.4 * u) })
        says(p, "ocean", "wave", "tide$", "sea$", "surf") -> Scene("waves: a slow swell that breaks and draws back", 4.0,
            swell = Swell(4.0, 0.35, 80) { u -> val w = (u * 2) % 1.0; (if (w < 0.6) (w / 0.6).pow(2) else exp(-(w - 0.6) * 6)) * 0.85 })
        says(p, "wind$", "windy", "gust", "breeze", "storm") -> Scene("wind: gusts that lift and drop", 3.0,
            swell = Swell(3.0, 0.3, 80) { u -> 0.4 + 0.25 * sin(2 * PI * 1.3 * u) + 0.2 * sin(2 * PI * 3.1 * u + 1) })
        says(p, "clock", "metronome", "tick tock", "tick-tock", "ticking") -> Scene("a clock: even ticks, tick and tock", 2.0 * stretch,
            hits = List(4 * stretch) { Hit(it * 0.5, 0.6, if (it % 2 == 0) 0.95 else 0.7) })
        says(p, "typing", "typewriter", "keyboard", "keystroke") -> Scene("typing: quick, uneven key clicks", 2.0,
            hits = uneven(random, 2.0, 0.14, 0.5, 0.75, 0.85))
        says(p, "footstep", "walk", "march", "steps", "stomp") -> Scene("footsteps: dull, regular thuds", 2.2 * stretch,
            hits = List(4 * stretch) { Hit(it * 0.55, if (it % 2 == 0) 0.85 else 0.7, 0.15) })
        says(p, "gallop", "horse", "hooves") -> Scene("a gallop: three beats and a breath", 2.0 * stretch,
            hits = List(4 * stretch) { b -> listOf(Hit(b * 0.5, 0.6, 0.4), Hit(b * 0.5 + 0.11, 0.7, 0.35), Hit(b * 0.5 + 0.24, 0.95, 0.25)) }.flatten())
        says(p, "train", "railway", "tracks") -> Scene("a train: wheels over rail joints, in pairs", 2.4 * stretch,
            hits = List(4 * stretch) { b -> listOf(Hit(b * 0.6, 0.9, 0.3), Hit(b * 0.6 + 0.13, 0.7, 0.35)) }.flatten())
        says(p, "drum") -> Scene("a drum roll that lands on one hit", 1.6,
            hits = List(20) { Hit(it * 0.07, 0.3 + 0.02 * it, 0.5) } + Hit(1.5, 1.0, 0.25))
        says(p, "zip$", "zipp", "ratchet", "unzip") -> Scene("a zip: close teeth, one after another", 0.8,
            hits = List(26) { Hit(it * 0.03, 0.35 + 0.012 * it, 0.8) })
        says(p, "electric", "spark$", "sparkl", "zap", "lightning", "static") -> Scene("electric crackle: sharp and irregular", 0.9,
            hits = scatter(random, 0.9, 32.0, 0.3, 1.0, 0.95))
        says(p, "fire$", "crackl", "campfire", "popcorn", "bubble", "fizz", "popping") -> Scene("small pops at random", 2.2,
            hits = scatter(random, 2.2, 9.0, 0.25, 0.9, 0.7))
        says(p, "camera", "shutter") -> Scene("a shutter: open and shut", 0.2,
            hits = listOf(Hit(0.0, 0.6, 0.9), Hit(0.09, 0.85, 0.7)))
        says(p, "drip", "droplet", "water drop") -> Scene("drops falling one by one", 2.4 * stretch,
            hits = List(4 * stretch) { listOf(Hit(it * 0.6, 0.6, 0.6), Hit(it * 0.6 + 0.07, 0.22, 0.8)) }.flatten())
        says(p, "bouncing", "ball$", "marble", "coin$", "ping pong", "ping-pong") -> Scene("something bouncing to rest: closer and softer each time", 1.9,
            hits = buildList { var t = 0.0; var gap = 0.42; var v = 1.0; while (gap > 0.035) { add(Hit(t, v, 0.45)); t += gap; gap *= 0.72; v *= 0.8 } })
        says(p, "phone ring", "ringing", "ringtone", "phone call") -> Scene("a call: two long buzzes and a pause", 1.8,
            swell = Swell(1.8, 0.5, 90) { u -> val s = u * 1.8; if (s < 0.6 || (s > 0.9 && s < 1.5)) 0.9 else 0.0 })
        says(p, "switch", "lever", "latch", "bolt$", "lock$", "knob") && !says(p, "switch on", "switch off", "unlock") ->
            Scene("a switch: the take-up, then the clunk", 0.3,
                hits = listOf(Hit(0.0, 0.25, 0.8), Hit(0.11, 0.8, 0.3), Hit(0.15, 0.35, 0.55)))
        says(p, "heartbeat", "heart$", "pulse$") -> Scene("a heartbeat: lub-dub, lub-dub", 0.85 * 3 * stretch,
            hits = List(3 * stretch) { listOf(Hit(it * 0.85, 0.9, 0.3), Hit(it * 0.85 + 0.17, 0.65, 0.2)) }.flatten())
        else -> null
    }

    /** Random arrivals: gaps follow an exponential, as real drops and sparks do, but never blur together. */
    private fun scatter(r: Random, seconds: Double, perSecond: Double, soft: Double, hard: Double, sharp: Double): List<Hit> = buildList {
        var t = 0.0
        while (t < seconds) {
            val v = r.nextDouble()
            add(Hit(t, soft + (hard - soft) * v * v, sharp + 0.2 * (r.nextDouble() - 0.5)))
            t += (-ln(1.0 - r.nextDouble()) / perSecond).coerceIn(0.025, 6.0 / perSecond)
        }
    }

    private fun uneven(r: Random, seconds: Double, gap: Double, soft: Double, hard: Double, sharp: Double): List<Hit> = buildList {
        var t = 0.0
        while (t < seconds) {
            add(Hit(t, soft + (hard - soft) * r.nextDouble(), sharp))
            t += gap * (0.6 + 0.9 * r.nextDouble()) + if (r.nextDouble() < 0.12) 0.2 else 0.0
        }
    }

    /**
     * True when a word in [text] starts with one of [starts], so "tap" is not found in "wiretap". A
     * trailing `$` asks for the whole word or its plural: "car$" finds "cars" but not "careful".
     */
    fun says(text: String, vararg starts: String): Boolean = starts.any { start ->
        val whole = start.endsWith('$')
        val word = start.removeSuffix("$")
        generateSequence(text.indexOf(word)) { text.indexOf(word, it + 1) }.takeWhile { it >= 0 }.any { i ->
            val end = i + word.length
            fun boundary(at: Int) = at >= text.length || !text[at].isLetterOrDigit()
            (i == 0 || !text[i - 1].isLetterOrDigit()) &&
                (!whole || boundary(end) || (text[end] == 's' && boundary(end + 1)))
        }
    }

    private fun round(v: Double) = (v * 1000).roundToInt() / 1000.0
}

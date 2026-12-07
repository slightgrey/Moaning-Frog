package com.moaningfrog.audio

import org.junit.Test
import java.io.File

/** Which talking-pitch statistic, taken from one talk take as "calibration", works best? */
class TalkPitchAnalysis {
    private val t = VoiceController.thresholdForSensitivity(0.61f)

    private fun pc(l: List<Float>, q: Float) = if (l.isEmpty()) 0f else l.sorted()[((l.size - 1) * q).toInt()]

    /** Readings folded into one octave around their median (the detector slips an octave). */
    private fun fold(p: List<Float>): List<Float> {
        val med = pc(p, 0.5f)
        return p.map { if (it > med * 1.6f) it / 2 else if (it < med / 1.6f) it * 2 else it }
    }

    private fun onsetPitches(cs: List<VoiceLabReplay.Chunk>): List<Float> {
        val vc = VoiceController(t).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS; moanOnly = true }
        val out = ArrayList<Float>()
        var seen = 0
        for (c in cs) {
            vc.update(c.level, 1000L + c.ms, voiced = c.voiced, rawLevel = c.raw, pitchHz = c.pitchHz)
            if (vc.onsetCount != seen) { seen = vc.onsetCount; if (vc.lastOnsetPitchHz > 0) out += vc.lastOnsetPitchHz }
        }
        return out
    }

    @Test
    fun run() {
        val sources = VoiceLabReplay.takes("talk") + VoiceLabReplay.takes("words")
        if (sources.isEmpty()) return
        val all = VoiceLabReplay.allTakes().associateWith { VoiceLabReplay.chunks(it) }
        val stats = linkedMapOf<String, (List<VoiceLabReplay.Chunk>) -> Float>(
            "p50" to { cs -> pc(cs.filter { it.voiced && it.level >= 0.25f }.map { it.pitchHz }, 0.5f) },
            "fold p50" to { cs -> pc(fold(cs.filter { it.voiced && it.level >= 0.25f }.map { it.pitchHz }), 0.5f) },
            "fold p75" to { cs -> pc(fold(cs.filter { it.voiced && it.level >= 0.25f }.map { it.pitchHz }), 0.75f) },
            "onset p50" to { cs -> pc(fold(onsetPitches(cs)), 0.5f) },
            "onset p75" to { cs -> pc(fold(onsetPitches(cs)), 0.75f) },
            "6s onset p75" to { cs -> pc(fold(onsetPitches(cs.take(300))), 0.75f) },
            "6s fold p75" to { cs -> pc(fold(cs.take(300).filter { it.voiced && it.level >= 0.25f }.map { it.pitchHz }), 0.75f) },
            "6s 2nd half onset p75" to { cs -> pc(fold(onsetPitches(cs.drop(cs.size - 300))), 0.75f) },
        )
        val out = StringBuilder("stat       margin   (ref Hz per source take)        moans  talk words laugh  (summed over sources; non-moans exclude the source take)\n")
        for ((name, stat) in stats) for (margin in listOf(0f, 1f, 2f)) {
            var moans = 0; var talk = 0; var words = 0; var laugh = 0
            val refs = ArrayList<Float>()
            for (src in sources) {
                val ref = stat(all[src]!!)
                refs += ref
                for ((f, cs) in all) {
                    if (f == src) continue
                    val vc = VoiceController(t).apply {
                        voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS; moanOnly = true
                        talkPitchHz = ref; pitchMarginSt = margin
                    }
                    val n = cs.count { c -> vc.update(c.level, 1000L + c.ms, voiced = c.voiced, rawLevel = c.raw, pitchHz = c.pitchHz).kick != null }
                    when (VoiceLabReplay.kindOf(f)) {
                        "ah", "ahah", "hum" -> moans += n
                        "talk" -> talk += n
                        "words" -> words += n
                        "laugh" -> laugh += n
                    }
                }
            }
            out.append("%-10s %4.1f   %-30s  %5d  %4d %5d %5d\n".format(name, margin, refs.joinToString(" ") { "%.0f".format(it) }, moans, talk, words, laugh))
        }
        out.append("\n(no gate, for reference: moans x${sources.size} = see voicelab-moan.txt)\n")
        File("build/talk-pitch.txt").writeText(out.toString())
    }
}

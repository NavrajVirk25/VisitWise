package ca.kpu.visitwise.visits

/**
 * Who is talking during a recorded visit. The patient picks this on the record screen, and each
 * piece of recognised speech is added to the transcript under that speaker.
 *
 * @property label The name written at the start of the speaker's lines, for example
 * "Doctor: Take one tablet every morning." It is part of the saved transcript's format (the AI
 * summary reads it later), not on-screen text, so it lives here and not in strings.xml.
 */
enum class Speaker(val label: String) {
    DOCTOR("Doctor"),
    PATIENT("Patient"),
}

/**
 * Adds [heard] to the end of [transcript] under [speaker], and returns the new transcript.
 *
 * If the last line already belongs to [speaker], the words continue that line; otherwise a new
 * line starts with the speaker's label, for example "Patient: Is that serious?". The recogniser
 * splits speech at every short pause, so this is what keeps one person's sentences together.
 *
 * Only text is ever added, never removed or changed, so anything the patient typed or pasted
 * stays exactly as it was. Blank [heard] text leaves the transcript unchanged.
 */
fun appendToTranscript(transcript: String, speaker: Speaker, heard: String): String {
    val words = heard.trim()
    if (words.isEmpty()) return transcript
    if (transcript.isBlank()) return transcript + newLine(speaker, words)

    val lastLine = transcript.substringAfterLast('\n')
    return if (lastLine.startsWith(speaker.linePrefix)) {
        val separator = if (transcript.last().isWhitespace()) "" else " "
        transcript + separator + words
    } else {
        val separator = if (transcript.endsWith('\n')) "" else "\n"
        transcript + separator + newLine(speaker, words)
    }
}

/** What starts each of the speaker's lines, for example "Doctor: ". */
private val Speaker.linePrefix: String get() = "$label: "

/** A new transcript line for [speaker], with its first letter in capitals, as in a sentence. */
private fun newLine(speaker: Speaker, words: String): String =
    speaker.linePrefix + words.replaceFirstChar { it.titlecase() }

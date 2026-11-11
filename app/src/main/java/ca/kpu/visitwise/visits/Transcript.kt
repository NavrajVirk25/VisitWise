package ca.kpu.visitwise.visits

/**
 * Adds [heard] to the end of [transcript] on a line of its own, and returns the new transcript.
 *
 * Speech is cut into pieces at pauses, and a pause is often where the other person starts
 * talking, so a new line for each piece keeps the turns of the conversation apart. Nobody is
 * named: the AI summary works out from what was said who is the doctor and who is the patient.
 * The first letter is made a capital, as at the start of a sentence.
 *
 * Only text is ever added, never removed or changed, so anything the patient typed or pasted
 * stays exactly as it was. Blank [heard] text leaves the transcript unchanged.
 */
fun appendToTranscript(transcript: String, heard: String): String {
    val words = heard.trim()
    if (words.isEmpty()) return transcript
    val line = words.replaceFirstChar { it.titlecase() }
    if (transcript.isBlank()) return transcript + line
    val separator = if (transcript.endsWith('\n')) "" else "\n"
    return transcript + separator + line
}

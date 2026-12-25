package app.amend.messenger.data

/**
 * Free emotional-support and crisis lines, by ISO country code (the country of the weather
 * location, see EcoWeather.country). Only national lines that are free or low cost and long
 * established are listed; numbers were checked against the services' own pages or Find A
 * Helpline in December 2026. Everywhere else, and as a second option everywhere, amend points
 * to Find A Helpline (run by ThroughLine), which keeps a checked list for every country.
 * The country's emergency number always comes first (see EmergencyNumbers).
 */
data class Helpline(
    val name: String,
    /** Who answers, in one line (English, translated in the app like other text). */
    val about: String,
    /** What the dialer is opened with. */
    val dial: String,
    /** How the number is written in that country. */
    val shown: String,
    /** Hours, in English (translated in the app like other text). */
    val hours: String,
    /** Can also be reached by text message. */
    val text: Boolean = false,
)

object Helplines {
    private val byCountry: Map<String, List<Helpline>> = mapOf(
        "BD" to listOf(Helpline("Kaan Pete Roi", "Trained volunteers listen, in confidence.", "09612119911", "09612-119911", "Every day, 3 PM – 3 AM")),
        "IN" to listOf(Helpline("Tele MANAS", "The government's mental health line.", "14416", "14416", "24 hours, free")),
        // a mobile number: the counselling is free, the call itself may not be
        "PK" to listOf(Helpline("Umang", "Mental health helpline with psychologists and trained listeners.", "+923117786264", "0311 7786264", "24 hours")),
        "FI" to listOf(Helpline("MIELI Kriisipuhelin", "Crisis workers and trained volunteers answer, in Finnish.", "+358925250111", "09 2525 0111", "24 hours")),
        "US" to listOf(Helpline("988 Suicide & Crisis Lifeline", "Crisis support from trained counsellors.", "988", "988", "24 hours, free", text = true)),
        "CA" to listOf(Helpline("9-8-8 Suicide Crisis Helpline", "Crisis support from trained counsellors.", "988", "988", "24 hours, free", text = true)),
        "GB" to listOf(Helpline("Samaritans", "Trained volunteers listen, in confidence.", "116123", "116 123", "24 hours, free")),
        "IE" to listOf(Helpline("Samaritans", "Trained volunteers listen, in confidence.", "116123", "116 123", "24 hours, free")),
        "AU" to listOf(Helpline("Lifeline", "Crisis support by phone.", "131114", "13 11 14", "24 hours")),
        "NZ" to listOf(Helpline("1737, Need to talk?", "Crisis support from trained counsellors.", "1737", "1737", "24 hours, free", text = true)),
        "DE" to listOf(Helpline("TelefonSeelsorge", "Trained volunteers listen, in confidence.", "08001110111", "0800 111 0 111", "24 hours, free")),
        "FR" to listOf(Helpline("3114 (prévention du suicide)", "National line for thoughts of suicide, also for people close to you.", "3114", "3114", "24 hours, free")),
        "ES" to listOf(Helpline("024 (Línea de atención a la conducta suicida)", "National line for thoughts of suicide, also for people close to you.", "024", "024", "24 hours, free")),
        "BR" to listOf(Helpline("CVV – Centro de Valorização da Vida", "Trained volunteers listen, in confidence.", "188", "188", "24 hours, free")),
    )

    fun forCountry(iso: String?): List<Helpline> = iso?.uppercase()?.let { byCountry[it] }.orEmpty()

    /** Find A Helpline's page for the country (or its world list). */
    fun directoryUrl(iso: String?): String {
        val code = iso?.lowercase()?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }
        return if (code != null) "https://findahelpline.com/countries/$code" else "https://findahelpline.com"
    }

    /** The country's name in the phone's language, for "Support in Finland". */
    fun countryName(iso: String?): String? {
        val code = iso?.uppercase()?.takeIf { it.length == 2 } ?: return null
        return java.util.Locale("", code).displayCountry.takeIf { it.isNotBlank() && it != code }
    }
}

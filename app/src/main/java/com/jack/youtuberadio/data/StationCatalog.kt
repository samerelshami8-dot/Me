package com.jack.youtuberadio.data

object StationCatalog {

    private fun url(id: String, name: String, subtitle: String, url: String, cat: StationCategory) =
        RadioStation(
            id = id,
            name = name,
            subtitle = subtitle,
            youtubeUrl = url,
            thumbnailUrl = youtubeThumb(url),
            category = cat,
        )

    private fun q(id: String, name: String, subtitle: String, query: String, cat: StationCategory) =
        RadioStation(id = id, name = name, subtitle = subtitle, searchQuery = query, category = cat)

    val stations: List<RadioStation> = listOf(
        // Lofi & Chill
        url("lofi_girl", "Lofi Girl", "lofi hip hop • beats to relax/study", "https://www.youtube.com/watch?v=jfKfPfyJRdk", StationCategory.LOFI),
        url("lofi_synthwave", "Lofi Girl Synthwave", "synthwave • beats to chill/game", "https://www.youtube.com/watch?v=4xDzrJKXOOY", StationCategory.LOFI),
        url("chillhop", "Chillhop Radio", "jazzy & lofi hip hop beats", "https://www.youtube.com/watch?v=5yx6BWlEVcY", StationCategory.LOFI),
        q("lofi_sleep", "Lofi Sleep Radio", "sleepy lofi beats", "lofi girl sleep radio live", StationCategory.LOFI),
        q("lofi_asian", "Asian Lofi Radio", "chill asian lofi", "asian lofi radio live", StationCategory.LOFI),
        q("chill_coffee", "Coffee Shop Chill", "chill cafe music", "coffee shop chill music live", StationCategory.LOFI),

        // Jazz
        url("cafe_jazz", "Cafe Jazz Radio", "relaxing cafe jazz", "https://www.youtube.com/watch?v=Dx5qFachd3A", StationCategory.JAZZ),
        q("smooth_jazz", "Smooth Jazz 24/7", "smooth jazz", "smooth jazz radio 24/7 live", StationCategory.JAZZ),
        q("bossa_nova", "Bossa Nova Cafe", "bossa nova", "bossa nova cafe music live", StationCategory.JAZZ),
        q("jazz_piano", "Jazz Piano Bar", "late night jazz piano", "jazz piano radio live 24/7", StationCategory.JAZZ),

        // Classical & Piano
        q("classical_radio", "Classical Radio", "Mozart • Bach • Beethoven", "classical music radio live 24/7", StationCategory.CLASSICAL),
        q("piano_relax", "Relaxing Piano", "calm piano", "relaxing piano music live 24/7", StationCategory.CLASSICAL),
        q("film_scores", "Epic Film Scores", "cinematic orchestral", "epic cinematic music radio live", StationCategory.CLASSICAL),

        // Persian
        q("persian_music", "Persian Music Radio", "موسیقی ایرانی ۲۴ ساعته", "persian music radio live 24/7", StationCategory.PERSIAN),
        q("persian_pop", "Persian Pop", "پاپ ایرانی", "iranian pop music live", StationCategory.PERSIAN),
        q("persian_traditional", "Persian Traditional", "موسیقی سنتی", "persian traditional music live", StationCategory.PERSIAN),
        q("persian_lofi", "Persian Lofi", "لوفای فارسی", "persian lofi live", StationCategory.PERSIAN),

        // News
        q("iran_international", "Iran International", "اخبار فارسی زنده", "iran international live", StationCategory.NEWS),
        q("bbc_persian", "BBC Persian", "بی‌بی‌سی فارسی", "bbc persian live", StationCategory.NEWS),
        q("al_jazeera", "Al Jazeera English", "world news", "al jazeera english live", StationCategory.NEWS),
        q("dw_news", "DW News", "world news", "dw news live", StationCategory.NEWS),
        q("france24", "France 24 English", "world news", "france 24 english live", StationCategory.NEWS),
        q("sky_news", "Sky News", "UK & world news", "sky news live", StationCategory.NEWS),

        // Electronic
        q("deep_house", "Deep House Radio", "deep & melodic house", "deep house radio live 24/7", StationCategory.ELECTRONIC),
        q("synthwave_radio", "Synthwave Radio", "retro 80s synth", "synthwave radio live 24/7", StationCategory.ELECTRONIC),
        q("edm_radio", "EDM Radio", "dance & EDM", "edm radio live 24/7", StationCategory.ELECTRONIC),
        q("phonk_radio", "Phonk Radio", "phonk", "phonk radio live 24/7", StationCategory.ELECTRONIC),

        // Sleep & Ambient
        q("ambient_space", "Space Ambient", "deep space ambient", "space ambient music live", StationCategory.SLEEP),
        q("rain_sounds", "Rain Sounds", "rain for sleep", "rain sounds live 24/7", StationCategory.SLEEP),
        q("sleep_music", "Deep Sleep Music", "calm music for sleep", "deep sleep music live 24/7", StationCategory.SLEEP),
        q("meditation", "Meditation Radio", "meditation & yoga", "meditation music live 24/7", StationCategory.SLEEP),

        // Rock & Hip-hop
        q("rock_radio", "Rock Radio", "classic & modern rock", "rock music radio live 24/7", StationCategory.ROCK),
        q("hiphop_radio", "Hip-Hop Radio", "hip hop & rap", "hip hop radio live 24/7", StationCategory.ROCK),
        q("metal_radio", "Metal Radio", "heavy metal", "metal radio live 24/7", StationCategory.ROCK),

        // World
        q("arabic_music", "Arabic Music", "Arabic hits", "arabic music radio live", StationCategory.WORLD),
        q("turkish_music", "Turkish Music", "Türkçe pop", "turkish music radio live", StationCategory.WORLD),
        q("kpop_radio", "K-Pop Radio", "K-pop hits", "kpop radio live 24/7", StationCategory.WORLD),
        q("latin_radio", "Latin Radio", "reggaeton & latin pop", "latin music radio live 24/7", StationCategory.WORLD),
    )
}

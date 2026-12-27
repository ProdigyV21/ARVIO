package com.arflix.tv.data.news

/**
 * Picks the topics of a story from what its feed already says about it: the `<category>` labels and the
 * section names in its URL path. Used for providers without a dedicated feed for a topic. Matching is on
 * whole words / path segments in the languages of the presets, so "sport" never matches "transport".
 */
object NewsTopicClassifier {
    /** Section names and labels for film and television, and words that say it in a headline. */
    private val filmWords = setOf(
        "film", "films", "filmfestival", "filmreviews", "movie", "movies", "cinema", "cinemas", "cine", "cinéma", "kino",
        "kinofilm", "bioscoop", "bioscopen", "netflix", "hbo", "disney+", "videoland", "streaming", "blockbuster",
        "box-office", "boxoffice", "oscar", "oscars", "sitcom", "trailer", "sequel", "prequel", "remake", "tv-serie",
        "tv-series", "tv-show", "tv-reviews", "film-reviews", "movie-reviews", "televisieserie", "miniserie", "miniseries",
        "miniserien", "fernsehserie", "hollywood", "película", "películas", "peliculas", "filme", "filmes", "filmen",
        "speelfilm", "spielfilm", "regisseur", "filmmaker", "film-maker", "showrunner", "pixar", "marvel",
    )

    /** Only as a section or label: in a headline these words are as often about something else. */
    private val filmSections = filmWords + setOf("tv", "series", "serie", "serien", "séries", "television", "televisie", "fernsehen", "tv-and-radio")

    private val keywords: Map<NewsTopic, Set<String>> = mapOf(
        NewsTopic.FILM to filmSections,
        NewsTopic.WORLD to setOf(
            "world", "world-news", "worldnews", "international", "internacional", "internacionales", "foreign",
            "buitenland", "ausland", "welt", "monde", "mundo", "mondo", "esteri", "utrikes", "utenriks", "udland",
            "ulkomaat", "swiat", "zahranici", "kulfold", "dunya", "global", "europe", "asia", "africa",
            "americas", "middle-east", "middleeast", "us-news", "world-us-canada",
        ),
        NewsTopic.NATIONAL to setOf(
            "national", "nation", "binnenland", "inland", "inlandnews", "domestic", "uk-news", "uk", "us",
            "cronaca", "inrikes", "innenriks", "indland", "kotimaa", "kraj",
            "domaci", "belfold", "local", "regional", "metro",
        ),
        NewsTopic.POLITICS to setOf(
            "politics", "political", "politiek", "politik", "politique", "politica", "politika", "polityka",
            "election", "elections", "verkiezingen", "wahlen", "elecciones", "elezioni", "government",
            "congress", "parliament", "white-house", "whitehouse",
        ),
        NewsTopic.BUSINESS to setOf(
            "business", "economy", "economics", "economie", "economia", "economía", "wirtschaft", "finance",
            "finances", "finanzen", "financial", "markets", "market", "money", "moneywatch", "geld", "beurs",
            "borsa", "bolsa", "bourse", "ekonomi", "talous", "naringsliv", "naeringsliv", "erhverv",
            "gospodarka", "ekonomika", "gazdasag", "companies", "industry",
        ),
        NewsTopic.TECH to setOf(
            "tech", "technology", "technologie", "tecnologia", "tecnología", "tecnologie", "techniek",
            "netzwelt", "digital", "pixels", "internet", "gadgets", "ai", "artificial-intelligence",
            "cybersecurity", "teknik", "teknologi", "tekniikka", "technologie", "sci-tech", "scitech",
            "computing", "apps", "software", "innovation",
        ),
        NewsTopic.SCIENCE to setOf(
            "science", "sciences", "wetenschap", "wissenschaft", "wissen", "ciencia", "ciência", "ciencias",
            "scienza", "scienze", "vetenskap", "vitenskap", "videnskab", "tiede", "nauka", "veda", "tudomany",
            "bilim", "space", "astronomy", "research", "ruimtevaart", "raumfahrt", "espace", "espacio",
        ),
        NewsTopic.HEALTH to setOf(
            "health", "gezondheid", "gesundheit", "sante", "santé", "salud", "saude", "saúde", "salute",
            "halsa", "helse", "sundhed", "terveys", "zdrowie", "zdravi", "egeszseg", "saglik", "medicine",
            "medical", "wellness", "coronavirus", "covid",
        ),
        NewsTopic.CLIMATE to setOf(
            "climate", "climate-change", "climate-crisis", "environment", "klimaat", "klima", "climat",
            "clima", "umwelt", "milieu", "planete", "planète", "medio-ambiente", "ambiente", "green", "weather", "weer", "wetter", "meteo",
        ),
        NewsTopic.SPORTS to setOf(
            "sport", "sports", "sporten", "deportes", "deporte", "esporte", "esportes", "desporto", "spor",
            "urheilu", "football", "soccer", "voetbal", "fussball", "fußball", "futbol", "fútbol", "calcio",
            "futebol", "nfl", "nba", "mlb", "nhl", "cricket", "tennis", "golf", "rugby", "formula1",
            "formule-1", "formel-1", "f1", "cycling", "wielrennen", "olympics", "boxing", "mma",
        ),
        NewsTopic.ENTERTAINMENT to setOf(
            "entertainment", "culture", "cultuur", "kultur", "cultura", "arts", "kunst", "film",
            "films", "movies", "movie", "cinema", "cine", "kino", "tv", "television", "televisie",
            "fernsehen", "music", "muziek", "musik", "musique", "musica", "música", "celebrity",
            "celebrities", "showbiz", "books", "boeken", "buecher", "livres", "libros",
            "lifestyle", "spettacoli", "spectacles", "nojeliv", "underholdning", "viihde", "pop-arte",
        ),
        NewsTopic.GAMING to setOf(
            "gaming", "games", "videogames", "video-games", "videogiochi", "videojuegos", "jeux-video",
            "spiele", "esports", "e-sports", "playstation", "xbox", "nintendo",
        ),
    )

    /** Category labels are often several words ("Science & Environment"): every word counts. */
    private val splitter = Regex("[^\\p{L}\\p{N}-]+")

    fun topicsOf(article: NewsArticle): Set<NewsTopic> {
        val words = HashSet<String>()
        article.categories.forEach { label ->
            val lower = label.lowercase()
            words += lower.trim()
            lower.split(splitter).filterTo(words) { it.isNotBlank() }
        }
        pathSegments(article.link).forEach { words += it }
        if (words.isEmpty()) return emptySet()
        return keywords.filterValues { set -> set.any { it in words } }.keys
    }

    fun matches(article: NewsArticle, topic: NewsTopic): Boolean =
        topic in topicsOf(article) || topic == NewsTopic.FILM && mentionsFilm(article)

    /** For a section feed that covers more than [topic]: the headline and summary count as well. */
    fun isAbout(article: NewsArticle, topic: NewsTopic): Boolean =
        matches(article, topic) || topic == NewsTopic.CLIMATE && words(article).any { it in climateWords }

    private val climateWords = setOf(
        "climate", "emissions", "carbon", "warming", "fossil", "net-zero", "greenhouse", "renewable", "renewables", "biodiversity", "pollution", "polluted",
        "flood", "floods", "flooding", "drought", "droughts", "heatwave", "heatwaves", "wildfire", "wildfires", "storm", "storms", "glacier", "glaciers",
        "wildlife", "conservation", "extinction", "endangered", "species", "rainforest", "deforestation", "sewage", "recycling", "environmental",
    )

    /** A culture section files films under "culture"; there the headline and summary tell. */
    private fun mentionsFilm(article: NewsArticle): Boolean =
        words(article).any { it in filmWords }

    private fun words(article: NewsArticle): List<String> = (article.title + " " + article.summary).lowercase().split(textSplitter)

    private val textSplitter = Regex("[^\\p{L}\\p{N}+-]+")

    /** The section part of a story URL: segments before the last one (the slug), ignoring ids and dates. */
    private fun pathSegments(link: String): List<String> {
        val path = runCatching { java.net.URI(link).path }.getOrNull() ?: return emptyList()
        val segments = path.split('/').filter { it.isNotBlank() }
        return segments.dropLast(1).map { it.lowercase() }.filter { s -> s.length in 2..30 && s.any { it.isLetter() } }
    }
}

package com.arflix.tv.data.news

import com.arflix.tv.data.news.NewsTopic.BUSINESS
import com.arflix.tv.data.news.NewsTopic.CLIMATE
import com.arflix.tv.data.news.NewsTopic.ENTERTAINMENT
import com.arflix.tv.data.news.NewsTopic.FILM
import com.arflix.tv.data.news.NewsTopic.GAMING
import com.arflix.tv.data.news.NewsTopic.HEALTH
import com.arflix.tv.data.news.NewsTopic.NATIONAL
import com.arflix.tv.data.news.NewsTopic.POLITICS
import com.arflix.tv.data.news.NewsTopic.SCIENCE
import com.arflix.tv.data.news.NewsTopic.SPORTS
import com.arflix.tv.data.news.NewsTopic.TECH
import com.arflix.tv.data.news.NewsTopic.WORLD

private fun feed(url: String, vararg more: String) = NewsTopicSource(feedUrl = url, moreFeedUrls = more.toList())
private fun sections(vararg names: String) = NewsTopicSource(pathSections = names.toList())

/** A provider whose every story is about [topics] (a sports or tech site): its main feed serves each. */
private fun dedicated(url: String, vararg topics: NewsTopic) = topics.associateWith { feed(url) }

private fun p(
    id: String, name: String, country: String, language: String, url: String,
    topics: Map<NewsTopic, NewsTopicSource> = emptyMap(), classifies: Boolean = true,
) = NewsProvider(id = id, name = name, url = url, language = language, topics = topics, country = country, classifies = classifies)

/**
 * Every preset is a public RSS/RDF/Atom feed the publisher offers for reading, checked to answer with
 * current stories. Ids are stored in profiles: never reuse or rename one.
 */
object NewsProviders {
    const val INTERNATIONAL = "INT"

    val presets: List<NewsProvider> = listOf(
        // ---- International ----
        p("bbc", "BBC News", "GB", "en", "https://feeds.bbci.co.uk/news/rss.xml", mapOf(
            WORLD to feed("https://feeds.bbci.co.uk/news/world/rss.xml"),
            NATIONAL to feed("https://feeds.bbci.co.uk/news/uk/rss.xml"),
            POLITICS to feed("https://feeds.bbci.co.uk/news/politics/rss.xml"),
            BUSINESS to feed("https://feeds.bbci.co.uk/news/business/rss.xml"),
            TECH to feed("https://feeds.bbci.co.uk/news/technology/rss.xml"),
            SPORTS to feed("https://feeds.bbci.co.uk/sport/rss.xml"),
            HEALTH to feed("https://feeds.bbci.co.uk/news/health/rss.xml"),
            SCIENCE to feed("https://feeds.bbci.co.uk/news/science_and_environment/rss.xml"),
            // One feed for both: here only what is about the climate and nature.
            CLIMATE to feed("https://feeds.bbci.co.uk/news/science_and_environment/rss.xml").copy(narrowTo = CLIMATE),
            ENTERTAINMENT to feed("https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml"),
        )),
        p("aljazeera", "Al Jazeera English", INTERNATIONAL, "en", "https://www.aljazeera.com/xml/rss/all.xml", mapOf(
            SPORTS to sections("sports"),
            BUSINESS to sections("economy"),
            CLIMATE to sections("climate-crisis"),
        )),
        p("dw_en", "DW News", INTERNATIONAL, "en", "https://rss.dw.com/rdf/rss-en-all", mapOf(
            WORLD to feed("https://rss.dw.com/rdf/rss-en-world"),
            BUSINESS to feed("https://rss.dw.com/rdf/rss-en-bus"),
            ENTERTAINMENT to feed("https://rss.dw.com/rdf/rss-en-cul"),
        )),
        p("france24_en", "France 24", INTERNATIONAL, "en", "https://www.france24.com/en/rss", mapOf(
            BUSINESS to feed("https://www.france24.com/en/business-tech/rss"),
            SPORTS to feed("https://www.france24.com/en/sport/rss"),
            ENTERTAINMENT to feed("https://www.france24.com/en/culture/rss"),
            CLIMATE to feed("https://www.france24.com/en/environment/rss"),
        )),
        p("guardian", "The Guardian", "GB", "en", "https://www.theguardian.com/international/rss", mapOf(
            WORLD to feed("https://www.theguardian.com/world/rss"),
            NATIONAL to feed("https://www.theguardian.com/uk-news/rss"),
            POLITICS to feed("https://www.theguardian.com/politics/rss"),
            BUSINESS to feed("https://www.theguardian.com/business/rss"),
            TECH to feed("https://www.theguardian.com/technology/rss"),
            SCIENCE to feed("https://www.theguardian.com/science/rss"),
            HEALTH to feed("https://www.theguardian.com/society/health/rss"),
            CLIMATE to feed("https://www.theguardian.com/environment/rss"),
            SPORTS to feed("https://www.theguardian.com/sport/rss"),
            FILM to feed("https://www.theguardian.com/film/rss", "https://www.theguardian.com/tv-and-radio/rss"),
            ENTERTAINMENT to feed("https://www.theguardian.com/culture/rss"),
            GAMING to feed("https://www.theguardian.com/games/rss"),
        )),
        p("euronews", "Euronews", INTERNATIONAL, "en", "https://www.euronews.com/rss", mapOf(
            BUSINESS to feed("https://www.euronews.com/rss?level=vertical&name=business"),
            ENTERTAINMENT to feed("https://www.euronews.com/rss?level=vertical&name=culture"),
            HEALTH to feed("https://www.euronews.com/rss?level=vertical&name=health"),
        )),

        // ---- United States ----
        // Fox has no working business feed, and its science feed stopped updating.
        p("fox", "Fox News", "US", "en", "https://moxie.foxnews.com/google-publisher/latest.xml", mapOf(
            WORLD to feed("https://moxie.foxnews.com/google-publisher/world.xml"),
            NATIONAL to feed("https://moxie.foxnews.com/google-publisher/us.xml"),
            POLITICS to feed("https://moxie.foxnews.com/google-publisher/politics.xml"),
            TECH to feed("https://moxie.foxnews.com/google-publisher/tech.xml"),
            SPORTS to feed("https://moxie.foxnews.com/google-publisher/sports.xml"),
            HEALTH to feed("https://moxie.foxnews.com/google-publisher/health.xml"),
            ENTERTAINMENT to feed("https://moxie.foxnews.com/google-publisher/entertainment.xml"),
        )),
        p("npr", "NPR", "US", "en", "https://feeds.npr.org/1001/rss.xml", mapOf(
            WORLD to feed("https://feeds.npr.org/1004/rss.xml"),
            NATIONAL to feed("https://feeds.npr.org/1003/rss.xml"),
            POLITICS to feed("https://feeds.npr.org/1014/rss.xml"),
            BUSINESS to feed("https://feeds.npr.org/1006/rss.xml"),
            TECH to feed("https://feeds.npr.org/1019/rss.xml"),
            SPORTS to feed("https://feeds.npr.org/1055/rss.xml"),
            HEALTH to feed("https://feeds.npr.org/1128/rss.xml"),
            SCIENCE to feed("https://feeds.npr.org/1007/rss.xml"),
            CLIMATE to feed("https://feeds.npr.org/1167/rss.xml"),
            ENTERTAINMENT to feed("https://feeds.npr.org/1008/rss.xml"),
        )),
        p("nyt", "The New York Times", "US", "en", "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml", mapOf(
            FILM to feed("https://rss.nytimes.com/services/xml/rss/nyt/Movies.xml", "https://rss.nytimes.com/services/xml/rss/nyt/Television.xml"),
            WORLD to feed("https://rss.nytimes.com/services/xml/rss/nyt/World.xml"),
            NATIONAL to feed("https://rss.nytimes.com/services/xml/rss/nyt/US.xml"),
            POLITICS to feed("https://rss.nytimes.com/services/xml/rss/nyt/Politics.xml"),
            BUSINESS to feed("https://rss.nytimes.com/services/xml/rss/nyt/Business.xml"),
            TECH to feed("https://rss.nytimes.com/services/xml/rss/nyt/Technology.xml"),
            SCIENCE to feed("https://rss.nytimes.com/services/xml/rss/nyt/Science.xml"),
            HEALTH to feed("https://rss.nytimes.com/services/xml/rss/nyt/Health.xml"),
            CLIMATE to feed("https://rss.nytimes.com/services/xml/rss/nyt/Climate.xml"),
            ENTERTAINMENT to feed("https://rss.nytimes.com/services/xml/rss/nyt/Arts.xml"),
        )),
        p("abcnews", "ABC News", "US", "en", "https://abcnews.go.com/abcnews/topstories", mapOf(
            WORLD to feed("https://abcnews.go.com/abcnews/internationalheadlines"),
            NATIONAL to feed("https://abcnews.go.com/abcnews/usheadlines"),
            POLITICS to feed("https://abcnews.go.com/abcnews/politicsheadlines"),
            BUSINESS to feed("https://abcnews.go.com/abcnews/moneyheadlines"),
            TECH to feed("https://abcnews.go.com/abcnews/technologyheadlines"),
            HEALTH to feed("https://abcnews.go.com/abcnews/healthheadlines"),
            ENTERTAINMENT to feed("https://abcnews.go.com/abcnews/entertainmentheadlines"),
            SPORTS to feed("https://abcnews.go.com/abcnews/sportsheadlines"),
        )),
        p("cbsnews", "CBS News", "US", "en", "https://www.cbsnews.com/latest/rss/main", mapOf(
            WORLD to feed("https://www.cbsnews.com/latest/rss/world"),
            NATIONAL to feed("https://www.cbsnews.com/latest/rss/us"),
            POLITICS to feed("https://www.cbsnews.com/latest/rss/politics"),
            BUSINESS to feed("https://www.cbsnews.com/latest/rss/moneywatch"),
            TECH to feed("https://www.cbsnews.com/latest/rss/technology"),
            HEALTH to feed("https://www.cbsnews.com/latest/rss/health"),
            ENTERTAINMENT to feed("https://www.cbsnews.com/latest/rss/entertainment"),
        )),
        p("nbcnews", "NBC News", "US", "en", "https://feeds.nbcnews.com/nbcnews/public/news", mapOf(
            WORLD to feed("https://feeds.nbcnews.com/nbcnews/public/world"),
            POLITICS to feed("https://feeds.nbcnews.com/nbcnews/public/politics"),
            BUSINESS to feed("https://feeds.nbcnews.com/nbcnews/public/business"),
            HEALTH to feed("https://feeds.nbcnews.com/nbcnews/public/health"),
            SCIENCE to feed("https://feeds.nbcnews.com/nbcnews/public/science"),
            TECH to feed("https://feeds.nbcnews.com/nbcnews/public/tech"),
        )),
        p("politico", "Politico", "US", "en", "https://rss.politico.com/politics-news.xml", dedicated("https://rss.politico.com/politics-news.xml", POLITICS)),
        p("thehill", "The Hill", "US", "en", "https://thehill.com/feed/"),
        p("cnbc", "CNBC", "US", "en", "https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=100003114", mapOf(
            BUSINESS to feed("https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=10001147"),
            TECH to feed("https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=19854910"),
            WORLD to feed("https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=100727362"),
        )),
        p("latimes", "Los Angeles Times", "US", "en", "https://www.latimes.com/index.rss"),

        // ---- Topic specialists (international) ----
        p("skysports", "Sky Sports", "GB", "en", "https://www.skysports.com/rss/12040", dedicated("https://www.skysports.com/rss/12040", SPORTS)),
        p("theverge", "The Verge", "US", "en", "https://www.theverge.com/rss/index.xml", dedicated("https://www.theverge.com/rss/index.xml", TECH)),
        p("arstechnica", "Ars Technica", "US", "en", "https://feeds.arstechnica.com/arstechnica/index", dedicated("https://feeds.arstechnica.com/arstechnica/index", TECH)),
        p("techcrunch", "TechCrunch", "US", "en", "https://techcrunch.com/feed/", dedicated("https://techcrunch.com/feed/", TECH, BUSINESS)),
        p("wired", "Wired", "US", "en", "https://www.wired.com/feed/rss", dedicated("https://www.wired.com/feed/rss", TECH)),
        p("engadget", "Engadget", "US", "en", "https://www.engadget.com/rss.xml", dedicated("https://www.engadget.com/rss.xml", TECH)),
        p("sciencedaily", "ScienceDaily", "US", "en", "https://www.sciencedaily.com/rss/top/science.xml", mapOf(
            SCIENCE to feed("https://www.sciencedaily.com/rss/top/science.xml"),
            HEALTH to feed("https://www.sciencedaily.com/rss/top/health.xml"),
            CLIMATE to feed("https://www.sciencedaily.com/rss/earth_climate.xml"),
            TECH to feed("https://www.sciencedaily.com/rss/top/technology.xml"),
        )),
        p("newscientist", "New Scientist", "GB", "en", "https://www.newscientist.com/feed/home/", dedicated("https://www.newscientist.com/feed/home/", SCIENCE)),
        p("nasa", "NASA", "US", "en", "https://www.nasa.gov/news-release/feed/", dedicated("https://www.nasa.gov/news-release/feed/", SCIENCE)),
        p("variety", "Variety", "US", "en", "https://variety.com/feed/", dedicated("https://variety.com/feed/", FILM, ENTERTAINMENT)),
        p("hollywoodreporter", "The Hollywood Reporter", "US", "en", "https://www.hollywoodreporter.com/feed/", dedicated("https://www.hollywoodreporter.com/feed/", FILM, ENTERTAINMENT)),
        p("deadline", "Deadline", "US", "en", "https://deadline.com/feed/", dedicated("https://deadline.com/feed/", FILM, ENTERTAINMENT)),
        p("screenrant", "Screen Rant", "US", "en", "https://screenrant.com/feed/", dedicated("https://screenrant.com/feed/", FILM, ENTERTAINMENT)),
        p("collider", "Collider", "US", "en", "https://collider.com/feed/", dedicated("https://collider.com/feed/", FILM, ENTERTAINMENT)),
        p("ign", "IGN", "US", "en", "https://feeds.feedburner.com/ign/all", dedicated("https://feeds.feedburner.com/ign/all", GAMING, ENTERTAINMENT)),
        p("polygon", "Polygon", "US", "en", "https://www.polygon.com/rss/index.xml", dedicated("https://www.polygon.com/rss/index.xml", GAMING)),
        p("eurogamer", "Eurogamer", "GB", "en", "https://www.eurogamer.net/feed", dedicated("https://www.eurogamer.net/feed", GAMING)),

        // ---- United Kingdom & Ireland ----
        p("sky", "Sky News", "GB", "en", "https://feeds.skynews.com/feeds/rss/home.xml", mapOf(
            WORLD to feed("https://feeds.skynews.com/feeds/rss/world.xml"),
            NATIONAL to feed("https://feeds.skynews.com/feeds/rss/uk.xml"),
            POLITICS to feed("https://feeds.skynews.com/feeds/rss/politics.xml"),
            BUSINESS to feed("https://feeds.skynews.com/feeds/rss/business.xml"),
            TECH to feed("https://feeds.skynews.com/feeds/rss/technology.xml"),
            SPORTS to feed("https://feeds.skynews.com/feeds/rss/sports.xml"),
            ENTERTAINMENT to feed("https://feeds.skynews.com/feeds/rss/entertainment.xml"),
        )),
        p("rte", "RTÉ News", "IE", "en", "https://www.rte.ie/feeds/rss/?index=/news/", mapOf(
            WORLD to feed("https://www.rte.ie/feeds/rss/?index=/news/world/"),
            BUSINESS to feed("https://www.rte.ie/feeds/rss/?index=/news/business/"),
            SPORTS to feed("https://www.rte.ie/feeds/rss/?index=/sport/"),
            ENTERTAINMENT to feed("https://www.rte.ie/feeds/rss/?index=/entertainment/"),
        )),
        p("irishexaminer", "Irish Examiner", "IE", "en", "https://www.irishexaminer.com/feed/35-top_news.xml"),

        // ---- Canada ----
        p("cbc", "CBC News", "CA", "en", "https://www.cbc.ca/webfeed/rss/rss-topstories", mapOf(
            WORLD to feed("https://www.cbc.ca/webfeed/rss/rss-world"),
            NATIONAL to feed("https://www.cbc.ca/webfeed/rss/rss-canada"),
            POLITICS to feed("https://www.cbc.ca/webfeed/rss/rss-politics"),
            BUSINESS to feed("https://www.cbc.ca/webfeed/rss/rss-business"),
            TECH to feed("https://www.cbc.ca/webfeed/rss/rss-technology"),
            SPORTS to feed("https://www.cbc.ca/webfeed/rss/rss-sports"),
            HEALTH to feed("https://www.cbc.ca/webfeed/rss/rss-health"),
            ENTERTAINMENT to feed("https://www.cbc.ca/webfeed/rss/rss-arts"),
        )),
        p("globalnews", "Global News", "CA", "en", "https://globalnews.ca/feed/"),
        p("radiocanada", "Radio-Canada", "CA", "fr", "https://ici.radio-canada.ca/rss/4159"),

        // ---- Australia & New Zealand ----
        p("abc_au", "ABC News Australia", "AU", "en", "https://www.abc.net.au/news/feed/51120/rss.xml", mapOf(
            BUSINESS to feed("https://www.abc.net.au/news/feed/51892/rss.xml"),
            SPORTS to feed("https://www.abc.net.au/news/feed/45924/rss.xml"),
        )),
        p("guardian_au", "Guardian Australia", "AU", "en", "https://www.theguardian.com/australia-news/rss"),
        p("smh", "The Sydney Morning Herald", "AU", "en", "https://www.smh.com.au/rss/feed.xml"),
        p("rnz", "RNZ", "NZ", "en", "https://www.rnz.co.nz/rss/national.xml", mapOf(
            WORLD to feed("https://www.rnz.co.nz/rss/world.xml"),
            POLITICS to feed("https://www.rnz.co.nz/rss/political.xml"),
            BUSINESS to feed("https://www.rnz.co.nz/rss/business.xml"),
            SPORTS to feed("https://www.rnz.co.nz/rss/sport.xml"),
        )),
        p("nzherald", "NZ Herald", "NZ", "en", "https://www.nzherald.co.nz/arc/outboundfeeds/rss/curated/78/?outputType=xml"),

        // ---- Netherlands & Belgium ----
        p("nos", "NOS", "NL", "nl", "https://feeds.nos.nl/nosnieuwsalgemeen", mapOf(
            NATIONAL to feed("https://feeds.nos.nl/nosnieuwsbinnenland"),
            WORLD to feed("https://feeds.nos.nl/nosnieuwsbuitenland"),
            POLITICS to feed("https://feeds.nos.nl/nosnieuwspolitiek"),
            BUSINESS to feed("https://feeds.nos.nl/nosnieuwseconomie"),
            TECH to feed("https://feeds.nos.nl/nosnieuwstech"),
            SPORTS to feed("https://feeds.nos.nl/nossportalgemeen"),
            ENTERTAINMENT to feed("https://feeds.nos.nl/nosnieuwscultuurenmedia"),
        )),
        p("nunl", "NU.nl", "NL", "nl", "https://www.nu.nl/rss/Algemeen", mapOf(
            NATIONAL to feed("https://www.nu.nl/rss/Binnenland"),
            WORLD to feed("https://www.nu.nl/rss/Buitenland"),
            POLITICS to feed("https://www.nu.nl/rss/Politiek"),
            BUSINESS to feed("https://www.nu.nl/rss/Economie"),
            TECH to feed("https://www.nu.nl/rss/Tech"),
            SCIENCE to feed("https://www.nu.nl/rss/Wetenschap"),
            HEALTH to feed("https://www.nu.nl/rss/Gezondheid"),
            CLIMATE to feed("https://www.nu.nl/rss/Klimaat"),
            SPORTS to feed("https://www.nu.nl/rss/Sport"),
            FILM to feed("https://www.nu.nl/rss/Film", "https://www.nu.nl/rss/Media"),
            ENTERTAINMENT to feed("https://www.nu.nl/rss/Entertainment"),
            GAMING to feed("https://www.nu.nl/rss/Games"),
        )),
        p("rtlnieuws", "RTL Nieuws", "NL", "nl", "https://www.rtl.nl/rss.xml"),
        p("telegraaf", "De Telegraaf", "NL", "nl", "https://www.telegraaf.nl/rss"),
        p("ad", "AD", "NL", "nl", "https://www.ad.nl/home/rss.xml", mapOf(
            SPORTS to feed("https://www.ad.nl/sport/rss.xml"),
            BUSINESS to feed("https://www.ad.nl/geld/rss.xml"),
            TECH to feed("https://www.ad.nl/tech/rss.xml"),
            ENTERTAINMENT to feed("https://www.ad.nl/show/rss.xml"),
        )),
        p("volkskrant", "de Volkskrant", "NL", "nl", "https://www.volkskrant.nl/voorpagina/rss.xml"),
        p("tweakers", "Tweakers", "NL", "nl", "https://tweakers.net/feeds/mixed.xml", dedicated("https://tweakers.net/feeds/mixed.xml", TECH, GAMING)),
        p("vrtnws", "VRT NWS", "BE", "nl", "https://www.vrt.be/vrtnws/nl.rss.articles.xml"),
        p("hln", "HLN", "BE", "nl", "https://www.hln.be/home/rss.xml"),
        p("rtbf", "RTBF Info", "BE", "fr", "https://rss.rtbf.be/article/rss/highlight_rtbf_info.xml"),

        // ---- Germany, Austria, Switzerland ----
        p("tagesschau", "tagesschau", "DE", "de", "https://www.tagesschau.de/index~rss2.xml", mapOf(
            NATIONAL to feed("https://www.tagesschau.de/inland/index~rss2.xml"),
            WORLD to feed("https://www.tagesschau.de/ausland/index~rss2.xml"),
            BUSINESS to feed("https://www.tagesschau.de/wirtschaft/index~rss2.xml"),
            SCIENCE to feed("https://www.tagesschau.de/wissen/index~rss2.xml"),
        )),
        p("filmstarts", "Filmstarts", "DE", "de", "https://www.filmstarts.de/rss/nachrichten.xml", dedicated("https://www.filmstarts.de/rss/nachrichten.xml", FILM, ENTERTAINMENT)),
        p("spiegel", "DER SPIEGEL", "DE", "de", "https://www.spiegel.de/schlagzeilen/index.rss", mapOf(
            WORLD to feed("https://www.spiegel.de/ausland/index.rss"),
            POLITICS to feed("https://www.spiegel.de/politik/index.rss"),
            BUSINESS to feed("https://www.spiegel.de/wirtschaft/index.rss"),
            TECH to feed("https://www.spiegel.de/netzwelt/index.rss"),
            SCIENCE to feed("https://www.spiegel.de/wissenschaft/index.rss"),
            HEALTH to feed("https://www.spiegel.de/gesundheit/index.rss"),
            SPORTS to feed("https://www.spiegel.de/sport/index.rss"),
            FILM to feed("https://www.spiegel.de/kultur/kino/index.rss", "https://www.spiegel.de/kultur/tv/index.rss"),
            ENTERTAINMENT to feed("https://www.spiegel.de/kultur/index.rss"),
            GAMING to feed("https://www.spiegel.de/netzwelt/games/index.rss"),
        )),
        p("zeit", "ZEIT ONLINE", "DE", "de", "https://newsfeed.zeit.de/index"),
        p("faz", "FAZ", "DE", "de", "https://www.faz.net/rss/aktuell/"),
        p("sz", "Süddeutsche Zeitung", "DE", "de", "https://rss.sueddeutsche.de/rss/Topthemen"),
        p("ntv", "n-tv", "DE", "de", "https://www.n-tv.de/rss"),
        p("dw_de", "DW Deutsch", "DE", "de", "https://rss.dw.com/xml/rss-de-all"),
        p("heise", "heise online", "DE", "de", "https://www.heise.de/rss/heise-atom.xml", dedicated("https://www.heise.de/rss/heise-atom.xml", TECH)),
        p("kicker", "kicker", "DE", "de", "https://newsfeed.kicker.de/news/aktuell", dedicated("https://newsfeed.kicker.de/news/aktuell", SPORTS)),
        p("orf", "ORF News", "AT", "de", "https://rss.orf.at/news.xml"),
        p("derstandard", "DER STANDARD", "AT", "de", "https://www.derstandard.at/rss"),
        p("srf", "SRF News", "CH", "de", "https://www.srf.ch/news/bnf/rss/1646"),
        p("nzz", "NZZ", "CH", "de", "https://www.nzz.ch/recent.rss"),

        // ---- France ----
        p("allocine", "AlloCiné", "FR", "fr", "https://www.allocine.fr/rss/news.xml", dedicated("https://www.allocine.fr/rss/news.xml", FILM, ENTERTAINMENT)),
        p("cineserie", "CinéSérie", "FR", "fr", "https://www.cineserie.com/feed/", dedicated("https://www.cineserie.com/feed/", FILM, ENTERTAINMENT)),
        p("lemonde", "Le Monde", "FR", "fr", "https://www.lemonde.fr/rss/une.xml", mapOf(
            FILM to feed("https://www.lemonde.fr/cinema/rss_full.xml"),
            WORLD to feed("https://www.lemonde.fr/international/rss_full.xml"),
            POLITICS to feed("https://www.lemonde.fr/politique/rss_full.xml"),
            BUSINESS to feed("https://www.lemonde.fr/economie/rss_full.xml"),
            TECH to feed("https://www.lemonde.fr/pixels/rss_full.xml"),
            SCIENCE to feed("https://www.lemonde.fr/sciences/rss_full.xml"),
            HEALTH to feed("https://www.lemonde.fr/sante/rss_full.xml"),
            CLIMATE to feed("https://www.lemonde.fr/planete/rss_full.xml"),
            SPORTS to feed("https://www.lemonde.fr/sport/rss_full.xml"),
            ENTERTAINMENT to feed("https://www.lemonde.fr/culture/rss_full.xml"),
        )),
        p("franceinfo", "franceinfo", "FR", "fr", "https://www.francetvinfo.fr/titres.rss", mapOf(
            WORLD to feed("https://www.francetvinfo.fr/monde.rss"),
            POLITICS to feed("https://www.francetvinfo.fr/politique.rss"),
            BUSINESS to feed("https://www.francetvinfo.fr/economie.rss"),
            SPORTS to feed("https://www.francetvinfo.fr/sports.rss"),
            ENTERTAINMENT to feed("https://www.francetvinfo.fr/culture.rss"),
        )),
        p("lefigaro", "Le Figaro", "FR", "fr", "https://www.lefigaro.fr/rss/figaro_actualites.xml", mapOf(
            WORLD to feed("https://www.lefigaro.fr/rss/figaro_international.xml"),
            POLITICS to feed("https://www.lefigaro.fr/rss/figaro_politique.xml"),
            BUSINESS to feed("https://www.lefigaro.fr/rss/figaro_economie.xml"),
            SPORTS to feed("https://www.lefigaro.fr/rss/figaro_sport.xml"),
            ENTERTAINMENT to feed("https://www.lefigaro.fr/rss/figaro_culture.xml"),
        )),
        p("france24_fr", "France 24 (FR)", "FR", "fr", "https://www.france24.com/fr/rss"),
        p("liberation", "Libération", "FR", "fr", "https://www.liberation.fr/arc/outboundfeeds/rss-all/?outputType=xml"),
        p("20minutes", "20 Minutes", "FR", "fr", "https://www.20minutes.fr/feeds/rss-une.xml"),
        p("lequipe", "L'Équipe", "FR", "fr", "https://dwh.lequipe.fr/api/edito/rss?path=/", dedicated("https://dwh.lequipe.fr/api/edito/rss?path=/", SPORTS)),

        // ---- Spain & Portugal ----
        p("sensacine", "SensaCine", "ES", "es", "https://www.sensacine.com/rss/noticias.xml", dedicated("https://www.sensacine.com/rss/noticias.xml", FILM, ENTERTAINMENT)),
        p("elpais", "EL PAÍS", "ES", "es", "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/portada", mapOf(
            WORLD to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/internacional/portada"),
            NATIONAL to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/espana/portada"),
            BUSINESS to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/economia/portada"),
            TECH to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/tecnologia/portada"),
            SCIENCE to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/ciencia/portada"),
            SPORTS to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/deportes/portada"),
            ENTERTAINMENT to feed("https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/section/cultura/portada"),
        )),
        p("elmundo", "El Mundo", "ES", "es", "https://e00-elmundo.uecdn.es/elmundo/rss/portada.xml"),
        p("lavanguardia", "La Vanguardia", "ES", "es", "https://www.lavanguardia.com/rss/home.xml"),
        p("20minutos", "20minutos", "ES", "es", "https://www.20minutos.es/rss/"),
        p("marca", "MARCA", "ES", "es", "https://e00-marca.uecdn.es/rss/portada.xml", dedicated("https://e00-marca.uecdn.es/rss/portada.xml", SPORTS)),
        p("publico_pt", "PÚBLICO", "PT", "pt", "https://feeds.feedburner.com/PublicoRSS"),
        p("rtp", "RTP Notícias", "PT", "pt", "https://www.rtp.pt/noticias/rss"),
        p("observador", "Observador", "PT", "pt", "https://observador.pt/feed/"),

        // ---- Italy ----
        p("ansa", "ANSA", "IT", "it", "https://www.ansa.it/sito/notizie/topnews/topnews_rss.xml", mapOf(
            WORLD to feed("https://www.ansa.it/sito/notizie/mondo/mondo_rss.xml"),
            POLITICS to feed("https://www.ansa.it/sito/notizie/politica/politica_rss.xml"),
            BUSINESS to feed("https://www.ansa.it/sito/notizie/economia/economia_rss.xml"),
            SPORTS to feed("https://www.ansa.it/sito/notizie/sport/sport_rss.xml"),
            ENTERTAINMENT to feed("https://www.ansa.it/sito/notizie/cultura/cultura_rss.xml"),
        )),
        p("repubblica", "la Repubblica", "IT", "it", "https://www.repubblica.it/rss/homepage/rss2.0.xml"),
        p("skytg24", "Sky TG24", "IT", "it", "https://tg24.sky.it/rss/tg24.xml"),

        // ---- Nordics ----
        p("svt", "SVT Nyheter", "SE", "sv", "https://www.svt.se/nyheter/rss.xml"),
        p("aftonbladet", "Aftonbladet", "SE", "sv", "https://rss.aftonbladet.se/rss2/small/pages/sections/senastenytt/"),
        p("dn", "Dagens Nyheter", "SE", "sv", "https://www.dn.se/rss/"),
        p("nrk", "NRK", "NO", "nb", "https://www.nrk.no/toppsaker.rss"),
        p("vg", "VG", "NO", "nb", "https://www.vg.no/rss/feed/"),
        p("dr", "DR Nyheder", "DK", "da", "https://www.dr.dk/nyheder/service/feeds/allenyheder"),
        p("yle", "Yle Uutiset", "FI", "fi", "https://feeds.yle.fi/uutiset/v1/majorHeadlines/YLE_UUTISET.rss"),
        p("yle_en", "Yle News", "FI", "en", "https://feeds.yle.fi/uutiset/v1/recent.rss?publisherIds=YLE_NEWS"),

        // ---- Central & Eastern Europe ----
        p("tvn24", "TVN24", "PL", "pl", "https://tvn24.pl/najnowsze.xml"),
        p("polsatnews", "Polsat News", "PL", "pl", "https://www.polsatnews.pl/rss/wszystkie.xml"),
        p("idnes", "iDNES.cz", "CZ", "cs", "https://servis.idnes.cz/rss.aspx?c=zpravodaj"),
        p("ct24", "ČT24", "CZ", "cs", "https://ct24.ceskatelevize.cz/rss/hlavni-zpravy"),
        p("telex", "Telex", "HU", "hu", "https://telex.hu/rss"),
        p("digi24", "Digi24", "RO", "ro", "https://www.digi24.ro/rss"),
        p("hotnews", "HotNews.ro", "RO", "ro", "https://www.hotnews.ro/rss"),
        p("pravda_ua", "Українська правда", "UA", "uk", "https://www.pravda.com.ua/rss/"),
        p("kyivindependent", "The Kyiv Independent", "UA", "en", "https://kyivindependent.com/news-archive/rss/"),
        p("meduza", "Meduza", "RU", "ru", "https://meduza.io/rss/all"),
        p("bbc_russian", "BBC Русская служба", "RU", "ru", "https://feeds.bbci.co.uk/russian/rss.xml"),

        // ---- Turkey & Middle East ----
        p("hurriyet", "Hürriyet", "TR", "tr", "https://www.hurriyet.com.tr/rss/anasayfa"),
        p("ntv_tr", "NTV", "TR", "tr", "https://www.ntv.com.tr/gundem.rss"),
        p("bbc_turkce", "BBC Türkçe", "TR", "tr", "https://feeds.bbci.co.uk/turkce/rss.xml"),
        p("timesofisrael", "The Times of Israel", "IL", "en", "https://www.timesofisrael.com/feed/", mapOf(
            TECH to feed("https://www.timesofisrael.com/tech-israel/feed/"),
        )),
        p("ynet", "ynet", "IL", "he", "https://www.ynet.co.il/Integration/StoryRss2.xml", mapOf(
            POLITICS to feed("https://www.ynet.co.il/Integration/StoryRss317.xml"),
            BUSINESS to feed("https://www.ynet.co.il/Integration/StoryRss6.xml"),
            TECH to feed("https://www.ynet.co.il/Integration/StoryRss544.xml"),
            SPORTS to feed("https://www.ynet.co.il/Integration/StoryRss3.xml"),
            HEALTH to feed("https://www.ynet.co.il/Integration/StoryRss1208.xml"),
            SCIENCE to feed("https://www.ynet.co.il/Integration/StoryRss2142.xml"),
            ENTERTAINMENT to feed("https://www.ynet.co.il/Integration/StoryRss538.xml"),
        )),
        p("ynet_flash", "ynet מבזקים", "IL", "he", "https://www.ynet.co.il/Integration/StoryRss1854.xml", classifies = false),
        p("israelhayom", "ישראל היום", "IL", "he", "https://www.israelhayom.co.il/rss.xml", mapOf(
            WORLD to sections("world-news"),
            POLITICS to sections("politics"),
            BUSINESS to sections("business", "economy"),
            TECH to sections("tech"),
            SPORTS to sections("sport"),
            HEALTH to sections("health"),
            ENTERTAINMENT to sections("culture"),
        )),
        // Maariv's per-section feed addresses all return the main feed, so its topics come from paths.
        p("maariv", "מעריב", "IL", "he", "https://www.maariv.co.il/Rss/RssChadashot", mapOf(
            WORLD to sections("world"),
            POLITICS to sections("politics"),
            BUSINESS to sections("business", "economy"),
            SPORTS to sections("sport"),
            HEALTH to sections("health"),
        )),
        p("aljazeera_ar", "الجزيرة نت", "QA", "ar", "https://www.aljazeera.net/aljazeerarss/a7c186be-1baa-4bd4-9d80-a84db769f779/73d0e1b4-532f-45ef-b135-bfdff8b8cab9"),
        p("bbc_arabic", "BBC عربي", INTERNATIONAL, "ar", "https://feeds.bbci.co.uk/arabic/rss.xml"),
        p("alarabiya", "Al Arabiya English", "AE", "en", "https://english.alarabiya.net/feed/rss2/en.xml"),
        p("arabnews", "Arab News", "SA", "en", "https://www.arabnews.com/rss.xml"),
        p("bbc_persian", "BBC فارسی", "IR", "fa", "https://feeds.bbci.co.uk/persian/rss.xml"),

        // ---- South Asia ----
        p("toi", "The Times of India", "IN", "en", "https://timesofindia.indiatimes.com/rssfeedstopstories.cms", mapOf(
            NATIONAL to feed("https://timesofindia.indiatimes.com/rssfeeds/-2128936835.cms"),
            WORLD to feed("https://timesofindia.indiatimes.com/rssfeeds/296589292.cms"),
            BUSINESS to feed("https://timesofindia.indiatimes.com/rssfeeds/1898055.cms"),
            SPORTS to feed("https://timesofindia.indiatimes.com/rssfeeds/4719148.cms"),
            ENTERTAINMENT to feed("https://timesofindia.indiatimes.com/rssfeeds/1081479906.cms"),
        )),
        p("thehindu", "The Hindu", "IN", "en", "https://www.thehindu.com/news/feeder/default.rss", mapOf(
            NATIONAL to feed("https://www.thehindu.com/news/national/feeder/default.rss"),
            WORLD to feed("https://www.thehindu.com/news/international/feeder/default.rss"),
            BUSINESS to feed("https://www.thehindu.com/business/feeder/default.rss"),
            SPORTS to feed("https://www.thehindu.com/sport/feeder/default.rss"),
            SCIENCE to feed("https://www.thehindu.com/sci-tech/science/feeder/default.rss"),
            TECH to feed("https://www.thehindu.com/sci-tech/technology/feeder/default.rss"),
            ENTERTAINMENT to feed("https://www.thehindu.com/entertainment/feeder/default.rss"),
        )),
        p("ndtv", "NDTV", "IN", "en", "https://feeds.feedburner.com/ndtvnews-top-stories"),
        p("indianexpress", "The Indian Express", "IN", "en", "https://indianexpress.com/feed/"),
        p("hindustantimes", "Hindustan Times", "IN", "en", "https://www.hindustantimes.com/feeds/rss/india-news/rssfeed.xml"),
        p("bbc_hindi", "BBC हिंदी", "IN", "hi", "https://feeds.bbci.co.uk/hindi/rss.xml"),
        p("dawn", "DAWN", "PK", "en", "https://www.dawn.com/feeds/home"),

        // ---- East & Southeast Asia ----
        p("japantimes", "The Japan Times", "JP", "en", "https://www.japantimes.co.jp/feed/"),
        p("yonhap", "Yonhap News", "KR", "en", "https://en.yna.co.kr/RSS/news.xml"),
        p("koreaherald", "The Korea Herald", "KR", "en", "https://www.koreaherald.com/rss/newsAll"),
        p("scmp", "South China Morning Post", "HK", "en", "https://www.scmp.com/rss/91/feed"),
        p("rthk", "RTHK News", "HK", "en", "https://rthk.hk/rthk/news/rss/e_expressnews_elocal.xml"),
        p("bbc_chinese", "BBC 中文", "CN", "zh", "https://feeds.bbci.co.uk/zhongwen/simp/rss.xml"),
        p("taipeitimes", "Taipei Times", "TW", "en", "https://www.taipeitimes.com/xml/index.rss"),
        p("cna", "CNA", "SG", "en", "https://www.channelnewsasia.com/rssfeeds/8395986", mapOf(
            WORLD to feed("https://www.channelnewsasia.com/rssfeeds/8395744"),
        )),
        p("straitstimes", "The Straits Times", "SG", "en", "https://www.straitstimes.com/news/singapore/rss.xml"),
        p("antara", "ANTARA", "ID", "id", "https://www.antaranews.com/rss/terkini.xml"),
        p("rappler", "Rappler", "PH", "en", "https://www.rappler.com/feed/"),
        p("inquirer", "Inquirer.net", "PH", "en", "https://www.inquirer.net/fullfeed"),
        p("bangkokpost", "Bangkok Post", "TH", "en", "https://www.bangkokpost.com/rss/data/topstories.xml"),
        p("vnexpress_en", "VnExpress International", "VN", "en", "https://e.vnexpress.net/rss/news.rss"),

        // ---- Latin America ----
        p("g1", "g1", "BR", "pt", "https://g1.globo.com/rss/g1/", mapOf(
            POLITICS to feed("https://g1.globo.com/rss/g1/politica/"),
            BUSINESS to feed("https://g1.globo.com/rss/g1/economia/"),
            TECH to feed("https://g1.globo.com/rss/g1/tecnologia/"),
            SCIENCE to feed("https://g1.globo.com/rss/g1/ciencia/"),
            HEALTH to feed("https://g1.globo.com/rss/g1/saude/"),
            WORLD to feed("https://g1.globo.com/rss/g1/mundo/"),
            ENTERTAINMENT to feed("https://g1.globo.com/rss/g1/pop-arte/"),
        )),
        p("folha", "Folha de S.Paulo", "BR", "pt", "https://feeds.folha.uol.com.br/emcimadahora/rss091.xml"),
        p("cnnbrasil", "CNN Brasil", "BR", "pt", "https://www.cnnbrasil.com.br/feed/"),
        p("bbc_brasil", "BBC News Brasil", "BR", "pt", "https://feeds.bbci.co.uk/portuguese/rss.xml"),
        p("eluniversal_mx", "El Universal", "MX", "es", "https://www.eluniversal.com.mx/arc/outboundfeeds/rss/?outputType=xml"),
        p("bbc_mundo", "BBC News Mundo", "MX", "es", "https://feeds.bbci.co.uk/mundo/rss.xml"),
        p("infobae", "Infobae", "AR", "es", "https://www.infobae.com/arc/outboundfeeds/rss/"),
        p("clarin", "Clarín", "AR", "es", "https://www.clarin.com/rss/lo-ultimo/"),
        p("lanacion_ar", "LA NACION", "AR", "es", "https://www.lanacion.com.ar/arc/outboundfeeds/rss/?outputType=xml"),
        p("eltiempo", "EL TIEMPO", "CO", "es", "https://www.eltiempo.com/rss/colombia.xml"),
        p("latercera", "La Tercera", "CL", "es", "https://www.latercera.com/arc/outboundfeeds/rss/?outputType=xml"),

        // ---- Africa ----
        p("dailymaverick", "Daily Maverick", "ZA", "en", "https://www.dailymaverick.co.za/dmrss/"),
        p("punch", "Punch", "NG", "en", "https://punchng.com/feed/"),
        p("premiumtimes", "Premium Times", "NG", "en", "https://www.premiumtimesng.com/feed"),
        p("vanguard_ng", "Vanguard", "NG", "en", "https://www.vanguardngr.com/feed/"),
        p("nation_ke", "Nation", "KE", "en", "https://nation.africa/kenya/rss.xml"),
        p("hespress_en", "Hespress English", "MA", "en", "https://en.hespress.com/feed"),
        p("africanews", "Africanews", INTERNATIONAL, "en", "https://www.africanews.com/feed/rss"),
    )

    private val presetIds = presets.map { it.id }.toSet()

    fun isPreset(id: String) = id in presetIds

    /** Countries that have presets, in catalog order. */
    val countries: List<String> = presets.map { it.country }.distinct()

    /** The most-followed outlets per country, picked first for a new profile in that country. */
    private val countryDefaults: Map<String, List<String>> = mapOf(
        "US" to listOf("fox", "npr", "cbsnews"),
        "GB" to listOf("bbc", "sky", "guardian"),
        "IE" to listOf("rte", "bbc"),
        "CA" to listOf("cbc", "globalnews"),
        "AU" to listOf("abc_au", "guardian_au"),
        "NZ" to listOf("rnz", "nzherald"),
        "NL" to listOf("nos", "nunl"),
        "BE" to listOf("vrtnws", "hln"),
        "DE" to listOf("tagesschau", "spiegel"),
        "AT" to listOf("orf", "derstandard"),
        "CH" to listOf("srf", "nzz"),
        "FR" to listOf("lemonde", "franceinfo"),
        "ES" to listOf("elpais", "elmundo"),
        "PT" to listOf("publico_pt", "rtp"),
        "IT" to listOf("ansa", "repubblica"),
        "SE" to listOf("svt", "dn"),
        "NO" to listOf("nrk", "vg"),
        "DK" to listOf("dr"),
        "FI" to listOf("yle"),
        "PL" to listOf("tvn24", "polsatnews"),
        "CZ" to listOf("ct24", "idnes"),
        "HU" to listOf("telex"),
        "RO" to listOf("digi24", "hotnews"),
        "UA" to listOf("pravda_ua", "kyivindependent"),
        "TR" to listOf("hurriyet", "ntv_tr"),
        "IL" to listOf("ynet", "israelhayom"),
        "IN" to listOf("toi", "thehindu"),
        "PK" to listOf("dawn"),
        "JP" to listOf("japantimes"),
        "KR" to listOf("yonhap", "koreaherald"),
        "HK" to listOf("rthk", "scmp"),
        "TW" to listOf("taipeitimes"),
        "SG" to listOf("cna", "straitstimes"),
        "ID" to listOf("antara"),
        "PH" to listOf("rappler", "inquirer"),
        "TH" to listOf("bangkokpost"),
        "VN" to listOf("vnexpress_en"),
        "BR" to listOf("g1", "folha"),
        "MX" to listOf("eluniversal_mx", "bbc_mundo"),
        "AR" to listOf("infobae", "clarin"),
        "CO" to listOf("eltiempo"),
        "CL" to listOf("latercera"),
        "ZA" to listOf("dailymaverick"),
        "NG" to listOf("punch", "premiumtimes"),
        "KE" to listOf("nation_ke"),
        "MA" to listOf("hespress_en"),
        "SA" to listOf("arabnews"),
        "AE" to listOf("alarabiya"),
    )

    /**
     * A new profile's selection: the outlets of the device's country plus two international ones, so
     * nobody starts with an empty page or with only foreign news.
     */
    fun defaultsFor(country: String?): List<String> {
        val local = countryDefaults[country?.uppercase()].orEmpty()
        if (local.isEmpty()) return FALLBACK_DEFAULTS
        val international = listOf("bbc", "aljazeera").filterNot { it in local }
        return (local + international).take(4)
    }

    /** First-run selection for every profile, so nobody starts with an empty page. */
    val defaultSelection: List<String>
        get() = defaultsFor(java.util.Locale.getDefault().country)

    private val FALLBACK_DEFAULTS = listOf("fox", "sky", "bbc")
}

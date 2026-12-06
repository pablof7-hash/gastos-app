package ar.noticiasrss

data class Feed(val nombre: String, val url: String)

data class Medio(
    val id: String,
    val nombre: String,
    val mono: String,
    val dominio: String,
    val sub: String,
    val idioma: String,
    val feeds: List<Feed>,
)

data class Pais(
    val code: String,
    val nombre: String,
    val lon: Float,
    val lat: Float,
    val chipIzq: Boolean,
    val chipDy: Int,
    val grupos: List<Pair<String, List<Medio>>>,
) {
    val medios: List<Medio> get() = grupos.flatMap { it.second }
}

object Catalogo {
    private fun m(id: String, nombre: String, mono: String, dominio: String, sub: String, idioma: String, vararg f: Pair<String, String>) =
        Medio(id, nombre, mono, dominio, sub, idioma, f.map { Feed(it.first, it.second) })

    private const val LN = "https://www.lanacion.com.ar/arc/outboundfeeds/rss/"
    private const val IB = "https://www.infobae.com/arc/outboundfeeds/rss/"
    private const val NYT = "https://rss.nytimes.com/services/xml/rss/nyt/"
    private const val BBC = "https://feeds.bbci.co.uk/news/"
    private const val SKY = "https://feeds.skynews.com/feeds/rss/"
    private const val GU = "https://www.theguardian.com/"
    private const val EP = "https://feeds.elpais.com/mrss-s/pages/ep/site/elpais.com/"
    private const val EM = "https://e00-elmundo.uecdn.es/elmundo/rss/"

    val paises: List<Pais> = listOf(
        Pais("ar", "Argentina", -58.4f, -34.6f, false, -18, listOf(
            "Principales" to listOf(
                m("clarin", "Clarín", "C", "clarin.com", "Buenos Aires", "",
                    "Lo último" to "https://www.clarin.com/rss/lo-ultimo/",
                    "Política" to "https://www.clarin.com/rss/politica/",
                    "Economía" to "https://www.clarin.com/rss/economia/",
                    "Mundo" to "https://www.clarin.com/rss/mundo/",
                    "Deportes" to "https://www.clarin.com/rss/deportes/",
                    "Sociedad" to "https://www.clarin.com/rss/sociedad/"),
                m("lanacion", "La Nación", "LN", "lanacion.com.ar", "Buenos Aires", "",
                    "Lo último" to "$LN?outputType=xml",
                    "Política" to "${LN}category/politica/?outputType=xml",
                    "Economía" to "${LN}category/economia/?outputType=xml",
                    "Mundo" to "${LN}category/el-mundo/?outputType=xml",
                    "Deportes" to "${LN}category/deportes/?outputType=xml"),
                m("infobae", "Infobae", "I", "infobae.com", "Buenos Aires", "",
                    "Lo último" to "$IB?outputType=xml",
                    "Política" to "${IB}category/politica/?outputType=xml",
                    "Economía" to "${IB}category/economia/?outputType=xml",
                    "América" to "${IB}category/america/?outputType=xml",
                    "Deportes" to "${IB}category/deportes/?outputType=xml"),
                m("pagina12", "Página/12", "P12", "pagina12.com.ar", "Buenos Aires", "",
                    "Últimas" to "https://www.pagina12.com.ar/arc/outboundfeeds/rss/?outputType=xml",
                    "Portada" to "https://www.pagina12.com.ar/arc/outboundfeeds/rss/portada?outputType=xml"),
            ),
            "Interior" to listOf(
                m("lacapital", "La Capital", "LC", "lacapital.com.ar", "Rosario, Santa Fe", "",
                    "Último momento" to "https://www.lacapital.com.ar/rss/ultimo-momento.xml"),
                m("lagaceta", "La Gaceta", "LG", "lagaceta.com.ar", "Tucumán", "",
                    "Últimas" to "https://www.lagaceta.com.ar/rss"),
                m("eltribuno", "El Tribuno", "ET", "eltribuno.com", "Salta", "",
                    "Salta" to "https://www.eltribuno.com/rss/salta.xml",
                    "Nacional" to "https://www.eltribuno.com/rss/nacional.xml"),
                m("rionegro", "Diario Río Negro", "RN", "rionegro.com.ar", "Patagonia norte", "",
                    "Últimas" to "https://www.rionegro.com.ar/feed/"),
                m("eldia", "El Día", "ED", "eldia.com", "La Plata, Buenos Aires", "",
                    "Últimas" to "https://www.eldia.com/.rss"),
            ),
        )),
        Pais("us", "USA", -95f, 39f, false, -18, listOf(
            "" to listOf(
                m("nyt", "The New York Times", "NY", "nytimes.com", "Nueva York", "EN",
                    "Portada" to "${NYT}HomePage.xml", "Mundo" to "${NYT}World.xml", "EE.UU." to "${NYT}US.xml",
                    "Negocios" to "${NYT}Business.xml", "Tecnología" to "${NYT}Technology.xml"),
                m("wapo", "The Washington Post", "WP", "washingtonpost.com", "Washington D. C.", "EN",
                    "Nacional" to "https://feeds.washingtonpost.com/rss/national",
                    "Mundo" to "https://feeds.washingtonpost.com/rss/world",
                    "Política" to "https://feeds.washingtonpost.com/rss/politics"),
                m("wsj", "The Wall Street Journal", "WS", "wsj.com", "Nueva York", "EN",
                    "Mundo" to "https://feeds.content.dowjones.io/public/rss/RSSWorldNews",
                    "EE.UU." to "https://feeds.content.dowjones.io/public/rss/RSSUSnews",
                    "Mercados" to "https://feeds.content.dowjones.io/public/rss/RSSMarketsMain"),
                m("latimes", "Los Angeles Times", "LA", "latimes.com", "California", "EN",
                    "Nación y mundo" to "https://www.latimes.com/world-nation/rss2.0.xml",
                    "California" to "https://www.latimes.com/california/rss2.0.xml"),
                m("npr", "NPR", "NP", "npr.org", "Washington D. C.", "EN",
                    "Portada" to "https://feeds.npr.org/1001/rss.xml",
                    "Mundo" to "https://feeds.npr.org/1004/rss.xml",
                    "Política" to "https://feeds.npr.org/1014/rss.xml"),
                m("cnn", "CNN", "CN", "cnn.com", "Atlanta", "EN",
                    "Portada" to "http://rss.cnn.com/rss/edition.rss",
                    "Mundo" to "http://rss.cnn.com/rss/edition_world.rss",
                    "EE.UU." to "http://rss.cnn.com/rss/edition_us.rss"),
                m("abcnews", "ABC News", "AB", "abcnews.go.com", "Nueva York", "EN",
                    "Portada" to "https://abcnews.go.com/abcnews/topstories",
                    "EE.UU." to "https://abcnews.go.com/abcnews/usheadlines",
                    "Internacional" to "https://abcnews.go.com/abcnews/internationalheadlines"),
            ),
        )),
        Pais("gb", "Reino Unido", -2f, 54f, true, -44, listOf(
            "" to listOf(
                m("bbc", "BBC News", "BB", "bbc.com", "Londres", "EN",
                    "Portada" to "${BBC}rss.xml", "Mundo" to "${BBC}world/rss.xml", "Reino Unido" to "${BBC}uk/rss.xml",
                    "Negocios" to "${BBC}business/rss.xml", "Tecnología" to "${BBC}technology/rss.xml"),
                m("guardian", "The Guardian", "TG", "theguardian.com", "Londres", "EN",
                    "Portada" to "${GU}uk/rss", "Mundo" to "${GU}world/rss", "Política" to "${GU}politics/rss",
                    "Negocios" to "${GU}uk/business/rss"),
                m("sky", "Sky News", "SK", "news.sky.com", "Londres", "EN",
                    "Portada" to "${SKY}home.xml", "Mundo" to "${SKY}world.xml", "Reino Unido" to "${SKY}uk.xml",
                    "Negocios" to "${SKY}business.xml"),
            ),
        )),
        Pais("fr", "Francia", 2.5f, 46.5f, false, -18, listOf(
            "" to listOf(
                m("lemonde", "Le Monde", "LM", "lemonde.fr", "París", "FR",
                    "Portada" to "https://www.lemonde.fr/rss/une.xml",
                    "Internacional" to "https://www.lemonde.fr/international/rss_full.xml",
                    "Política" to "https://www.lemonde.fr/politique/rss_full.xml",
                    "Economía" to "https://www.lemonde.fr/economie/rss_full.xml"),
                m("lefigaro", "Le Figaro", "LF", "lefigaro.fr", "París", "FR",
                    "Portada" to "https://www.lefigaro.fr/rss/figaro_actualites.xml",
                    "Internacional" to "https://www.lefigaro.fr/rss/figaro_international.xml",
                    "Política" to "https://www.lefigaro.fr/rss/figaro_politique.xml",
                    "Economía" to "https://www.lefigaro.fr/rss/figaro_economie.xml"),
                m("liberation", "Libération", "LB", "liberation.fr", "París", "FR",
                    "Todo" to "https://www.liberation.fr/arc/outboundfeeds/rss-all/?outputType=xml",
                    "Portada" to "https://www.liberation.fr/arc/outboundfeeds/rss/?outputType=xml"),
            ),
        )),
        Pais("es", "España", -3.7f, 40.4f, true, 8, listOf(
            "" to listOf(
                m("elpais", "El País", "EP", "elpais.com", "Madrid", "ES",
                    "Portada" to "${EP}portada", "España" to "${EP}section/espana/portada",
                    "Internacional" to "${EP}section/internacional/portada", "Economía" to "${EP}section/economia/portada"),
                m("elmundo", "El Mundo", "EM", "elmundo.es", "Madrid", "ES",
                    "Portada" to "${EM}portada.xml", "España" to "${EM}espana.xml", "Internacional" to "${EM}internacional.xml"),
                m("abc", "ABC", "AB", "abc.es", "Madrid", "ES",
                    "Portada" to "https://www.abc.es/rss/2.0/portada/", "España" to "https://www.abc.es/rss/2.0/espana/",
                    "Internacional" to "https://www.abc.es/rss/2.0/internacional/"),
            ),
        )),
    )

    fun pais(code: String) = paises.first { it.code == code }
    fun medio(id: String) = paises.flatMap { it.medios }.first { it.id == id }
    fun paisDe(medioId: String) = paises.first { p -> p.medios.any { it.id == medioId } }
}

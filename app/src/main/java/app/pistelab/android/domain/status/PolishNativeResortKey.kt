package app.pistelab.android.domain.status

private const val TSS_WIDGET_BASE: String =
    "https://api.skiportal.bergregions.pl/api/external/v1/widgets/60098ce5fcca6d1d17202926?skiStationId="

/**
 * Native Polish live resort status feed formats (zero API keys, pure Kotlin parsing).
 */
enum class PolishNativeFeedFormat {
    /** Tatry Super Ski / Bergregions public widget JSON API. */
    TATRY_SUPER_SKI_JSON,
    /** Polskie Koleje Linowe (PKL) SSR HTML tables (single or split lifts/slopes pages). */
    PKL_HTML,
    /** Zieleniec Sport Arena Webflow SSR HTML (`zieleniec.pl/zima/aktualne-warunki`). */
    ZIELENIEC_HTML,
    /** Czarna Góra Resort SSR HTML tables (`czarnagora.pl/komunikat-narciarski`). */
    CZARNA_GORA_HTML,
    /** Karpacz Ski Arena (Kopa) SSR HTML tables (`karpaczskiarena.pl`). */
    KARPACZ_KOPA_HTML,
    /** Szklarska Poręba – Ski Arena Szrenica Elementor SSR HTML (`szrenicaskiarena.pl`). */
    SZRENICA_HTML,
    /** Świeradów-Zdrój – Ski & Sun SSR HTML (`skisun.pl/warunki-pogodowe/`). */
    SWIERADOW_SKISUN_HTML,
    /** Wisła – Soszów SSR HTML tables (`soszow.pl/`). */
    WISLA_SOSZOW_HTML,
    /** Wiślański Skipass SSR summary table (`wislanskiskipass.pl/stoki-narciarskie`). */
    WISLANSKI_SKIPASS_HTML,
    /** Korbielów – Pilsko SSR HTML tables (`pilsko.org/stacja-narciarska/`). */
    PILSKO_HTML
}

/**
 * Built-in Polish ski resorts served via pure-Kotlin native JSON/HTML status parsers.
 * (Szczyrk Mountain Resort uses [BuiltInLiveFeedTarget.TmrSite.SZCZYRK].)
 * Pure Kotlin domain enum (zero `android.*` imports).
 */
enum class PolishNativeResortKey(
    val slug: String,
    val canonicalName: String,
    val providerName: String,
    val format: PolishNativeFeedFormat,
    val primaryUrl: String,
    val secondaryUrl: String? = null,
    val stationQuery: String? = null
) {
    KOTELNICA_BIALCZANSKA(
        slug = "kotelnica_bialczanska",
        canonicalName = "Białka Tatrzańska – Kotelnica",
        providerName = "Tatry Super Ski (bialkatatrzanska.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38137a539d93aea576f54"
    ),
    KASPROWY_WIERCH(
        slug = "kasprowy_wierch",
        canonicalName = "Kasprowy Wierch (Zakopane)",
        providerName = "PKL Live (pkl.pl)",
        format = PolishNativeFeedFormat.PKL_HTML,
        primaryUrl = "https://www.pkl.pl/kasprowy-wierch/koleje-i-trasy.html"
    ),
    JAWORZYNA_KRYNICKA(
        slug = "jaworzyna_krynicka",
        canonicalName = "Jaworzyna Krynicka (Krynica-Zdrój)",
        providerName = "PKL Live (pkl.pl)",
        format = PolishNativeFeedFormat.PKL_HTML,
        primaryUrl = "https://www.pkl.pl/jaworzyna-krynicka/koleje-i-wyciagi.html",
        secondaryUrl = "https://www.pkl.pl/jaworzyna-krynicka/trasy-narciarskie.html"
    ),
    ZIELENIEC(
        slug = "zieleniec",
        canonicalName = "Zieleniec Sport Arena",
        providerName = "Zieleniec Sport Arena (zieleniec.pl)",
        format = PolishNativeFeedFormat.ZIELENIEC_HTML,
        primaryUrl = "https://zieleniec.pl/zima/aktualne-warunki"
    ),
    CZARNA_GORA(
        slug = "czarna_gora",
        canonicalName = "Czarna Góra Resort",
        providerName = "Czarna Góra Resort (czarnagora.pl)",
        format = PolishNativeFeedFormat.CZARNA_GORA_HTML,
        primaryUrl = "https://czarnagora.pl/komunikat-narciarski"
    ),
    SZRENICA(
        slug = "szrenica",
        canonicalName = "Szklarska Poręba – Ski Arena Szrenica",
        providerName = "Ski Arena Szrenica (szrenicaskiarena.pl)",
        format = PolishNativeFeedFormat.SZRENICA_HTML,
        primaryUrl = "https://szrenicaskiarena.pl/koleje-i-wyciagi/"
    ),
    KARPACZ_KOPA(
        slug = "karpacz_kopa",
        canonicalName = "Karpacz Ski Arena (Kopa)",
        providerName = "Karpacz Ski Arena (karpaczskiarena.pl)",
        format = PolishNativeFeedFormat.KARPACZ_KOPA_HTML,
        primaryUrl = "https://karpaczskiarena.pl/trasy-i-wyciagi-karpacz-ski-arena/"
    ),
    SWIERADOW_SKISUN(
        slug = "swieradow_skisun",
        canonicalName = "Świeradów-Zdrój – Ski & Sun",
        providerName = "Ski & Sun (skisun.pl)",
        format = PolishNativeFeedFormat.SWIERADOW_SKISUN_HTML,
        primaryUrl = "https://skisun.pl/warunki-pogodowe/"
    ),
    RUSIN_SKI(
        slug = "rusin_ski",
        canonicalName = "Bukowina Tatrzańska – Rusiń-Ski",
        providerName = "Tatry Super Ski (rusin-ski.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38145a539d93aea5770ea"
    ),
    JURGOW_SKI(
        slug = "jurgow_ski",
        canonicalName = "Jurgów Ski",
        providerName = "Tatry Super Ski (jurgowski.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38157a539d93aea5772d0"
    ),
    SZYMOSZKOWA(
        slug = "szymoszkowa",
        canonicalName = "Polana Szymoszkowa (Zakopane)",
        providerName = "Tatry Super Ski (szymoszkowa.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38148a539d93aea57713c"
    ),
    HARENDA(
        slug = "harenda",
        canonicalName = "Harenda (Zakopane)",
        providerName = "Tatry Super Ski (harendazakopane.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38149a539d93aea57715e"
    ),
    CZORSZTYN_SKI(
        slug = "czorsztyn_ski",
        canonicalName = "Czorsztyn-Ski (Kluszkowce)",
        providerName = "Tatry Super Ski (czorsztyn-ski.com.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38141a539d93aea577064"
    ),
    GRAPA_SKI(
        slug = "grapa_ski",
        canonicalName = "GrapaSki (Czarna Góra)",
        providerName = "Tatry Super Ski (grapaski.pl)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd3813ea539d93aea577012"
    ),
    SKI_SUCHE(
        slug = "ski_suche",
        canonicalName = "Ski Suche (Poronin)",
        providerName = "Tatry Super Ski (skisuche.com)",
        format = PolishNativeFeedFormat.TATRY_SUPER_SKI_JSON,
        primaryUrl = "${TSS_WIDGET_BASE}5fd38154a539d93aea577282"
    ),
    MOSORNY_GRON(
        slug = "mosorny_gron",
        canonicalName = "Mosorny Groń (Zawoja)",
        providerName = "PKL Live (pkl.pl)",
        format = PolishNativeFeedFormat.PKL_HTML,
        primaryUrl = "https://www.pkl.pl/mosorny-gron/koleje-i-trasy.html"
    ),
    WISLA_SOSZOW(
        slug = "wisla_soszow",
        canonicalName = "Wisła – Soszów",
        providerName = "Soszów Wisła (soszow.pl)",
        format = PolishNativeFeedFormat.WISLA_SOSZOW_HTML,
        primaryUrl = "https://soszow.pl/"
    ),
    WISLA_NOWA_OSADA(
        slug = "wisla_nowa_osada",
        canonicalName = "Wisła – Nowa Osada",
        providerName = "Wiślański Skipass (wislanskiskipass.pl)",
        format = PolishNativeFeedFormat.WISLANSKI_SKIPASS_HTML,
        primaryUrl = "https://wislanskiskipass.pl/stoki-narciarskie",
        stationQuery = "Nowa Osada"
    ),
    PILSKO(
        slug = "pilsko",
        canonicalName = "Korbielów – Pilsko",
        providerName = "Pilsko Jontek (pilsko.org)",
        format = PolishNativeFeedFormat.PILSKO_HTML,
        primaryUrl = "https://pilsko.org/stacja-narciarska/"
    );
}

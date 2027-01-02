package app.pistelab.android.domain.france

import app.pistelab.android.domain.engine.GeoMath
import app.pistelab.android.domain.slovakia.ResortWebcam
import app.pistelab.android.domain.weather.FavoriteResort
import app.pistelab.android.domain.weather.ResortSource
import java.text.Normalizer
import java.util.Locale

/**
 * Canonical identifier enum for all 20 verified French Alpine & Pyrenean ski resorts backed by
 * the single-request SkiResort.info batch live feed (`livedatalist.json?uids=...`).
 *
 * Pure Kotlin domain enum with zero `android.*` dependencies.
 */
enum class FrenchResortKey(
    val slug: String,
    val skiresortUid: Int,
    val canonicalName: String,
    val providerName: String = FrenchLiveFeedParser.PROVIDER_NAME
) {
    LES_3_VALLEES("les_3_vallees", 246, "Les 3 Vallées – Val Thorens"),
    TIGNES_VAL_DISERE("tignes_val_disere", 250, "Tignes – Val d'Isère"),
    LA_PLAGNE("la_plagne", 243, "La Plagne (Paradiski)"),
    LES_ARCS("les_arcs", 244, "Les Arcs – Peisey-Vallandry"),
    PORTES_DU_SOLEIL("portes_du_soleil", 193, "Les Portes du Soleil – Avoriaz"),
    ALPE_DHUEZ("alpe_dhuez", 242, "Alpe d'Huez"),
    LES_2_ALPES("les_2_alpes", 245, "Les 2 Alpes"),
    CHAMONIX("chamonix", 11331, "Chamonix – Brévent / Flégère"),
    SERRE_CHEVALIER("serre_chevalier", 248, "Serre Chevalier"),
    GRAND_MASSIF("grand_massif", 240, "Le Grand Massif – Flaine"),
    MEGEVE("megeve", 247, "Megève – Saint-Gervais"),
    LA_CLUSAZ("la_clusaz", 256, "La Clusaz – Manigod"),
    LES_SYBELLES("les_sybelles", 1307, "Les Sybelles"),
    VAL_CENIS("val_cenis", 1557, "Val Cenis"),
    VARS_RISOUL("vars_risoul", 1315, "Vars – Risoul (La Forêt Blanche)"),
    GALIBIER_THABOR("galibier_thabor", 1336, "Galibier Thabor – Valloire"),
    CHAMROUSSE("chamrousse", 239, "Chamrousse"),
    ISOLA_2000("isola_2000", 241, "Isola 2000"),
    GRAND_TOURMALET("grand_tourmalet", 1322, "Grand Tourmalet – La Mongie"),
    SAINT_LARY("saint_lary", 567, "Saint-Lary-Soulan");

    companion object {
        fun fromSlug(slug: String?): FrenchResortKey? {
            val cleaned = slug?.trim()?.lowercase(Locale.ROOT) ?: return null
            return entries.firstOrNull { it.slug == cleaned }
        }

        fun fromUid(uid: Int): FrenchResortKey? =
            entries.firstOrNull { it.skiresortUid == uid }
    }
}

/**
 * Built-in preset for all 20 verified French ski resorts with coordinates, base/summit elevations
 * (SI meters), lift/piste totals, SkiResort.info UID, and verified HTTPS live webcams.
 *
 * Strictly pure Kotlin (zero `android.*` imports) and SI units.
 */
data class FrenchResortPreset(
    val id: String,
    val name: String,
    val shortName: String,
    val aliases: List<String>,
    val mountainRange: String,
    val latitude: Double,
    val longitude: Double,
    val summitElevationMeters: Int,
    val baseElevationMeters: Int,
    val totalLifts: Int,
    val totalPistesKm: Double,
    val matchRadiusMeters: Double,
    val resortKey: FrenchResortKey,
    val skiresortUid: Int = resortKey.skiresortUid,
    val webcams: List<ResortWebcam> = emptyList()
) {
    fun toFavoriteResort(): FavoriteResort = FavoriteResort(
        id = id,
        name = name,
        countryCode = "FR",
        latitude = latitude,
        longitude = longitude,
        summitElevationMeters = summitElevationMeters,
        baseElevationMeters = baseElevationMeters,
        isPinned = false,
        source = ResortSource.PRESET,
        adminRegion = mountainRange
    )
}

/**
 * Static, zero-API-key catalog of 20 flagship French Alpine & Pyrenean ski resorts.
 * Pure Kotlin (zero `android.*` imports) with SI units (`meters`, `km`).
 */
object FrenchResortCatalog {

    const val SKIRESORT_LIVEDATA_BASE_URL = "https://www.skiresort.info/livedatalist.json"

    val LES_3_VALLEES = FrenchResortPreset(
        id = "fr_les_3_vallees",
        name = "Les 3 Vallées – Val Thorens",
        shortName = "Val Thorens / 3V",
        aliases = listOf("val thorens", "3 vallees", "trois vallees", "meribel", "courchevel", "les menuires", "orelle"),
        mountainRange = "Vanoise (Savoie)",
        latitude = 45.2979,
        longitude = 6.5800,
        summitElevationMeters = 3230,
        baseElevationMeters = 1300,
        totalLifts = 156,
        totalPistesKm = 600.0,
        matchRadiusMeters = 16_000.0,
        resortKey = FrenchResortKey.LES_3_VALLEES,
        webcams = listOf(
            ResortWebcam(
                id = "fr_3v_cam1",
                name = "Val Thorens – 3 Vallées Panorama",
                elevationMeters = 3200,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_5742072f9584d91095da017de1845ecd.jpg",
                webPageUrl = "https://www.valthorens.com/en/live/webcams/"
            ),
            ResortWebcam(
                id = "fr_3v_cam2",
                name = "Les 3 Vallées – Summit View",
                elevationMeters = 2700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_60317.jpg",
                webPageUrl = "https://www.les3vallees.com/en/live/webcams/"
            )
        )
    )

    val TIGNES_VAL_DISERE = FrenchResortPreset(
        id = "fr_tignes_val_disere",
        name = "Tignes – Val d'Isère",
        shortName = "Tignes / Val d'Isère",
        aliases = listOf("tignes", "val d'isere", "val disere", "espace killy", "grande motte"),
        mountainRange = "Haute-Tarentaise (Savoie)",
        latitude = 45.4683,
        longitude = 6.9056,
        summitElevationMeters = 3456,
        baseElevationMeters = 1550,
        totalLifts = 80,
        totalPistesKm = 300.0,
        matchRadiusMeters = 12_000.0,
        resortKey = FrenchResortKey.TIGNES_VAL_DISERE,
        webcams = listOf(
            ResortWebcam(
                id = "fr_tignes_cam1",
                name = "Tignes – Grande Motte Panorama",
                elevationMeters = 3032,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_38131be4afe18f8714b718b4fd786546.jpg",
                webPageUrl = "https://www.tignes.net/ski/webcams"
            ),
            ResortWebcam(
                id = "fr_tignes_cam2",
                name = "Val d'Isère – Bellevarde",
                elevationMeters = 2827,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_ce40caeebd43216ecbfc1e7c173f179a.jpg",
                webPageUrl = "https://www.valdisere.com/live/webcams/"
            )
        )
    )

    val LA_PLAGNE = FrenchResortPreset(
        id = "fr_la_plagne",
        name = "La Plagne (Paradiski)",
        shortName = "La Plagne",
        aliases = listOf("la plagne", "paradiski", "belle plagne", "plagne bellecote", "champagny"),
        mountainRange = "Tarentaise (Savoie)",
        latitude = 45.5067,
        longitude = 6.6772,
        summitElevationMeters = 3250,
        baseElevationMeters = 1250,
        totalLifts = 76,
        totalPistesKm = 225.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.LA_PLAGNE,
        webcams = listOf(
            ResortWebcam(
                id = "fr_laplagne_cam1",
                name = "La Plagne – Roche de Mio",
                elevationMeters = 2739,
                previewImageUrl = "https://www.trinum.com/ibox/ftpcam/mega_la-plagne_roche-de-mio.jpg",
                webPageUrl = "https://www.la-plagne.com/en/webcams"
            ),
            ResortWebcam(
                id = "fr_laplagne_cam2",
                name = "La Plagne – Grande Rochette",
                elevationMeters = 2505,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_6064.jpg",
                webPageUrl = "https://www.la-plagne.com/en/webcams"
            )
        )
    )

    val LES_ARCS = FrenchResortPreset(
        id = "fr_les_arcs",
        name = "Les Arcs – Peisey-Vallandry",
        shortName = "Les Arcs",
        aliases = listOf("les arcs", "arc 1800", "arc 1950", "arc 2000", "peisey", "vallandry", "aiguille rouge"),
        mountainRange = "Tarentaise (Savoie)",
        latitude = 45.5706,
        longitude = 6.8281,
        summitElevationMeters = 3226,
        baseElevationMeters = 1200,
        totalLifts = 52,
        totalPistesKm = 200.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.LES_ARCS,
        webcams = listOf(
            ResortWebcam(
                id = "fr_lesarcs_cam1",
                name = "Les Arcs – Aiguille Rouge",
                elevationMeters = 3226,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_B0vZX9GnpxI.jpg",
                webPageUrl = "https://www.lesarcs.com/en/webcams"
            ),
            ResortWebcam(
                id = "fr_lesarcs_cam2",
                name = "Les Arcs – Arc 2000",
                elevationMeters = 2120,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/youtube_SXXHa5SoAHo.jpg",
                webPageUrl = "https://www.lesarcs.com/en/webcams"
            )
        )
    )

    val PORTES_DU_SOLEIL = FrenchResortPreset(
        id = "fr_portes_du_soleil",
        name = "Les Portes du Soleil – Avoriaz",
        shortName = "Avoriaz / PdS",
        aliases = listOf("portes du soleil", "avoriaz", "morzine", "les gets", "chatel", "abondance"),
        mountainRange = "Chablais (Haute-Savoie)",
        latitude = 46.1917,
        longitude = 6.7744,
        summitElevationMeters = 2254,
        baseElevationMeters = 985,
        totalLifts = 173,
        totalPistesKm = 580.0,
        matchRadiusMeters = 16_000.0,
        resortKey = FrenchResortKey.PORTES_DU_SOLEIL,
        webcams = listOf(
            ResortWebcam(
                id = "fr_pds_cam1",
                name = "Avoriaz – Portes du Soleil Panorama",
                elevationMeters = 1800,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_db65f7101016863d67d51d103cfe4fe3.jpg",
                webPageUrl = "https://www.avoriaz.com/en/live/webcams/"
            ),
            ResortWebcam(
                id = "fr_pds_cam2",
                name = "Morzine – Les Gets",
                elevationMeters = 1600,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_c0f4f3497b49d69097aa0e8100906772.jpg",
                webPageUrl = "https://en.portesdusoleil.com/webcams.html"
            )
        )
    )

    val ALPE_DHUEZ = FrenchResortPreset(
        id = "fr_alpe_dhuez",
        name = "Alpe d'Huez",
        shortName = "Alpe d'Huez",
        aliases = listOf("alpe d'huez", "alpe dhuez", "pic blanc", "sarenne", "auris", "oz en oisans", "vaujany"),
        mountainRange = "Grandes Rousses (Isère)",
        latitude = 45.0922,
        longitude = 6.0697,
        summitElevationMeters = 3330,
        baseElevationMeters = 1125,
        totalLifts = 67,
        totalPistesKm = 250.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.ALPE_DHUEZ,
        webcams = listOf(
            ResortWebcam(
                id = "fr_adh_cam1",
                name = "Alpe d'Huez – Pic Blanc",
                elevationMeters = 3330,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73341.jpg",
                webPageUrl = "https://www.alpedhuez.com/en/winter/webcams/"
            ),
            ResortWebcam(
                id = "fr_adh_cam2",
                name = "Alpe d'Huez – Signal",
                elevationMeters = 2115,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73342.jpg",
                webPageUrl = "https://www.alpedhuez.com/en/winter/webcams/"
            )
        )
    )

    val LES_2_ALPES = FrenchResortPreset(
        id = "fr_les_2_alpes",
        name = "Les 2 Alpes",
        shortName = "Les 2 Alpes",
        aliases = listOf("les 2 alpes", "les deux alpes", "deux alpes", "jandri"),
        mountainRange = "Oisans (Isère)",
        latitude = 45.0079,
        longitude = 6.1225,
        summitElevationMeters = 3523,
        baseElevationMeters = 1280,
        totalLifts = 43,
        totalPistesKm = 200.0,
        matchRadiusMeters = 10_000.0,
        resortKey = FrenchResortKey.LES_2_ALPES,
        webcams = listOf(
            ResortWebcam(
                id = "fr_l2a_cam1",
                name = "Les 2 Alpes – Glacier 3200",
                elevationMeters = 3200,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_63904.jpg",
                webPageUrl = "https://www.les2alpes.com/en/webcams/"
            ),
            ResortWebcam(
                id = "fr_l2a_cam2",
                name = "Les 2 Alpes – Crêtes",
                elevationMeters = 2100,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65202.jpg",
                webPageUrl = "https://www.les2alpes.com/en/webcams/"
            )
        )
    )

    val CHAMONIX = FrenchResortPreset(
        id = "fr_chamonix",
        name = "Chamonix – Brévent / Flégère",
        shortName = "Chamonix",
        aliases = listOf("chamonix", "mont blanc", "brevent", "flegere", "grands montets", "argentiere"),
        mountainRange = "Mont-Blanc (Haute-Savoie)",
        latitude = 45.9237,
        longitude = 6.8694,
        summitElevationMeters = 2525,
        baseElevationMeters = 1030,
        totalLifts = 17,
        totalPistesKm = 56.0,
        matchRadiusMeters = 12_000.0,
        resortKey = FrenchResortKey.CHAMONIX,
        webcams = listOf(
            ResortWebcam(
                id = "fr_chamonix_cam1",
                name = "Chamonix – Le Brévent",
                elevationMeters = 2525,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75288.jpg",
                webPageUrl = "https://www.chamonix.com/webcams"
            ),
            ResortWebcam(
                id = "fr_chamonix_cam2",
                name = "Chamonix – La Flégère",
                elevationMeters = 1894,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_72291.jpg",
                webPageUrl = "https://www.chamonix.com/webcams"
            )
        )
    )

    val SERRE_CHEVALIER = FrenchResortPreset(
        id = "fr_serre_chevalier",
        name = "Serre Chevalier",
        shortName = "Serre Chevalier",
        aliases = listOf("serre chevalier", "briancon", "chantemerle", "villeneuve", "monetier"),
        mountainRange = "Briançonnais (Hautes-Alpes)",
        latitude = 44.9430,
        longitude = 6.5610,
        summitElevationMeters = 2800,
        baseElevationMeters = 1200,
        totalLifts = 59,
        totalPistesKm = 250.0,
        matchRadiusMeters = 12_000.0,
        resortKey = FrenchResortKey.SERRE_CHEVALIER,
        webcams = listOf(
            ResortWebcam(
                id = "fr_serreche_cam1",
                name = "Serre Chevalier – Panorama",
                elevationMeters = 2491,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_dc47f8a369d746fbf2e0123fbe5feb81.jpg",
                webPageUrl = "https://www.serre-chevalier.com/en/live/webcams"
            ),
            ResortWebcam(
                id = "fr_serreche_cam2",
                name = "Serre Chevalier – Ratier",
                elevationMeters = 1900,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_40631.jpg",
                webPageUrl = "https://www.serre-chevalier.com/en/live/webcams"
            )
        )
    )

    val GRAND_MASSIF = FrenchResortPreset(
        id = "fr_grand_massif",
        name = "Le Grand Massif – Flaine",
        shortName = "Flaine / Grand Massif",
        aliases = listOf("grand massif", "flaine", "les carroz", "morillon", "samoens", "sixt"),
        mountainRange = "Giffre (Haute-Savoie)",
        latitude = 46.0061,
        longitude = 6.6897,
        summitElevationMeters = 2480,
        baseElevationMeters = 700,
        totalLifts = 62,
        totalPistesKm = 265.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.GRAND_MASSIF,
        webcams = listOf(
            ResortWebcam(
                id = "fr_gm_cam1",
                name = "Flaine – Grandes Platières",
                elevationMeters = 2480,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_3818.jpg",
                webPageUrl = "https://www.grand-massif.com/en/webcams/"
            )
        )
    )

    val MEGEVE = FrenchResortPreset(
        id = "fr_megeve",
        name = "Megève – Saint-Gervais",
        shortName = "Megève",
        aliases = listOf("megeve", "saint gervais", "evasion mont blanc", "mont d'arbois", "rochebrune"),
        mountainRange = "Mont-Blanc (Haute-Savoie)",
        latitude = 45.8569,
        longitude = 6.6175,
        summitElevationMeters = 2353,
        baseElevationMeters = 1113,
        totalLifts = 84,
        totalPistesKm = 263.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.MEGEVE,
        webcams = listOf(
            ResortWebcam(
                id = "fr_megeve_cam1",
                name = "Megève – Mont d'Arbois",
                elevationMeters = 1840,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73976.jpg",
                webPageUrl = "https://www.megeve.com/en/webcams/"
            )
        )
    )

    val LA_CLUSAZ = FrenchResortPreset(
        id = "fr_la_clusaz",
        name = "La Clusaz – Manigod",
        shortName = "La Clusaz",
        aliases = listOf("la clusaz", "clusaz", "manigod", "balme", "aravis"),
        mountainRange = "Aravis (Haute-Savoie)",
        latitude = 45.9044,
        longitude = 6.4231,
        summitElevationMeters = 2477,
        baseElevationMeters = 1040,
        totalLifts = 49,
        totalPistesKm = 125.0,
        matchRadiusMeters = 9_500.0,
        resortKey = FrenchResortKey.LA_CLUSAZ,
        webcams = listOf(
            ResortWebcam(
                id = "fr_clusaz_cam1",
                name = "La Clusaz – Balme",
                elevationMeters = 2477,
                previewImageUrl = "https://www.trinum.com/ibox/ftpcam/mega_la-clusaz_balme.jpg",
                webPageUrl = "https://www.laclusaz.com/en/webcams.html"
            ),
            ResortWebcam(
                id = "fr_clusaz_cam2",
                name = "La Clusaz – Beauregard",
                elevationMeters = 1690,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_70218.jpg",
                webPageUrl = "https://www.laclusaz.com/en/webcams.html"
            )
        )
    )

    val LES_SYBELLES = FrenchResortPreset(
        id = "fr_les_sybelles",
        name = "Les Sybelles",
        shortName = "Les Sybelles",
        aliases = listOf("sybelles", "le corbier", "la toussuire", "saint sorlin", "saint jean d'arves"),
        mountainRange = "Maurienne (Savoie)",
        latitude = 45.2422,
        longitude = 6.2597,
        summitElevationMeters = 2620,
        baseElevationMeters = 1100,
        totalLifts = 67,
        totalPistesKm = 240.0,
        matchRadiusMeters = 11_000.0,
        resortKey = FrenchResortKey.LES_SYBELLES,
        webcams = listOf(
            ResortWebcam(
                id = "fr_sybelles_cam1",
                name = "Les Sybelles – Ouillon",
                elevationMeters = 2431,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_38851.jpg",
                webPageUrl = "https://www.sybelles.ski/en/webcams/"
            ),
            ResortWebcam(
                id = "fr_sybelles_cam2",
                name = "Les Sybelles – La Toussuire",
                elevationMeters = 1750,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_56187.jpg",
                webPageUrl = "https://www.sybelles.ski/en/webcams/"
            )
        )
    )

    val VAL_CENIS = FrenchResortPreset(
        id = "fr_val_cenis",
        name = "Val Cenis",
        shortName = "Val Cenis",
        aliases = listOf("val cenis", "lanslebourg", "lanslevillard", "termignon", "haute maurienne"),
        mountainRange = "Haute-Maurienne (Savoie)",
        latitude = 45.2869,
        longitude = 6.9044,
        summitElevationMeters = 2800,
        baseElevationMeters = 1300,
        totalLifts = 29,
        totalPistesKm = 125.0,
        matchRadiusMeters = 9_500.0,
        resortKey = FrenchResortKey.VAL_CENIS,
        webcams = emptyList()
    )

    val VARS_RISOUL = FrenchResortPreset(
        id = "fr_vars_risoul",
        name = "Vars – Risoul (La Forêt Blanche)",
        shortName = "Vars / Risoul",
        aliases = listOf("vars", "risoul", "foret blanche", "la foret blanche", "chabrieres"),
        mountainRange = "Embrunais (Hautes-Alpes)",
        latitude = 44.5964,
        longitude = 6.6889,
        summitElevationMeters = 2750,
        baseElevationMeters = 1650,
        totalLifts = 35,
        totalPistesKm = 185.0,
        matchRadiusMeters = 10_000.0,
        resortKey = FrenchResortKey.VARS_RISOUL,
        webcams = listOf(
            ResortWebcam(
                id = "fr_vars_cam1",
                name = "Vars – Chabrières",
                elevationMeters = 2720,
                previewImageUrl = "https://www.trinum.com/ibox/ftpcam/mega_vars_chabrieres.jpg",
                webPageUrl = "https://www.vars.com/en/webcams/"
            ),
            ResortWebcam(
                id = "fr_vars_cam2",
                name = "Risoul – La Forêt Blanche",
                elevationMeters = 2500,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_72824.jpg",
                webPageUrl = "https://www.risoul.com/en/webcams/"
            )
        )
    )

    val GALIBIER_THABOR = FrenchResortPreset(
        id = "fr_galibier_thabor",
        name = "Galibier Thabor – Valloire",
        shortName = "Valloire / Valmeinier",
        aliases = listOf("galibier thabor", "valloire", "valmeinier", "crey du quart"),
        mountainRange = "Maurienne (Savoie)",
        latitude = 45.1653,
        longitude = 6.4281,
        summitElevationMeters = 2750,
        baseElevationMeters = 1430,
        totalLifts = 29,
        totalPistesKm = 160.0,
        matchRadiusMeters = 10_000.0,
        resortKey = FrenchResortKey.GALIBIER_THABOR,
        webcams = listOf(
            ResortWebcam(
                id = "fr_valloire_cam1",
                name = "Valloire – Crey du Quart",
                elevationMeters = 2520,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_ffd0717e7aedd81801436450189f0e4f.jpg",
                webPageUrl = "https://www.valloire.net/en/webcams/"
            ),
            ResortWebcam(
                id = "fr_valloire_cam2",
                name = "Valmeinier – Gros Crey",
                elevationMeters = 2594,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/roundshot_25e1a621f1e49a08850a6e818f73f211.jpg",
                webPageUrl = "https://www.valmeinier.com/en/webcams/"
            )
        )
    )

    val CHAMROUSSE = FrenchResortPreset(
        id = "fr_chamrousse",
        name = "Chamrousse",
        shortName = "Chamrousse",
        aliases = listOf("chamrousse", "croix de chamrousse", "belledonne", "grenoble"),
        mountainRange = "Belledonne (Isère)",
        latitude = 45.1144,
        longitude = 5.8781,
        summitElevationMeters = 2250,
        baseElevationMeters = 1400,
        totalLifts = 15,
        totalPistesKm = 90.0,
        matchRadiusMeters = 8_000.0,
        resortKey = FrenchResortKey.CHAMROUSSE,
        webcams = listOf(
            ResortWebcam(
                id = "fr_chamrousse_cam1",
                name = "Chamrousse – Croix de Chamrousse",
                elevationMeters = 2250,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_34314.jpg",
                webPageUrl = "https://www.chamrousse.com/webcams.html"
            ),
            ResortWebcam(
                id = "fr_chamrousse_cam2",
                name = "Chamrousse 1650 – Recoin",
                elevationMeters = 1650,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_59267.jpg",
                webPageUrl = "https://www.chamrousse.com/webcams.html"
            )
        )
    )

    val ISOLA_2000 = FrenchResortPreset(
        id = "fr_isola_2000",
        name = "Isola 2000",
        shortName = "Isola 2000",
        aliases = listOf("isola 2000", "isola", "mercantour", "nice"),
        mountainRange = "Mercantour (Alpes-Maritimes)",
        latitude = 44.1856,
        longitude = 7.1578,
        summitElevationMeters = 2603,
        baseElevationMeters = 1800,
        totalLifts = 19,
        totalPistesKm = 120.0,
        matchRadiusMeters = 8_500.0,
        resortKey = FrenchResortKey.ISOLA_2000,
        webcams = listOf(
            ResortWebcam(
                id = "fr_isola_cam1",
                name = "Isola 2000 – Front de Neige",
                elevationMeters = 2000,
                previewImageUrl = "https://www.trinum.com/ibox/ftpcam/mega_isola-2000_front-de-neige.jpg",
                webPageUrl = "https://www.isola2000.com/en/webcams/"
            ),
            ResortWebcam(
                id = "fr_isola_cam2",
                name = "Isola 2000 – Lombarde",
                elevationMeters = 2350,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_65462.jpg",
                webPageUrl = "https://www.isola2000.com/en/webcams/"
            )
        )
    )

    val GRAND_TOURMALET = FrenchResortPreset(
        id = "fr_grand_tourmalet",
        name = "Grand Tourmalet – La Mongie",
        shortName = "Grand Tourmalet",
        aliases = listOf("grand tourmalet", "tourmalet", "la mongie", "bareges", "pic du midi", "pyrenees"),
        mountainRange = "Haute-Bigorre (Pyrénées)",
        latitude = 42.9086,
        longitude = 0.1753,
        summitElevationMeters = 2500,
        baseElevationMeters = 1400,
        totalLifts = 28,
        totalPistesKm = 100.0,
        matchRadiusMeters = 9_500.0,
        resortKey = FrenchResortKey.GRAND_TOURMALET,
        webcams = listOf(
            ResortWebcam(
                id = "fr_tourmalet_cam1",
                name = "Grand Tourmalet – La Mongie",
                elevationMeters = 2100,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_75228.jpg",
                webPageUrl = "https://www.n-py.com/en/grand-tourmalet/webcams"
            )
        )
    )

    val SAINT_LARY = FrenchResortPreset(
        id = "fr_saint_lary",
        name = "Saint-Lary-Soulan",
        shortName = "Saint-Lary",
        aliases = listOf("saint lary", "saint-lary", "saint lary soulan", "pla d'adet", "espiaube", "pyrenees"),
        mountainRange = "Aure (Pyrénées)",
        latitude = 42.8167,
        longitude = 0.2892,
        summitElevationMeters = 2515,
        baseElevationMeters = 1600,
        totalLifts = 26,
        totalPistesKm = 105.0,
        matchRadiusMeters = 9_000.0,
        resortKey = FrenchResortKey.SAINT_LARY,
        webcams = listOf(
            ResortWebcam(
                id = "fr_stlary_cam1",
                name = "Saint-Lary – Pla d'Adet",
                elevationMeters = 1700,
                previewImageUrl = "https://www.skiresort-service.com/typo3temp/_processed_/_cams_/webcam_73406.jpg",
                webPageUrl = "https://www.saintlary.com/en/webcams/"
            )
        )
    )

    val ALL_PRESETS: List<FrenchResortPreset> = listOf(
        LES_3_VALLEES,
        TIGNES_VAL_DISERE,
        LA_PLAGNE,
        LES_ARCS,
        PORTES_DU_SOLEIL,
        ALPE_DHUEZ,
        LES_2_ALPES,
        CHAMONIX,
        SERRE_CHEVALIER,
        GRAND_MASSIF,
        MEGEVE,
        LA_CLUSAZ,
        LES_SYBELLES,
        VAL_CENIS,
        VARS_RISOUL,
        GALIBIER_THABOR,
        CHAMROUSSE,
        ISOLA_2000,
        GRAND_TOURMALET,
        SAINT_LARY
    )

    val ALL_SKIRESORT_UIDS: List<Int> = ALL_PRESETS.map { it.skiresortUid }

    val BATCH_LIVEDATA_URL: String =
        "$SKIRESORT_LIVEDATA_BASE_URL?uids=${ALL_SKIRESORT_UIDS.joinToString(",")}"

    fun findById(id: String?): FrenchResortPreset? {
        if (id.isNullOrBlank()) return null
        return ALL_PRESETS.firstOrNull { it.id == id.trim() }
    }

    fun findByUid(uid: Int): FrenchResortPreset? =
        ALL_PRESETS.firstOrNull { it.skiresortUid == uid }

    fun findByKey(key: FrenchResortKey): FrenchResortPreset? =
        ALL_PRESETS.firstOrNull { it.resortKey == key }

    fun findByLocation(
        latitude: Double,
        longitude: Double,
        maxRadiusMeters: Double? = null
    ): FrenchResortPreset? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        var best: FrenchResortPreset? = null
        var bestDist = Double.MAX_VALUE
        for (preset in ALL_PRESETS) {
            val dist = GeoMath.haversineDistanceMeters(
                latitude,
                longitude,
                preset.latitude,
                preset.longitude
            )
            val limit = maxRadiusMeters ?: preset.matchRadiusMeters
            if (dist <= limit && dist < bestDist) {
                best = preset
                bestDist = dist
            }
        }
        return best
    }

    fun findByNameOrAlias(query: String?): FrenchResortPreset? {
        val norm = normalize(query)
        if (norm.length < 3) return null
        ALL_PRESETS.firstOrNull { preset ->
            normalize(preset.name) == norm ||
                normalize(preset.shortName) == norm ||
                preset.aliases.any { normalize(it) == norm }
        }?.let { return it }

        return ALL_PRESETS.firstOrNull { preset ->
            val pName = normalize(preset.name)
            pName.contains(norm) ||
                norm.contains(normalize(preset.shortName)) ||
                preset.aliases.any { alias ->
                    val na = normalize(alias)
                    na.length >= 4 && (norm.contains(na) || na.contains(norm))
                }
        }
    }

    fun nearestOfficialWebcams(
        latitude: Double,
        longitude: Double,
        maxCount: Int = 4,
        maxRadiusMeters: Double = 60_000.0
    ): List<ResortWebcam> {
        if (!latitude.isFinite() || !longitude.isFinite()) return emptyList()
        return ALL_PRESETS
            .asSequence()
            .filter { it.webcams.isNotEmpty() }
            .map { preset ->
                preset to GeoMath.haversineDistanceMeters(
                    latitude,
                    longitude,
                    preset.latitude,
                    preset.longitude
                )
            }
            .filter { (_, dist) -> dist <= maxRadiusMeters }
            .sortedBy { it.second }
            .flatMap { (preset, _) -> preset.webcams.asSequence() }
            .take(maxCount)
            .toList()
    }

    fun isInFrenchMountains(latitude: Double?, longitude: Double?): Boolean {
        if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite()) {
            return false
        }
        val inFrenchAlps = latitude in 44.0..46.4 && longitude in 5.7..7.3
        val inFrenchPyrenees = latitude in 42.5..43.2 && longitude in -0.6..1.8
        if (!inFrenchAlps && !inFrenchPyrenees) return false
        return nearestResortDistanceMeters(latitude, longitude) <= 85_000.0
    }

    fun nearestResortDistanceMeters(latitude: Double, longitude: Double): Double {
        if (!latitude.isFinite() || !longitude.isFinite()) return Double.POSITIVE_INFINITY
        return ALL_PRESETS.minOf { preset ->
            GeoMath.haversineDistanceMeters(latitude, longitude, preset.latitude, preset.longitude)
        }
    }

    private fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
        val stripped = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                stripped.append(ch.lowercaseChar())
            }
        }
        return stripped.toString()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}

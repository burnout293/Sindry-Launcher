package io.github.burnout293.launcher.apps

import java.text.Normalizer

/** Lower case, without accents. */
fun plain(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).filterNot { it in '\u0300'..'\u036f' }.lowercase()

/**
 * Sorts apps into the default categories, from what is known of them: their package, their
 * name, the category they declare, and what they can do. One app may get several categories.
 */
object AutoCategories {
    // Values of ApplicationInfo.category, repeated here so that this stays testable off the phone.
    const val GAME = 0
    const val AUDIO = 1
    const val VIDEO = 2
    const val IMAGE = 3
    const val SOCIAL = 4
    const val NEWS = 5
    const val MAPS = 6
    const val PRODUCTIVITY = 7

    fun of(pkg: String, label: String, declared: Int, roles: Set<String> = emptySet()): Set<String> {
        val found = LinkedHashSet<String>()
        KNOWN.forEach { (start, ids) -> if (pkg.startsWith(start)) found += ids }
        if (pkg.startsWith("com.google.") || pkg == "com.android.chrome" || pkg == "com.android.vending") found += "google"
        found += roles
        when (declared) {
            GAME -> found += "games"
            AUDIO, VIDEO, IMAGE -> found += "media"
            SOCIAL -> found += "com"
            NEWS -> found += "web"
            MAPS -> found += "travel"
            PRODUCTIVITY -> if (found.isEmpty()) found += "work"
        }
        // A name says less than the rest: only used when nothing else did.
        if ((found - "google").isEmpty()) {
            val words = plain("$label ${pkg.substringAfter('.').replace('.', ' ').replace('_', ' ')}").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
            WORDS.forEach { (id, keys) ->
                if (keys.any { key -> words.any { if (key.length <= 4) it == key else it.startsWith(key) } }) found += id
            }
        }
        if ((found - "google").isEmpty()) found += "tools"
        return found
    }

    private val KNOWN: List<Pair<String, List<String>>> = buildList {
        fun put(ids: String, vararg packages: String) = packages.forEach { add(it to ids.split(' ')) }
        put(
            "com", "com.whatsapp", "org.telegram", "org.thunderdog.challegram", "org.thoughtcrime.securesms", "com.facebook.orca",
            "com.facebook.katana", "com.snapchat", "com.discord", "com.viber", "com.skype", "com.twitter", "com.instagram", "com.zhiliaoapp.musically",
            "com.reddit", "com.linkedin", "com.pinterest", "com.google.android.gm", "com.google.android.apps.messaging", "com.google.android.dialer",
            "com.google.android.contacts", "com.microsoft.office.outlook", "ch.protonmail", "com.yahoo.mobile.client.android.mail", "com.bereal",
            "com.fsck.k9", "net.thunderbird", "com.google.android.apps.tachyon", "us.zoom", "com.microsoft.teams", "com.Slack",
        )
        put("web", "org.mozilla", "com.android.chrome", "com.brave", "com.opera", "com.duckduckgo", "com.microsoft.emmx", "com.vivaldi", "com.qwant", "com.reddit", "com.linkedin", "com.twitter")
        put(
            "media", "com.google.android.youtube", "com.google.android.apps.youtube", "com.google.android.apps.photos", "com.spotify", "deezer.android",
            "com.netflix", "com.amazon.avod", "com.disney", "com.canal", "fr.tf1", "fr.francetv", "tv.molotov", "org.videolan", "com.plexapp", "org.jellyfin",
            "tv.twitch", "com.soundcloud", "com.shazam", "com.audible", "com.amazon.kindle", "com.apple.android.music", "com.qobuz", "com.aspiro.tidal",
            "org.schabi.newpipe", "com.adobe.lrmobile", "com.adobe.psmobile", "com.niksoftware.snapseed", "com.google.android.apps.podcasts",
        )
        put(
            "travel", "com.google.android.apps.maps", "com.waze", "com.citymapper", "fr.sncf", "com.vsct", "com.ratp", "com.blablacar", "com.comuto", "com.ubercab",
            "com.airbnb", "com.booking", "com.tomtom", "app.organicmaps", "net.osmand", "com.sygic", "net.easypark", "com.parkmobile", "com.google.android.projection",
        )
        put("com travel", "com.waze.carpool")
        put(
            "money", "com.paypal", "com.revolut", "de.number26", "com.boursorama", "fr.creditagricole", "net.bnpparibas", "mobi.societegenerale", "fr.lcl", "com.caisseepargne",
            "com.cic_prod", "com.cm_prod", "com.fortuneo", "com.lydia", "com.google.android.apps.walletnfcrel", "fr.banquepopulaire", "com.binance", "com.coinbase",
            "com.traderepublic", "fr.gouv.finances", "com.transferwise", "com.tricount",
        )
        put(
            "shop", "com.amazon.mShop", "fr.leboncoin", "com.vinted", "com.ebay", "com.alibaba", "com.contextlogic", "com.zzkko", "com.einnovation.temu", "com.cdiscount",
            "com.fnac", "com.carrefour", "com.lidl", "com.leclerc", "com.ikea", "com.leroymerlin", "com.decathlon", "com.android.vending", "com.ubercab.eats", "com.deliveroo",
            "com.toogoodtogo", "fr.laposte", "com.mondialrelay", "com.darty", "com.intermarche",
        )
        put(
            "house", "com.philips.lighting", "com.google.android.apps.chromecast", "com.tuya", "com.smartlife", "com.xiaomi.smarthome", "io.homeassistant", "com.netatmo",
            "com.legrand", "com.somfy", "com.ikea.tradfri", "com.tplink", "com.reolink", "com.ring", "com.amazon.dee.app", "com.samsung.android.oneconnect", "com.dyson",
        )
        put(
            "health", "com.google.android.apps.fitness", "com.google.android.apps.healthdata", "fr.doctolib", "fr.cnamts", "com.strava", "com.fitbit", "com.garmin", "com.withings",
            "com.xiaomi.hm", "com.huawei.health", "com.sec.android.app.shealth", "com.heytap.health", "com.myfitnesspal", "app.yuka", "io.yuka", "com.basicfit",
        )
        put(
            "work", "com.google.android.calendar", "com.google.android.keep", "com.google.android.apps.docs", "com.microsoft.office", "com.microsoft.todos", "com.notion", "notion.id",
            "com.todoist", "com.trello", "com.evernote", "com.adobe.reader", "com.microsoft.teams", "com.Slack", "us.zoom", "com.anydesk", "com.teamviewer", "com.google.android.apps.meetings",
        )
        put(
            "tools", "com.google.android.deskclock", "com.google.android.calculator", "com.google.android.documentsui", "com.google.android.apps.nbu.files", "com.google.android.apps.translate",
            "com.google.android.apps.docs", "com.google.android.apps.recorder", "com.google.android.contacts", "com.android.settings", "com.dropbox", "com.nordvpn", "ch.protonvpn", "com.bitwarden",
            "com.x8bit.bitwarden", "com.google.android.apps.authenticator2", "org.kustom", "io.github.burnout293.wallpapers",
        )
    }

    private val WORDS: List<Pair<String, List<String>>> = listOf(
        "com" to "message messag chat mail email courriel telephone phone dialer contact sms mms reseau social messenger".split(' '),
        "media" to "photo galerie gallery camera appareil video music musique audio radio podcast player lecteur film cinema stream image livre ebook book".split(' '),
        "web" to "browser navigateur internet web news actualite journal presse info infos".split(' '),
        "money" to "banque bank banking credit wallet portefeuille compte budget depense impot assurance crypto bourse finance paiement".split(' '),
        "travel" to "navigation gps carte maps train metro bus tram voyage hotel avion parking taxi velo itineraire trafic radar trajet".split(' '),
        "work" to "agenda calendar calendrier note notes docs document office pdf scanner tache task bureau travail projet".split(' '),
        "shop" to "shop shopping boutique achat magasin market store course courses livraison colis promo marche drive".split(' '),
        "house" to "maison home domotique lampe light lights thermostat alarme camera connecte smart remote telecommande electricite".split(' '),
        "health" to "sante health medecin docteur pharmacie sport fitness course running sommeil sleep regime mutuelle meditation".split(' '),
        "games" to "game games jeu jeux puzzle quiz casino poker solitaire".split(' '),
        "tools" to "calculatrice calculator horloge clock boussole compass meteo weather fichier files manager gestionnaire enregistreur recorder traduction translate parametre settings vpn authenticator niveau".split(' '),
    )
}

package io.github.axon05.gleisbuch.app.data

import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl

/** Erfundene Antworten im Format der Träwelling-API für den [DemoMode]. Personen und Fahrten gibt es nicht, die Bahnhöfe schon. */
class DemoData(private val german: Boolean) {
    private class Person(val id: Int, val handle: String, val name: String, val bio: String, val km: Int, val points: Int, val minutes: Int, val following: Boolean, val follower: Boolean)

    private class Route(val line: String, val category: String, val number: Int, val operator: String, val km: Int, val color: String?, vararg val stops: Pair<String, Int>)

    private class Ride(
        val id: Int, val person: Int, val route: String, val start: Int, val from: Int, val to: Int, val text: String?, val likes: Int,
        val liked: Boolean = false, val late: Int = 0, val tags: Map<String, String> = emptyMap(),
    )

    private val now = Clock.System.now()
    private fun at(minutes: Int) = (now + minutes.minutes).toString()
    private fun t(de: String, en: String) = if (german) de else en

    private val people = listOf(
        Person(1, ME, ME_NAME, t("Fensterplatz, immer.", "Window seat, always."), 48_213, 612, 41_220, following = false, follower = false),
        Person(2, "jonte.unterwegs", "Jonte Feldkamp", t("Sammelt Endstationen.", "Collecting termini."), 21_940, 233, 24_104, following = true, follower = true),
        Person(3, "mira_faehrt", "Mira Sonnleitner", t("Berge, Seen, Regionalbahn.", "Mountains, lakes, regional trains."), 13_377, 148, 17_350, following = true, follower = true),
        Person(4, "tarek.gleis7", "Tarek Winterberg", t("Pendler mit Kaffee.", "Commuter with coffee."), 35_102, 420, 30_020, following = true, follower = false),
        Person(5, "noa.im.nachtzug", "Noa Lindqvist", t("Am liebsten über Nacht.", "Overnight if possible."), 62_550, 701, 50_410, following = false, follower = true),
        Person(6, "lene.linie11", "Lene Achterberg", t("Am Rhein entlang, jeden Tag.", "Along the Rhine, every day."), 18_640, 205, 21_300, following = true, follower = false),
    )

    private val routes = mapOf(
        "ice" to Route("ICE 847", "nationalExpress", 847, "DB Fernverkehr AG", 570, null, "Köln Hbf" to 0, "Düsseldorf Hbf" to 24, "Duisburg Hbf" to 39, "Essen Hbf" to 51,
            "Bochum Hbf" to 62, "Hamm (Westf) Hbf" to 91, "Bielefeld Hbf" to 118, "Hannover Hbf" to 168, "Berlin-Spandau" to 258, "Berlin Hbf" to 270),
        "rhein" to Route("RE 5", "regional", 28519, "National Express", 186, null, "Köln Hbf" to 0, "Bonn Hbf" to 20, "Remagen" to 34, "Andernach" to 46, "Koblenz Hbf" to 58, "Mainz Hbf" to 110),
        "baden" to Route("ICE 275", "nationalExpress", 275, "DB Fernverkehr AG", 136, null, "Karlsruhe Hbf" to 0, "Baden-Baden" to 16, "Offenburg" to 33, "Freiburg (Breisgau) Hbf" to 64),
        "hafen" to Route("S1", "suburban", 37120, "S-Bahn Hamburg", 6, "#31962B", "Hamburg Hbf" to 0, "Hamburg Landungsbrücken" to 7, "Hamburg-Altona" to 12),
        "faehre" to Route("62", "ferry", 62014, "HADAG", 9, "#009DD1", "Landungsbrücken" to 0, "Altona (Fischmarkt)" to 5, "Dockland (Fischereihafen)" to 9, "Neumühlen/Övelgönne" to 14, "Bubendey-Ufer" to 19, "Finkenwerder" to 28),
        "s7" to Route("S7", "suburban", 7114, "S-Bahn Berlin", 26, "#816DA6", "Berlin Hbf" to 0, "Berlin-Wannsee" to 30, "Potsdam Hbf" to 38),
        "u6" to Route("U6", "subway", 6051, "MVG", 15, "#0472B3", "München, Marienplatz" to 0, "München, Münchner Freiheit" to 6, "München, Fröttmaning" to 16, "Garching" to 24),
        "m41" to Route("M41", "bus", 4132, "BVG", 7, "#A5027D", "Berlin Hbf" to 0, "Berlin, Potsdamer Platz" to 9, "Berlin, Hermannplatz" to 27),
        "alpen" to Route("RB 6", "regional", 59457, "DB Regio Bayern", 101, null, "München Hbf" to 0, "Murnau" to 55, "Garmisch-Partenkirchen" to 82),
        "ubahn" to Route("U3", "subway", 30311, "Hamburger Hochbahn", 9, "#FFDD00", "Hamburg Hbf" to 0, "Hamburg Landungsbrücken" to 8, "Hamburg, Schlump" to 17),
        "s11" to Route("S 11", "suburban", 802, "DB Regio NRW", 39, null, "Köln Hbf" to 0, "Düsseldorf Hbf" to 48),
        "re1" to Route("RE 1", "regionalExp", 803, "National Express", 150, null, "Köln Hbf" to 0, "Köln Messe/Deutz" to 3, "Köln-Mülheim" to 8, "Leverkusen Mitte" to 14, "Düsseldorf-Benrath" to 25, "Düsseldorf Hbf" to 34,
            "Düsseldorf Flughafen" to 40, "Duisburg Hbf" to 49, "Mülheim (Ruhr) Hbf" to 56, "Essen Hbf" to 63, "Bochum Hbf" to 74, "Hamm (Westf) Hbf" to 116),
        "sued" to Route("ICE 523", "nationalExpress", 804, "DB Fernverkehr AG", 610, null, "Köln Hbf" to 0, "Siegburg/Bonn" to 16, "Frankfurt (Main) Flughafen Fernbahnhof" to 63, "Frankfurt (Main) Hbf" to 76, "Würzburg Hbf" to 150, "Nürnberg Hbf" to 207, "München Hbf" to 276),
        "rb48" to Route("RB 48", "regional", 805, "National Express", 34, null, "Köln Hbf" to 0, "Bonn Hbf" to 29),
        "s6" to Route("S 6", "suburban", 806, "DB Regio NRW", 82, null, "Köln Hbf" to 0, "Düsseldorf Hbf" to 52, "Essen Hbf" to 101),
        "main" to Route("ICE 1559", "nationalExpress", 807, "DB Fernverkehr AG", 590, null, "Köln Hbf" to 0, "Frankfurt (Main) Hbf" to 68, "Erfurt Hbf" to 201, "Leipzig Hbf" to 245),
        "ost" to Route("ICE 1559", "nationalExpress", 1559, "DB Fernverkehr AG", 396, null, "Frankfurt (Main) Hbf" to 0, "Erfurt Hbf" to 128, "Leipzig Hbf" to 172),
    )

    private val rides = listOf(
        Ride(101, 0, "re1", -9, 0, 9, t("Einmal quer durchs Revier.", "Right across the Ruhr."), 7, late = 3, tags = mapOf("trwl:locomotive_class" to "462", "trwl:wagon" to "2", "trwl:seat" to "61")),
        Ride(103, 2, "sued", -19, 0, 3, t("Zum Abendessen am Main.", "Dinner by the river Main."), 12, liked = true, tags = mapOf("trwl:locomotive_class" to "403")),
        Ride(102, 5, "re1", -9, 0, 5, t("Nach Hause.", "Heading home."), 3, liked = true, late = 3),
        Ride(104, 1, "faehre", -33, 0, 5, t("Wind von vorn.", "Wind in my face."), 2),
        Ride(113, 3, "s7", -47, 0, 2, null, 3),
        Ride(114, 4, "u6", -56, 0, 3, null, 1),
        Ride(115, 3, "m41", -208, 0, 2, t("Der Klassiker.", "The classic."), 4, liked = true),
        Ride(105, 4, "baden", -290, 0, 3, t("Pünktlich auf die Minute.", "On time to the minute."), 9, liked = true, tags = mapOf("trwl:locomotive_class" to "412")),
        Ride(106, 1, "rhein", -330, 0, 5, t("Rheintal bei Sonne: links sitzen!", "Rhine valley in the sun: sit on the left!"), 15, liked = true, late = 2),
        Ride(107, 0, "ost", -1_500, 0, 2, null, 5, late = 6, tags = mapOf("trwl:locomotive_class" to "412")),
        Ride(108, 0, "rhein", -2_900, 0, 4, t("Feierabend mit Aussicht.", "End of the working day, with a view."), 8),
        Ride(109, 0, "hafen", -4_400, 0, 1, null, 4),
        Ride(110, 0, "alpen", -5_900, 0, 2, t("Wandern!", "Hiking!"), 11),
        Ride(111, 0, "baden", -8_700, 0, 3, null, 6),
        Ride(112, 0, "ice", -11_600, 0, 7, null, 3),
    )

    /** Die Antwort auf GET [url], als JSON-Text. Unbekannte Listen sind leer. */
    fun answer(url: HttpUrl): String {
        val path = url.pathSegments.dropWhile { it == "api" || it == "v1" || it == "v2" }.filter { it.isNotEmpty() }
        val first = (url.queryParameter("page")?.toIntOrNull() ?: 1) == 1
        val p = path.joinToString("/")
        fun last() = path.last()
        return when {
            p == "dashboard" -> page(if (first && !DemoMode.empty) (made + rides).map(::status) else emptyList())
            p == "user/statuses/active" -> data(status(rides[0]))
            p == "settings/profile" -> data(settings())
            p == "notifications/unread/count" -> data(JsonPrimitive(3))
            p == "notifications" && DemoMode.notes == "none" -> page(emptyList())
            p == "notifications" && DemoMode.notes == "many" -> if (url.queryParameter("cursor") == null) page(many(), "https://demo.invalid/api/v2/notifications?cursor=alt") else page(older())
            p == "notifications" -> page(if (first) notifications() else emptyList())
            p == "user/self/follow-requests" && DemoMode.notes == "many" -> page(listOf(people[4], guests[6]).map(::user))
            path[0] == "stopovers" -> data(buildJsonObject { ride(path[1])?.let { put(path[1], stops(it)) } })
            path[0] == "polyline" -> data(line(ride(path[1].toInt())))
            p == "trains/trip" -> data(departureTrip(url.queryParameter("hafasTripId").orEmpty()))
            path[0] == "trips" -> data(list(rides.filter { trip(it) == path[1] }.map(::status)))
            path[0] == "status" && last() == "likes" -> data(list(listOf(1, 2, 5).map { user(people[it]) }))
            path[0] == "status" -> data(status(ride(path[1].toInt())))
            p == "trains/station/nearby" -> data(station("Köln Hbf"))
            p == "trains/station/history" || p.startsWith("trains/station/autocomplete") || p == "stations" ->
                data(list(listOf("Köln Hbf", "Bonn Hbf", "Hamburg Hbf", "Koblenz Hbf").map(::station)))
            path[0] == "station" -> departures(places.keys.elementAtOrNull(path[1].toInt() - 1) ?: "Köln Hbf")
            p.startsWith("user/search") -> {
                // Nur wer passt, wie bei Träwelling.
                val asked = java.net.URLDecoder.decode(p.removePrefix("user/search").trim('/'), "UTF-8")
                page(if (first) people.drop(1).filter { it.name.contains(asked, true) || it.handle.contains(asked, true) }.map(::user) else emptyList())
            }
            // Wie bei Träwelling: Mitnehmen darf man nur, wem man gegenseitig folgt.
            p == "user/self/trusted-by" -> data(list(people.filter { it.following && it.follower }.map { buildJsonObject { put("user", light(it)) } }))
            path[0] == "user" && last() == "followers" -> page(if (first) people.filter { it.follower }.map(::user) else emptyList())
            path[0] == "user" && last() == "followings" -> page(if (first) people.filter { it.following }.map(::user) else emptyList())
            path[0] == "user" && last() == "statuses" -> page(if (first) rides.filter { people[it.person].handle.equals(path[1], true) }.map(::status) else emptyList())
            path[0] == "user" && path.size == 2 -> data(user((people + guests).firstOrNull { it.handle.equals(path[1], true) } ?: people[0]))
            p == "tags/suggestions" -> data(buildJsonArray { mapOf("trwl:locomotive_class" to "407", "trwl:seat" to "61").forEach { (k, v) -> addJsonObject { put("key", k); put("value", v); put("source", "recent") } } })
            else -> page(emptyList())
        }
    }

    private fun data(e: JsonElement) = buildJsonObject { put("data", e) }.toString()
    private fun page(items: List<JsonElement>, next: String? = null) = buildJsonObject { put("data", list(items)); putJsonObject("links") { if (next != null) put("next", next) } }.toString()
    private fun list(items: List<JsonElement>) = buildJsonArray { items.forEach(::add) }

    private fun ride(id: Int) = (made + rides).firstOrNull { it.id == id } ?: rides[0]
    private fun ride(trip: String) = (made + rides).firstOrNull { trip(it) == trip }
    private fun trip(r: Ride) = "demo-${r.route}-${-r.start}"

    private fun station(name: String): JsonObject = buildJsonObject {
        val (lat, lon) = places.getValue(name)
        put("id", places.keys.indexOf(name) + 1); put("name", name); put("latitude", lat); put("longitude", lon)
    }

    private fun light(p: Person) = buildJsonObject { put("id", p.id); put("username", p.handle); put("displayName", p.name); put("profilePicture", picture(p)) }

    private fun picture(p: Person) = "https://demo.invalid/avatars/${p.id}.webp"

    private fun user(p: Person) = buildJsonObject {
        put("id", p.id); put("username", p.handle); put("displayName", p.name); put("bio", p.bio); put("profilePicture", picture(p))
        put("totalDistance", p.km * 1_000); put("totalDuration", p.minutes); put("points", p.points)
        put("following", p.following); put("followedBy", p.follower)
    }

    /** Geänderte Einstellungen, bis die App beendet wird. */
    private var changed = JsonObject(emptyMap())

    /** Die Antwort auf PUT settings/profile: die Einstellungen mit der Änderung [json]. */
    fun change(json: String): String {
        changed = JsonObject(changed + Json.decodeFromString<JsonObject>(json))
        return data(settings())
    }

    private fun settings() = JsonObject(defaults() + changed)

    private fun defaults() = buildJsonObject {
        put("username", people[0].handle); put("displayName", people[0].name); put("profilePicture", picture(people[0])); put("profilePictureSet", true); put("bio", people[0].bio); put("defaultStatusVisibility", 0); put("friendCheckin", "friends")
    }

    /** Alle Halte; die Verspätung beginnt am dritten, wie im echten Leben ohne Durchsage. */
    private fun stops(r: Ride) = buildJsonArray {
        routes.getValue(r.route).stops.forEachIndexed { i, (name, minute) ->
            val late = if (i >= 2) r.late else 0
            val arrival = r.start + minute - if (i == 0) 0 else 1
            addJsonObject {
                put("id", i + 1); put("station", station(name)); put("platform", "${2 + i % 7}")
                put("arrivalPlanned", at(arrival)); put("arrivalReal", at(arrival + late))
                put("departurePlanned", at(r.start + minute)); put("departureReal", at(r.start + minute + late))
            }
        }
    }

    private fun status(r: Ride): JsonObject = buildJsonObject {
        val route = routes.getValue(r.route)
        val length = route.stops[r.to].second - route.stops[r.from].second
        val km = route.km * length / route.stops.last().second
        val all = stops(r)
        put("id", r.id); put("uuid", "demo-${r.id}"); put("body", r.text); put("likes", r.likes); put("liked", r.liked); put("createdAt", at(r.start - 3))
        put("user", light(people[r.person]))
        putJsonArray("tags") { r.tags.forEach { (k, v) -> addJsonObject { put("key", k); put("value", v) } } }
        putJsonObject("checkin") {
            put("tripUuid", trip(r)); put("hafasId", trip(r)); put("category", route.category); put("lineName", route.line); put("journeyNumber", route.number); put("routeColor", route.color)
            put("distance", km * 1_000); put("duration", length); put("points", 12 + km / 9)
            put("origin", all[r.from]); put("destination", all[r.to]); putJsonObject("operator") { put("name", route.operator) }
        }
    }

    private fun line(r: Ride) = buildJsonObject {
        put("type", "FeatureCollection")
        putJsonArray("features") {
            addJsonObject {
                put("type", "Feature"); putJsonObject("properties") {}
                putJsonObject("geometry") {
                    put("type", "LineString")
                    putJsonArray("coordinates") { routes.getValue(r.route).stops.slice(r.from..r.to).forEach { (name, _) -> val (lat, lon) = places.getValue(name); addJsonArray { add(lon); add(lat) } } }
                }
            }
        }
    }

    /** Von Hand eingecheckt, bis die App beendet wird. */
    private val made = mutableListOf<Ride>()

    /** Die Fahrten der Abfahrtstafel: Strecke und Minuten bis zur Abfahrt. */
    private val board = listOf("re1" to 4, "rhein" to 7, "s11" to 9, "ice" to 13, "sued" to 18, "rb48" to 22, "s6" to 24, "main" to 31)

    private fun boardRide(trip: String): Ride {
        val (route, minutes) = board[trip.removePrefix("demo-departure-").toIntOrNull()?.coerceIn(board.indices) ?: 0]
        return Ride(900 + made.size, 0, route, minutes, 0, routes.getValue(route).stops.lastIndex, null, 0)
    }

    private fun departureTrip(trip: String): JsonObject {
        val r = boardRide(trip)
        val route = routes.getValue(r.route)
        return buildJsonObject {
            put("id", 1); put("tripId", trip); put("category", route.category); put("lineName", route.line); put("journeyNumber", route.number)
            put("origin", station(route.stops.first().first)); put("destination", station(route.stops.last().first)); putJsonObject("operator") { put("name", route.operator) }
            put("stopovers", stops(r))
        }
    }

    /** Die Antwort auf POST trains/checkin: eine erfundene Fahrt, die danach oben im Feed steht. */
    fun checkin(json: String): String {
        val request = Json.decodeFromString<JsonObject>(json)
        fun text(key: String) = (request[key] as? JsonPrimitive)?.content.orEmpty()
        val r = boardRide(text("tripId"))
        val names = routes.getValue(r.route).stops.map { places.keys.indexOf(it.first) + 1 }
        val from = names.indexOf(text("start").toIntOrNull()).coerceAtLeast(0)
        val to = names.indexOf(text("destination").toIntOrNull()).takeIf { it > from } ?: names.lastIndex
        val mine = Ride(r.id, 0, r.route, r.start, from, to, text("body").ifBlank { null }, 0)
        made.add(0, mine)
        val status = status(mine)
        return data(buildJsonObject {
            put("status", status)
            putJsonObject("points") { put("points", status.getValue("checkin").jsonObject.getValue("points")); putJsonObject("calculation") { put("reason", 0) } }
            putJsonArray("alsoOnThisConnection") { add(status(Ride(899, 5, r.route, r.start, from, to, null, 0))) }
        })
    }

    private fun departures(name: String) = buildJsonObject {
        putJsonArray("data") {
            departure(name, 0, "RE 1", "regionalExp", "Hamm (Westf) Hbf", 4, 3)
            departure(name, 1, "RE 5", "regional", "Koblenz Hbf", 7, 0)
            departure(name, 2, "S 11", "suburban", "Düsseldorf Hbf", 9, 1)
            departure(name, 3, "ICE 847", "nationalExpress", "Berlin Hbf", 13, 0)
            departure(name, 4, "ICE 523", "nationalExpress", "München Hbf", 18, 0)
            departure(name, 5, "RB 48", "regional", "Bonn Hbf", 22, 5)
            departure(name, 6, "S 6", "suburban", "Essen Hbf", 24, 0)
            departure(name, 7, "ICE 1559", "nationalExpress", "Leipzig Hbf", 31, 0)
        }
        putJsonObject("meta") { put("station", station(name)); putJsonObject("times") { put("now", at(0)); put("prev", at(-15)); put("next", at(35)) } }
    }.toString()

    private fun JsonArrayBuilder.departure(at: String, i: Int, line: String, product: String, to: String, minutes: Int, late: Int) = addJsonObject {
        put("tripId", "demo-departure-$i"); put("when", at(minutes + late)); put("plannedWhen", at(minutes)); put("platform", "${i + 2}"); put("plannedPlatform", "${i + 2}"); put("direction", to)
        putJsonObject("line") { put("name", line); put("fahrtNr", "${800 + i}"); put("product", product) }
        put("station", station(at))
    }

    private fun notifications() = listOf(
        note(1, "StatusLiked", "liker", people[1], -6), note(2, "StatusLiked", "liker", people[2], -24),
        note(6, "UserJoinedConnection", "user", people[3], -31),
        note(5, "StatusLiked", "liker", people[4], -95, line = "S 11", from = "Köln Hbf", to = "Düsseldorf Hbf", status = 105),
        note(3, "UserFollowed", "follower", people[4], -130), note(4, "UserFollowed", "follower", people[1], -1_500, read = true),
    )

    /** Weitere erfundene Reisende, nur für volle Benachrichtigungen. */
    private val guests by lazy {
        listOf("Ida Fahrenholz", "Bela Kranich", "Smilla Tann", "Oskar Rautenberg", "Juna Weidlich", "Piet Anders", "Maximiliane-Henriette von Hohenfels-Wernersroda")
            .mapIndexed { i, n -> Person(20 + i, n.lowercase().filter { it in 'a'..'z' }.take(18), n, "", 900, 40, 1_000, following = false, follower = false) }
    }

    private fun many() = (people.drop(1).take(3) + guests.take(5)).mapIndexed { i, p -> note(100 + i, "StatusLiked", "liker", p, -4 - 3 * i) } + listOf(
        note(120, "UserMentioned", "creator", people[2], -50, line = "RB 6", from = "München Hbf", to = "Garmisch-Partenkirchen", status = 102),
        note(121, "YouHaveBeenCheckedIn", "user", people[1], -70, line = "S 11", from = "Köln Hbf", to = "Düsseldorf Hbf", status = 105),
        note(122, "StatusLiked", "liker", guests[6], -80, line = "RE 1", from = "Hamm (Westf) Hbf", to = "Frankfurt (Main) Flughafen Regionalbahnhof", status = 104),
        buildJsonObject {
            put("id", "demo-123"); put("type", "EventSuggestionProcessed"); put("createdAt", at(-200))
            put("lead", t("Dein Vorschlag wurde angenommen", "Your suggestion was accepted")); put("notice", t("„Dampftage Köln“ steht jetzt bei Träwelling.", "“Cologne Steam Days” is now on Träwelling."))
        },
        note(124, "FollowRequestApproved", "user", people[3], -300), note(125, "UserFollowed", "follower", people[4], -1_500, read = true),
    )

    private fun older() = (0..9).map { note(200 + it, "StatusLiked", "liker", people[1 + it % 4], -3_000 - 700 * it, read = true, line = listOf("RE 5", "S 11", "U6")[it % 3], status = 101 + it) }

    private fun note(id: Int, type: String, role: String, who: Person, minutes: Int, read: Boolean = false, line: String = "RE 1", from: String = "Köln Hbf", to: String = "Essen Hbf", status: Int = 101) = buildJsonObject {
        put("id", "demo-$id"); put("type", type); put("lead", who.name); put("createdAt", at(minutes)); if (read) put("readAt", at(minutes))
        putJsonObject("data") {
            putJsonObject(role) { put("id", who.id); put("username", who.handle); put("name", who.name) }
            putJsonObject("status") { put("id", status) }
            putJsonObject("trip") { put("lineName", line); putJsonObject("origin") { put("name", from) }; putJsonObject("destination") { put("name", to) } }
        }
    }

    companion object {
        const val ME = "robin.faehrt.mit"
        const val ME_NAME = "Robin Morgenstern"

        private val places = linkedMapOf(
            "Köln Hbf" to (50.9430 to 6.9589), "Düsseldorf Hbf" to (51.2200 to 6.7942), "Duisburg Hbf" to (51.4299 to 6.7756), "Essen Hbf" to (51.4513 to 7.0140),
            "Bochum Hbf" to (51.4788 to 7.2230), "Hamm (Westf) Hbf" to (51.6783 to 7.8078), "Bielefeld Hbf" to (52.0292 to 8.5325), "Hannover Hbf" to (52.3768 to 9.7410),
            "Berlin-Spandau" to (52.5345 to 13.1975), "Berlin Hbf" to (52.5251 to 13.3694), "Bonn Hbf" to (50.7320 to 7.0970), "Remagen" to (50.5772 to 7.2297),
            "Andernach" to (50.4345 to 7.4046), "Koblenz Hbf" to (50.3508 to 7.5890), "Mainz Hbf" to (50.0012 to 8.2590), "Frankfurt (Main) Hbf" to (50.1070 to 8.6630),
            "Karlsruhe Hbf" to (48.9935 to 8.4021), "Baden-Baden" to (48.7903 to 8.1908), "Offenburg" to (48.4765 to 7.9469), "Freiburg (Breisgau) Hbf" to (47.9977 to 7.8414),
            "Hamburg Hbf" to (53.5530 to 10.0067), "Hamburg Landungsbrücken" to (53.5458 to 9.9710), "Hamburg-Altona" to (53.5520 to 9.9352),
            "Garmisch-Partenkirchen" to (47.4913 to 11.0967), "Murnau" to (47.6793 to 11.1950), "München Hbf" to (48.1402 to 11.5583), "Leipzig Hbf" to (51.3455 to 12.3821), "Erfurt Hbf" to (50.9726 to 11.0381),
            "Hamburg, Schlump" to (53.5676 to 9.9700),
            "Köln Messe/Deutz" to (50.9409 to 6.9750), "Köln-Mülheim" to (50.9580 to 7.0137), "Leverkusen Mitte" to (51.0335 to 6.9900), "Düsseldorf-Benrath" to (51.1622 to 6.8792), "Düsseldorf Flughafen" to (51.2920 to 6.7868), "Mülheim (Ruhr) Hbf" to (51.4316 to 6.8866),
            "Siegburg/Bonn" to (50.7939 to 7.2030), "Frankfurt (Main) Flughafen Fernbahnhof" to (50.0530 to 8.5700), "Würzburg Hbf" to (49.8018 to 9.9357), "Nürnberg Hbf" to (49.4456 to 11.0825),
            "Landungsbrücken" to (53.5455 to 9.9690), "Altona (Fischmarkt)" to (53.5441 to 9.9510), "Dockland (Fischereihafen)" to (53.5437 to 9.9345), "Neumühlen/Övelgönne" to (53.5437 to 9.9155), "Bubendey-Ufer" to (53.5400 to 9.9040), "Finkenwerder" to (53.5372 to 9.8760),
            "Berlin-Wannsee" to (52.4214 to 13.1793), "Potsdam Hbf" to (52.3917 to 13.0668), "Berlin, Potsdamer Platz" to (52.5096 to 13.3760), "Berlin, Hermannplatz" to (52.4870 to 13.4247),
            "München, Marienplatz" to (48.1372 to 11.5755), "München, Münchner Freiheit" to (48.1619 to 11.5861), "München, Fröttmaning" to (48.2118 to 11.6170), "Garching" to (48.2495 to 11.6525),
        )
    }
}

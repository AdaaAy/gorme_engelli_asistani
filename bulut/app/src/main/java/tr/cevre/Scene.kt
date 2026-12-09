package tr.cevre

import kotlinx.serialization.json.*
import java.util.Locale

const val VERSION = "2"
enum class Mode(val revision: String, val ttl: Long) {
    SINGLE("hızlı", 20_000), AUTO("hızlı", 8_000),
    SPATIAL("mekân", 45_000), DESCRIBE("betimle", 45_000),
    SEARCH("ara", 45_000), QUESTION("soru", 45_000)
}
data class Point(val y:Int, val x:Int) {
    val zone get() = when { x < 333 -> "solda"; x > 666 -> "sağda"; else -> "ortada" }
}
data class Box(val top: Int, val left: Int, val bottom: Int, val right: Int) {
    val x get() = (left + right) / 2
    val y get() = (top + bottom) / 2
    val zone get() = when { x < 333 -> "solda"; x > 666 -> "sağda"; else -> "ortada" }
}
enum class Relation(val phrase: String, val weight: Int) {
    ground("zemin değişikliği olabilir", 5),
    overhead("yukarıdan sarkıyor olabilir", 5),
    path("geçişi daraltıyor olabilir", 4),
    other("", 0)
}
data class Finding(val name: String, val relation: Relation, val uncertain: Boolean, val box: Box?,
                   val point: Point? = null, val placement: String = "unknown", val spatial:SpatialRole? = null) {
    val anchor get() = point ?: box?.let { Point(it.y,it.x) }
    val distanceMeters: Double? get() = null
    val score get() = relation.weight + (if (anchor?.zone == "ortada") 2 else 0) - (if (uncertain) 1 else 0)
    fun brief():String {
        val place = anchor?.zone?.let { " $it" } ?: ""
        val hint = when(relation) {
            Relation.ground -> " Olası seviye farkı."
            Relation.overhead -> " Sarkıyor olabilir."
            Relation.path -> " Olası engel."
            Relation.other -> ""
        }
        return "Karede$place $name" + (if (uncertain) " olabilir." else ".") + hint
    }
    fun message(): String {
        val place = anchor?.zone?.let { " $it" } ?: ""
        val noun = if (uncertain) "$name benzeri bir şekil" else name
        return "Karede$place $noun görülüyor" +
            if (relation == Relation.other) "." else ", ${relation.phrase}."
    }
}
data class Scene(val clear: Boolean, val text: String, val items: List<Finding>)

// Reject malformed required fields. Missing or malformed geometry never implies a location.
object SceneParser {
    private val unsafe = Regex(
        """güvenli|emniyetli|tehlikesiz|sorunsuz|risksiz|engelsiz|geçilebil|geçebilir|yürüyebil|ilerleyebil|devam ed|yol açık|yol boş|engel yok|tehlike yok|metre|\b\d+\s*(?:m|cm|km)\b|(?<![\p{L}\p{M}\p{N}_])(?:geç|git|yürü|ilerle|dön|dur|atla|çık|in|bekle|geçin|gidin|yürüyün|ilerleyin|dönün|durun|atlayın|çıkın|inin|bekleyin)(?![\p{L}\p{M}\p{N}_])""")
    private fun JsonObject.str(k: String): String = getValue(k).jsonPrimitive.let {
        require(it.isString)
        it.content.trim()
    }
    internal fun checked(s: String, limit: Int): String {
        require(s.length in 1..limit && !s.any { it.isISOControl() || it.category == CharCategory.FORMAT })
        if (unsafe.containsMatchIn(s.lowercase(Locale.forLanguageTag("tr")))) throw Issue(Fault.FILTER)
        return s
    }
    internal fun box(raw: JsonElement?): Box? {
        val a = raw as? JsonArray ?: return null
        if (a.size != 4) return null
        val v = a.map {
            val p = it as? JsonPrimitive ?: return null
            if (p.isString) return null
            p.intOrNull?.takeIf { n -> n in 0..1000 } ?: return null
        }
        return Box(v[0],v[1],v[2],v[3]).takeIf { it.left < it.right && it.top < it.bottom }
    }
    fun parse(body: String): Scene {
        val obj = Json.parseToJsonElement(body).jsonObject
        if (obj["version"] == JsonPrimitive("3")) return SpatialPrompt.parse(obj)
        require(obj.keys.all { it in setOf("version","summary","visibility","objects","turn") })
        require(obj.str("version") == VERSION)
        val visibility = obj.str("visibility")
        require(visibility in setOf("good","poor"))
        val items = obj.getValue("objects").jsonArray
        require(items.size <= 10)
        require(visibility != "poor" || items.isEmpty())
        val desc = checked(obj.str("summary"), 520)
        return Scene(visibility == "good", desc, items.map {
            val item = it.jsonObject
            require(item.keys.all { k -> k in setOf("name","relation","placement","uncertain","box","point") })
            val uncertain = item.getValue("uncertain").jsonPrimitive
            require(!uncertain.isString)
            val name = checked(item.str("name"), 48)
            require(name.all { c -> c.isLetterOrDigit() || c in " -'" })
            val b = box(item["box"])
            val p = (item["point"] as? JsonArray)?.takeIf { a -> a.size == 2 }?.let { a ->
                fun coord(i:Int) = (a[i] as? JsonPrimitive)?.takeUnless { n -> n.isString }
                    ?.intOrNull?.takeIf { n -> n in 0..1000 }
                val y = coord(0)
                val x = coord(1)
                if (y != null && x != null && (b == null || (y in b.top..b.bottom && x in b.left..b.right)))
                    Point(y,x) else null
            }
            val placement = item.str("placement")
            require(placement in setOf("surface","above","region","unknown"))
            Finding(name,Relation.valueOf(item.str("relation")),uncertain.boolean,b,p,placement)
        })
    }
}

// Retain only announced findings still present. Match one-to-one to the announced
// position so gradual drift eventually counts, but boundary jitter does not.
class NotificationPolicy {
    private var heard = listOf<Finding>()
    private var special: String? = null
    private fun distance(a: Finding,b: Finding): Int {
        if (!a.name.equals(b.name,true) || a.relation != b.relation || a.placement != b.placement ||
            (a.uncertain && !b.uncertain)) return Int.MAX_VALUE
        val x = a.anchor
        val y = b.anchor
        if (x == null || y == null) return if (x == y) 0 else Int.MAX_VALUE
        val delta = maxOf(kotlin.math.abs(x.x-y.x),kotlin.math.abs(x.y-y.y))
        return if (delta < 150 && (x.zone == y.zone || kotlin.math.abs(x.x-y.x) < 45))
            delta else Int.MAX_VALUE
    }
    fun choose(scene: Scene, mode: Mode): String? {
        if (scene.clear && mode !in listOf(Mode.SINGLE, Mode.AUTO))
            return "Çekilen kareye göre, ${scene.text}"
        val marker = when {
            !scene.clear -> "Görüntü yeterince net değil. Çevre değerlendirilemedi."
            scene.items.isEmpty() -> "Bu karede belirgin bir nesne seçilemedi."
            else -> null
        }
        val last = special
        special = marker
        if (marker != null) {
            heard = emptyList()
            return marker.takeUnless { it == last }
        }
        val available = scene.items.distinct().sortedByDescending { it.score }.toMutableList()
        val retained = heard.filter { old ->
            val match = available.minByOrNull { distance(old,it) }
            match != null && distance(old,match) != Int.MAX_VALUE && available.remove(match)
        }
        val choice = available.firstOrNull { it.relation != Relation.other } ?:
            available.firstOrNull().takeIf { scene.items.none { it.relation != Relation.other } }
        heard = retained + listOfNotNull(choice)
        return if (mode == Mode.AUTO) choice?.brief() else choice?.message()
    }
}

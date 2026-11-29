import com.mongodb.client.MongoClients
import com.mongodb.client.MongoCollection
import com.mongodb.client.model.Filters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.bson.Document
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.regex.Pattern

private const val mongoUri = "mongodb://localhost:27017"
private const val databaseName = "universities"
private const val collectionName = "catalog"

private val json = Json { ignoreUnknownKeys = true }

@Serializable
data class University(
    val name: String,
    val country: String,
    @SerialName("alpha_two_code") val alphaTwoCode: String? = null,
    @SerialName("state-province") val stateProvince: String? = null,
    val domains: List<String> = emptyList(),
    @SerialName("web_pages") val webPages: List<String> = emptyList(),
)

fun main() {
    println("Каталог вузов")
    print("Страна (например, Russian Federation): ")
    val country = readln().trim()
    if (country.isEmpty()) {
        println("Страна не задана")
        return
    }

    val universities = fetchUniversities(country)
    MongoClients.create(mongoUri).use { client ->
        val collection = client.getDatabase(databaseName).getCollection(collectionName)
        saveUniversities(collection, country, universities)
        println("Сохранено в MongoDB: ${universities.size}")

        print("Часть названия для поиска: ")
        val query = readln().trim()
        val found = searchByName(collection, country, query)
        if (found.isEmpty()) {
            println("Ничего не найдено")
            return
        }
        println("Найдено: ${found.size}")
        found.forEach { university ->
            val site = university.webPages.firstOrNull().orEmpty()
            println("${university.name} — $site")
        }
    }
}

fun fetchUniversities(country: String): List<University> {
    val encodedCountry = URLEncoder.encode(country, Charsets.UTF_8)
    val request = HttpRequest.newBuilder()
        .uri(URI.create("http://universities.hipolabs.com/search?country=$encodedCountry"))
        .timeout(Duration.ofSeconds(20))
        .GET()
        .build()
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
    var lastError = "сервис вузов не ответил"
    repeat(3) { attempt ->
        try {
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() == 200) {
                return json.decodeFromString(response.body())
            }
            lastError = "сервис вузов ответил кодом ${response.statusCode()}"
        } catch (error: IOException) {
            lastError = error.message ?: "нет соединения с сервисом вузов"
        }
        if (attempt < 2) Thread.sleep(2_000)
    }
    error(lastError)
}

fun saveUniversities(
    collection: MongoCollection<Document>,
    country: String,
    universities: List<University>,
) {
    collection.deleteMany(Filters.eq("country", country))
    if (universities.isEmpty()) return
    collection.insertMany(universities.map { it.toDocument() })
}

fun searchByName(
    collection: MongoCollection<Document>,
    country: String,
    query: String,
): List<University> {
    val countryFilter = Filters.eq("country", country)
    val filter = if (query.isEmpty()) {
        countryFilter
    } else {
        Filters.and(countryFilter, Filters.regex("name", Pattern.quote(query), "i"))
    }
    return collection.find(filter).map { it.toUniversity() }.toList()
}

private fun University.toDocument(): Document {
    return Document()
        .append("name", name)
        .append("country", country)
        .append("alphaTwoCode", alphaTwoCode)
        .append("stateProvince", stateProvince)
        .append("domains", domains)
        .append("webPages", webPages)
}

private fun Document.toUniversity(): University {
    return University(
        name = getString("name"),
        country = getString("country"),
        alphaTwoCode = getString("alphaTwoCode"),
        stateProvince = getString("stateProvince"),
        domains = getList("domains", String::class.java).orEmpty(),
        webPages = getList("webPages", String::class.java).orEmpty(),
    )
}

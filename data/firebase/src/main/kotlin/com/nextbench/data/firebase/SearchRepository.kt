package com.nextbench.data.firebase

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Query
import java.text.Normalizer
import com.nextbench.data.model.Club
import com.nextbench.data.model.Post
import com.nextbench.data.model.Product
import com.nextbench.data.model.UserData
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await

data class SearchResults(
    val people: List<UserData>,
    val posts: List<Post>,
    val listings: List<Product>,
    val clubs: List<Club>,
)

/**
 * Unified discovery search.
 *
 * The primary path is the website's `searchDiscovery` callable, which applies block awareness,
 * visibility rules and ranking that a client cannot reproduce. Because the app must keep working
 * when that callable is not available in the deployed Functions codebase (an undeployed backend is
 * a deployment fact, not something the client can fix), the callable failing with a
 * "function missing" class of error falls back to the *same* Firestore contract the callable and
 * the website's write triggers use: the `searchTokens` array, `status` on posts/products, and
 * `school` on users. Nothing new is invented; both paths read the documents the website writes.
 */
@Singleton
class SearchRepository @Inject constructor(
    private val functionsProvider: Provider<NbFunctions>,
    private val refsProvider: Provider<FirestoreRefs>,
) {
    private val functions get() = functionsProvider.get()
    private val refs get() = refsProvider.get()

    @Volatile private var scanCache: RecentScan? = null

    suspend fun search(
        query: String,
        school: String = "",
        city: String = "",
    ): Result<SearchResults> = runCatching {
        ensureConfigured()
        val remote = runCatching {
            functions.searchDiscovery(searchRequest(query, school, city)).toSearchResults()
        }
        val results = remote.getOrElse { error ->
            if (!shouldReadDirectly(error)) throw error
            directSearch(token = searchToken(query), school = school.trim(), city = city.trim(), query = query)
        }
        // A keyword that matches nothing at all is what a project looks like before `searchTokens`
        // has been indexed: both the callable's token query and any token read return empty, even
        // though the post exists. Fall back to a bounded text scan of the documents the rules let a
        // client list, so search keeps finding real content.
        if (query.isBlank() || results.hasResults()) {
            results
        } else {
            recentTextSearch(query = query, school = school.trim(), base = results)
        }
    }

    /**
     * Reads the same collections the callable reads, using only single-field queries so no new
     * composite index is required. Filters the callable would apply (status, school, city,
     * verified members) are applied in memory.
     */
    private suspend fun directSearch(
        token: String,
        school: String,
        city: String,
        query: String,
    ): SearchResults = coroutineScope {
        val snapshots = if (token.isBlank()) {
            listOf(
                async { refs.posts.orderBy(DiscoverySortField, Query.Direction.DESCENDING).limit(DiscoveryPostLimit).get().await() },
                async { refs.products.orderBy(DiscoverySortField, Query.Direction.DESCENDING).limit(DiscoveryProductLimit).get().await() },
                async { refs.clubs.limit(DiscoveryClubLimit).get().await() },
            ).awaitAll()
        } else {
            listOf(
                async { refs.posts.whereArrayContains(SearchTokenField, token).limit(QueryLimit).get().await() },
                async { refs.products.whereArrayContains(SearchTokenField, token).limit(QueryLimit).get().await() },
                async { refs.clubs.whereArrayContains(SearchTokenField, token).limit(QueryClubLimit).get().await() },
            ).awaitAll()
        }

        val postsSnap = snapshots[0]
        val productsSnap = snapshots[1]
        val clubsSnap = snapshots[2]

        SearchResults(
            // `users` is not listable by an ordinary signed-in client (the rules reserve it for
            // admins), so a direct users query always failed and took the whole fallback with it.
            // People can only come from the trusted callable.
            people = publicPeople(query),
            posts = postsSnap.documents
                .mapNotNull { document -> document.searchDocument().toPost() }
                .filter { post -> post.status == PostStatusApproved && post.matchesLocation(school, city) }
                .distinctBy(Post::id)
                .take(ResultLimit),
            listings = productsSnap.documents
                .mapNotNull { document -> document.searchDocument().toProduct() }
                .filter { product -> product.status == AvailableProductStatus && product.matchesLocation(school, city) }
                .distinctBy(Product::id)
                .take(ResultLimit),
            clubs = clubsSnap.documents
                .mapNotNull { document -> document.searchDocument().let { data -> data["id"]?.toString()?.let(data::toClub) } }
                .filter { club -> school.isBlank() || club.school.equals(school, ignoreCase = true) }
                .distinctBy(Club::id)
                .take(ClubResultLimit),
        )
    }

    /**
     * Bounded, index-free text scan used only when a keyword returns nothing at all.
     *
     * Reads at most [RecentPostLimit] approved posts and [RecentClubLimit] clubs, which is what the
     * security rules let a client list, then matches the query text the same way the callable does
     * once the token index has narrowed the set. Products are not listable by a non-admin client, so
     * listings stay whatever the callable returned.
     */
    private suspend fun recentTextSearch(
        query: String,
        school: String,
        base: SearchResults,
    ): SearchResults = coroutineScope {
        val term = normalizeSearchText(query).trim()
        if (term.isBlank()) return@coroutineScope base
        val scan = recentScan()
        SearchResults(
            people = base.people.ifEmpty { publicPeople(query) },
            posts = scan.posts
                .filter { post -> post.matchesText(term) && post.matchesSchool(school) }
                .distinctBy(Post::id)
                .take(ResultLimit),
            listings = base.listings,
            clubs = scan.clubs
                .filter { club -> club.matchesText(term) && club.matchesSchool(school) }
                .distinctBy(Club::id)
                .take(ClubResultLimit),
        )
    }

    /**
     * The bounded document window the text fallback matches against.
     *
     * Typing a keyword runs a search per debounce tick, so the window is cached briefly: without
     * this, every keystroke of an unmatched query would re-read the same few hundred documents.
     */
    private suspend fun recentScan(): RecentScan {
        val cached = scanCache
        if (cached != null && System.currentTimeMillis() - cached.loadedAt < ScanCacheMillis) return cached
        val posts = runCatching {
            refs.posts.whereEqualTo("status", PostStatusApproved).limit(RecentPostLimit).get().await()
        }.getOrNull()?.documents.orEmpty()
            .mapNotNull { document -> document.searchDocument().toPost() }
        val clubs = runCatching {
            refs.clubs.limit(RecentClubLimit).get().await()
        }.getOrNull()?.documents.orEmpty()
            .mapNotNull { document -> document.searchDocument().let { data -> data["id"]?.toString()?.let(data::toClub) } }
        val scan = RecentScan(System.currentTimeMillis(), posts, clubs)
        // Only a non-empty window is remembered: a failed read must not be cached as "no results".
        if (posts.isNotEmpty() || clubs.isNotEmpty()) scanCache = scan
        return scan
    }

    private class RecentScan(
        val loadedAt: Long,
        val posts: List<Post>,
        val clubs: List<Club>,
    )

    /**
     * People search through the website's callable, which reads `users` with the Admin SDK and
     * applies block filtering. A missing or failed callable yields no people instead of failing the
     * whole search: posts and clubs are still worth showing.
     */
    private suspend fun publicPeople(query: String): List<UserData> {
        if (query.isBlank()) return emptyList()
        return runCatching {
            functions.searchPublicUsers(mapOf("query" to query.trim()))
                .mapNotNull(Map<String, Any?>::toPublicUser)
                .filter(UserData::verified)
                .distinctBy(UserData::uid)
                .take(ResultLimit)
        }.getOrDefault(emptyList())
    }

    private fun ensureConfigured() {
        if (!BuildConfig.FIREBASE_CONFIGURED) throw SearchConfigurationException()
    }
}

/** The exact request shape the website's `searchDiscovery` callable reads. */
internal fun searchRequest(
    query: String,
    school: String = "",
    city: String = "",
): Map<String, Any?> = buildMap {
    put("query", query.trim())
    put("suggestions", query.isBlank())
    school.trim().takeIf(String::isNotBlank)?.let { put("school", it) }
    city.trim().takeIf(String::isNotBlank)?.let { put("city", it) }
}

/**
 * The search token for a query.
 *
 * This mirrors `searchTokens()` in the website's functions exactly, because a token that does not
 * match what the write triggers indexed returns nothing:
 *
 *   NFD + strip diacritics -> lowercase -> every non `[a-z0-9\s]` becomes a space -> split on
 *   whitespace -> keep words of >= 2 characters -> take the longest word, truncated to 10
 *   characters (the indexer's `Math.min(10, word.length)` prefix cap).
 *
 * An earlier 15-character cap here asked for tokens that were never indexed, so long words silently
 * returned no results.
 */
internal fun searchToken(term: String): String =
    normalizeSearchText(term)
        .split(Whitespace)
        .filter { word -> word.length >= SearchTokenMinLength }
        .maxByOrNull(String::length)
        ?.take(SearchTokenMaxLength)
        .orEmpty()

/** Diacritic-insensitive, punctuation-to-space normalisation (parity with the indexer). */
internal fun normalizeSearchText(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(CombiningMarks, "")
        .lowercase()
        .replace(NonIndexedCharacters, " ")

/**
 * True when a callable failure means "the function is not deployed/available here", the one case a
 * direct Firestore read can answer. Permission, network and authentication failures are not
 * retried differently — they are reported to the user unchanged.
 */
internal fun shouldReadDirectly(error: Throwable): Boolean = isMissingFunctionFailure(error)

internal fun Map<String, Any?>.toSearchResults(): SearchResults = SearchResults(
    people = mapList("users").mapNotNull(Map<String, Any?>::toPublicUser),
    posts = mapList("posts").mapNotNull(Map<String, Any?>::toPost),
    listings = mapList("products").mapNotNull(Map<String, Any?>::toProduct),
    clubs = mapList("clubs").mapNotNull { data ->
        val id = data["id"]?.toString().orEmpty()
        id.takeIf(String::isNotBlank)?.let { data.toClub(it) }
    },
)

internal fun DocumentSnapshot.searchDocument(): Map<String, Any?> {
    val document = HashMap<String, Any?>(data.orEmpty())
    document["id"] = id
    return document
}

internal fun SearchResults.hasResults(): Boolean =
    people.isNotEmpty() || posts.isNotEmpty() || listings.isNotEmpty() || clubs.isNotEmpty()

private fun Post.matchesText(term: String): Boolean =
    normalizeSearchText(listOf(title, content, school).joinToString(" ")).contains(term)

private fun Club.matchesText(term: String): Boolean =
    normalizeSearchText(listOf(name, school, tags.joinToString(" ")).joinToString(" ")).contains(term)

private fun Post.matchesSchool(school: String): Boolean =
    school.isBlank() || this.school.equals(school, ignoreCase = true)

private fun Club.matchesSchool(school: String): Boolean =
    school.isBlank() || this.school.equals(school, ignoreCase = true)

private fun Post.matchesLocation(school: String, city: String): Boolean {
    if (school.isNotBlank() && !this.school.equals(school, ignoreCase = true)) return false
    if (city.isNotBlank() && this.city?.equals(city, ignoreCase = true) != true) return false
    return true
}

private fun Product.matchesLocation(school: String, city: String): Boolean {
    if (school.isNotBlank() && !this.school.equals(school, ignoreCase = true)) return false
    if (city.isNotBlank() && this.city?.equals(city, ignoreCase = true) != true) return false
    return true
}

internal const val SearchTokenField = "searchTokens"
internal const val AvailableProductStatus = "available"
internal const val SearchTokenMinLength = 2

/** The indexer only stores prefixes up to this length (`Math.min(10, word.length)`). */
internal const val SearchTokenMaxLength = 10
private const val DiscoverySortField = "createdAt"
private const val QueryLimit = 40L
private const val QueryClubLimit = 20L
private const val DiscoveryPostLimit = 40L
private const val DiscoveryProductLimit = 30L
private const val DiscoveryClubLimit = 20L
private const val ResultLimit = 15
private const val ClubResultLimit = 8
private const val RecentPostLimit = 200L
private const val RecentClubLimit = 100L
private const val ScanCacheMillis = 60_000L

private val Whitespace = Regex("\\s+")
private val CombiningMarks = Regex("\\p{M}+")
private val NonIndexedCharacters = Regex("[^a-z0-9\\s]")

private class SearchConfigurationException : IllegalStateException(
    "Firebase is not configured for this build. Add app/google-services.json and rebuild.",
)

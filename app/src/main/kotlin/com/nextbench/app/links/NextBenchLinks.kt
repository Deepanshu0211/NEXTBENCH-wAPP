package com.nextbench.app.links

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

/**
 * Public NextBench web destinations used by external links.
 *
 * These are the website's own routes (see `src/App.tsx` in the website repository): `/terms`,
 * `/privacy`, `/transparency` and the admin panel at `/admin`. The Data Storage Policy is the
 * website's Transparency page, which documents data handling, ranking and storage; there is no
 * separate `/data-storage` route to link to, and inventing one would produce a dead link.
 */
internal const val NextBenchOrigin = "https://nextbench.in"

internal val NextBenchHosts = setOf("nextbench.in", "www.nextbench.in")

internal const val AdminPortalPath = "/admin"

/** Policy documents that must be reachable from settings. */
enum class PolicyDocument(val label: String, val path: String) {
    Terms("Terms and Conditions", "/terms"),
    Privacy("Privacy Policy", "/privacy"),
    DataStorage("Data Storage Policy", "/transparency"),
}

fun PolicyDocument.url(): String = nextBenchUrl(path)

internal fun nextBenchUrl(path: String): String = NextBenchOrigin + path

internal fun adminPortalUrl(): String = nextBenchUrl(AdminPortalPath)

/**
 * Strict validation before anything is handed to the browser:
 *
 * - HTTPS only, so a link can never downgrade to cleartext.
 * - Exact host allowlist, so a typo or an injected value cannot open an unrelated site.
 * - No user info (`https://nextbench.in@evil.example`) and no default/odd port.
 */
internal fun isTrustedNextBenchUrl(url: String): Boolean = runCatching {
    val uri = URI(url)
    val host = uri.host?.lowercase() ?: return@runCatching false
    uri.scheme.equals("https", ignoreCase = true) &&
        host in NextBenchHosts &&
        uri.userInfo == null &&
        (uri.port == -1 || uri.port == 443) &&
        uri.rawQuery.isNullOrEmpty() &&
        uri.rawFragment.isNullOrEmpty() &&
        uri.path?.startsWith("/") == true
}.getOrDefault(false)

/**
 * Opens a validated NextBench URL in the user's browser.
 *
 * Returns false when the URL is not trusted or when the device has no activity that can handle the
 * intent, so callers can show a message instead of failing silently or opening a blank chooser.
 * No authentication token, uid or other user data is ever added to the URL.
 */
fun openTrustedNextBenchUrl(context: Context, url: String): Boolean {
    if (!isTrustedNextBenchUrl(url)) return false
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/** User-facing copy for a link that could not be opened. */
internal const val PolicyLinkUnavailableMessage =
    "This page can't be opened on this device. Open nextbench.in in your browser instead."

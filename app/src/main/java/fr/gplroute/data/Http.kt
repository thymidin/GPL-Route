package fr.gplroute.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Http {
    const val USER_AGENT = "GPL-Route/0.1 (+https://github.com/thymidin/GPL-Route)"

    private fun open(url: String, headers: Map<String, String>): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 90_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
        }

    private fun check(c: HttpURLConnection) {
        val code = c.responseCode
        if (code !in 200..299) {
            val raw = runCatching { c.errorStream?.bufferedReader()?.use { it.readText() } }
                .getOrNull().orEmpty()
            throw IOException(explain(code, c.url.host, raw))
        }
    }

    /** Message d'erreur lisible, sans HTML brut. */
    private fun explain(code: Int, host: String, raw: String): String {
        val reason = when (code) {
            400 -> "requête refusée (adresse ou paramètres invalides)"
            401, 403 -> "accès refusé : clé manquante, invalide ou quota dépassé"
            404, 410 -> "adresse du service obsolète, l'appli doit être mise à jour"
            429 -> "trop de requêtes, réessayez dans quelques minutes"
            in 500..599 -> "le service est en panne ou surchargé, réessayez plus tard"
            else -> "erreur inattendue"
        }
        val detail = Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE)
            .find(raw)?.groupValues?.get(1)
            ?: Regex("\"(?:message|error)\"\\s*:\\s*\"([^\"]{1,150})\"").find(raw)?.groupValues?.get(1)
        return buildString {
            append("Service $host : $reason (code $code).")
            if (!detail.isNullOrBlank()) append("\nDétail : ").append(detail.trim())
        }
    }

    fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = open(url, headers)
        try {
            check(c)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun post(
        url: String,
        body: String,
        contentType: String,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val c = open(url, headers)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", contentType)
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            check(c)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    fun download(url: String, dest: File) {
        val c = open(url, emptyMap())
        try {
            check(c)
            c.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
        } finally {
            c.disconnect()
        }
    }
}

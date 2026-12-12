package io.github.pimobile.store

import io.github.pimobile.runtime.PiRuntime
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The Skill Store: skills from the saturn-skills GitHub repo (index.json lists them, each a folder with a
 * SKILL.md). Installing copies the folder into ~/.pi/agent/skills, where pi loads it in every chat; only its
 * one-line description costs prompt tokens until a task needs it.
 */
object SkillStore {
    private const val RAW = "https://raw.githubusercontent.com/gouravraghuwanshi/saturn-skills/main"
    const val REPO_URL = "https://github.com/gouravraghuwanshi/saturn-skills"
    private const val MARK = ".saturn-skill.json"

    class Skill(val name: String, val description: String, val version: String, val files: List<String>)

    /** A skill on this phone: from the store (with its version) or the user's own (made in a chat, or by hand). */
    class Local(val name: String, val description: String, val version: String?, val dir: File) {
        val fromStore get() = version != null
    }

    fun dir(rt: PiRuntime) = File(rt.home, ".pi/agent/skills")

    private val NAME = Regex("[a-z0-9][a-z0-9-]{0,63}")

    fun fetch(): List<Skill> {
        val o = JSONObject(get("$RAW/index.json"))
        val arr = o.optJSONArray("skills") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val s = arr.getJSONObject(i)
            val name = s.optString("name")
            val files = s.optJSONArray("files")?.let { f -> (0 until f.length()).map { f.optString(it) } }.orEmpty()
            if (!NAME.matches(name) || "SKILL.md" !in files || files.any { !safe(it) }) null
            else Skill(name, s.optString("description"), s.optString("version", "1.0.0"), files)
        }
    }

    /** Skills in ~/.pi/agent/skills (folders with a SKILL.md). */
    fun local(rt: PiRuntime): List<Local> = dir(rt).listFiles { f -> f.isDirectory && File(f, "SKILL.md").isFile }.orEmpty()
        .sortedBy { it.name }.map { d ->
            val version = runCatching { JSONObject(File(d, MARK).readText()).optString("version").ifBlank { null } }.getOrNull()
            Local(d.name, description(File(d, "SKILL.md").readText()), version, d)
        }

    /** Downloads every file first, then swaps the folder in, so a failed download leaves the old one alone. */
    fun install(rt: PiRuntime, s: Skill) {
        val root = dir(rt).apply { mkdirs() }
        val tmp = File(root, ".${s.name}.tmp").apply { deleteRecursively(); mkdirs() }
        try {
            s.files.forEach { f ->
                val out = File(tmp, f)
                if (!out.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) error("bad path $f")
                out.parentFile?.mkdirs()
                out.writeBytes(bytes("$RAW/skills/${s.name}/$f"))
            }
            File(tmp, MARK).writeText(JSONObject().put("version", s.version).put("source", REPO_URL).toString())
            val dest = File(root, s.name)
            dest.deleteRecursively()
            if (!tmp.renameTo(dest)) error("couldn't move the skill into place")
        } finally { tmp.deleteRecursively() }
    }

    fun remove(rt: PiRuntime, name: String) { if (NAME.matches(name)) File(dir(rt), name).deleteRecursively() }

    /** The SKILL.md of a store skill, to read before installing. */
    fun readme(s: Skill) = get("$RAW/skills/${s.name}/SKILL.md")

    /** Newer than what's installed (plain dotted numbers). */
    fun newer(store: String, local: String?): Boolean {
        if (local == null) return false
        val a = store.split('.').map { it.toIntOrNull() ?: 0 }; val b = local.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) { val d = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    private fun description(md: String): String {
        val m = Regex("^---\\s*\\n([\\s\\S]*?)\\n---", RegexOption.MULTILINE).find(md) ?: return ""
        return m.groupValues[1].lines().firstOrNull { it.trimStart().startsWith("description:") }
            ?.substringAfter("description:")?.trim()?.trim('"', '\'').orEmpty()
    }

    private fun safe(path: String) = path.isNotBlank() && !path.startsWith("/") && ".." !in path.split('/')

    private fun conn(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 20_000
        setRequestProperty("User-Agent", "saturn-agent")
    }
    private fun get(url: String) = String(bytes(url))
    private fun bytes(url: String): ByteArray = conn(url).run {
        try {
            if (responseCode !in 200..299) error("HTTP $responseCode")
            inputStream.use { it.readBytes() }
        } finally { disconnect() }
    }
}

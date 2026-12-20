package com.example.data.castle

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure parser for the CASTLE catalog payload. It has no Android dependencies
 * so the provider contract can be checked by plain JVM unit tests with
 * sanitized fixtures.
 */
object CastleCatalogParser {

    fun parse(raw: String): CastleCatalog {
        val root = try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw CastleCatalogException("CASTLE catalog is not valid JSON")
        }
        val version = root.optInt("version", 1)
        val sections = parseSections(root.optJSONArray("sections"))
        val subjectsObj = root.optJSONObject("subjects")
            ?: throw CastleCatalogException("CASTLE catalog has no subjects")
        val subjects = LinkedHashMap<String, CastleSubject>()
        val keys = subjectsObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = subjectsObj.optJSONObject(key) ?: continue
            val subject = parseSubject(obj, key) ?: continue
            subjects[subject.id] = subject
        }
        if (subjects.isEmpty()) {
            throw CastleCatalogException("CASTLE catalog has no usable subjects")
        }
        return CastleCatalog(version = version, sections = sections, subjects = subjects)
    }

    private fun parseSections(arr: JSONArray?): List<CastleSection> {
        if (arr == null) return emptyList()
        val list = mutableListOf<CastleSection>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "section_$i")
            val title = obj.optString("title", id)
            val items = obj.optJSONArray("items") ?: JSONArray()
            val ids = mutableListOf<String>()
            for (j in 0 until items.length()) {
                val value = items.optString(j, "").trim()
                if (value.isNotEmpty()) ids.add(value)
            }
            if (ids.isNotEmpty()) {
                list.add(CastleSection(id = id, title = title, itemIds = ids))
            }
        }
        return list
    }

    private fun parseSubject(obj: JSONObject, fallbackId: String): CastleSubject? {
        val id = obj.optString("id", fallbackId).trim()
        if (id.isEmpty()) return null
        val title = obj.optString("title", "").trim()
        if (title.isEmpty()) return null
        val type = obj.optString("type", "movie").trim().ifEmpty { "movie" }
        val rating = obj.optString("rating", "").trim().takeIf { it.isNotEmpty() }
        val year = obj.optString("year", "").trim().takeIf { it.isNotEmpty() }
        val genres = parseStringList(obj.optJSONArray("genres"))
        val audio = parseStringList(obj.optJSONArray("audio"))
        val cast = mutableListOf<CastleCast>()
        val castArr = obj.optJSONArray("cast")
        if (castArr != null) {
            for (i in 0 until castArr.length()) {
                val c = castArr.optJSONObject(i) ?: continue
                val name = c.optString("name", "").trim()
                if (name.isNotEmpty()) {
                    cast.add(CastleCast(name = name, role = c.optString("role", "").trim()))
                }
            }
        }
        val playback = obj.optJSONObject("playback")?.let { parsePlayback(it) }
        val seasons = mutableListOf<CastleSeason>()
        val seasonsArr = obj.optJSONArray("seasons")
        if (seasonsArr != null) {
            for (i in 0 until seasonsArr.length()) {
                val s = seasonsArr.optJSONObject(i) ?: continue
                val number = s.optInt("number", i + 1)
                val episodes = mutableListOf<CastleEpisode>()
                val epsArr = s.optJSONArray("episodes")
                if (epsArr != null) {
                    for (j in 0 until epsArr.length()) {
                        val e = epsArr.optJSONObject(j) ?: continue
                        val epNum = e.optInt("number", j + 1)
                        episodes.add(
                            CastleEpisode(
                                number = epNum,
                                title = e.optString("title", "Episode $epNum"),
                                duration = e.optString("duration", ""),
                                still = e.optString("still", ""),
                                playback = e.optJSONObject("playback")?.let { parsePlayback(it) }
                            )
                        )
                    }
                }
                seasons.add(CastleSeason(number = number, episodes = episodes.sortedBy { it.number }))
            }
        }
        return CastleSubject(
            id = id,
            title = title,
            type = type,
            description = obj.optString("description", "").trim(),
            rating = rating,
            year = year,
            genres = genres,
            tint = obj.optString("tint", "").trim().takeIf { it.isNotEmpty() },
            duration = obj.optString("duration", "").trim().takeIf { it.isNotEmpty() },
            cast = cast,
            audio = audio,
            playback = playback,
            seasons = seasons.sortedBy { it.number }
        )
    }

    private fun parsePlayback(obj: JSONObject): CastlePlayback {
        val streams = mutableListOf<CastleStream>()
        val streamsArr = obj.optJSONArray("streams")
        if (streamsArr != null) {
            for (i in 0 until streamsArr.length()) {
                val s = streamsArr.optJSONObject(i) ?: continue
                val url = s.optString("url", "").trim()
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    streams.add(
                        CastleStream(
                            quality = s.optString("quality", "Auto").trim().ifEmpty { "Auto" },
                            url = url,
                            size = s.optString("size", "").trim()
                        )
                    )
                }
            }
        }
        val subtitles = mutableListOf<CastleSubtitle>()
        val subsArr = obj.optJSONArray("subtitles")
        if (subsArr != null) {
            for (i in 0 until subsArr.length()) {
                val sub = subsArr.optJSONObject(i) ?: continue
                val url = sub.optString("url", "").trim()
                val lang = sub.optString("language", "English").trim().ifEmpty { "English" }
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    subtitles.add(
                        CastleSubtitle(
                            language = lang,
                            url = url,
                            format = sub.optString("format", "vtt").trim().ifEmpty { "vtt" }
                        )
                    )
                }
            }
        }
        return CastlePlayback(streams = streams, subtitles = subtitles)
    }

    private fun parseStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val value = arr.optString(i, "").trim()
            if (value.isNotEmpty()) list.add(value)
        }
        return list
    }
}

package com.pravdatv.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate

/**
 * where every tv shares the day's plan. the first tv to build a day (and check its videos)
 * puts it here; every other tv takes that one, so all of them play exactly the same thing.
 * first write wins: a day's plan can't be overwritten.
 */
interface PlanStore {
    suspend fun get(day: LocalDate, lineup: String): List<ChannelDay>?
    suspend fun put(day: LocalDate, lineup: String, plans: List<ChannelDay>)
}

/** the pravda_plans table in supabase, over its rest api with the public (anon) key */
class SupabasePlanStore(
    private val http: OkHttpClient,
    private val url: String,
    private val anonKey: String,
) : PlanStore {
    private fun req(path: String) = Request.Builder()
        .url("${url.trimEnd('/')}/rest/v1/$path")
        .header("apikey", anonKey)
        .header("Authorization", "Bearer $anonKey")

    override suspend fun get(day: LocalDate, lineup: String): List<ChannelDay>? = withContext(Dispatchers.IO) {
        val r = req("pravda_plans?day=eq.$day&lineup=eq.$lineup&select=plan").get().build()
        http.newCall(r).execute().use { res ->
            check(res.isSuccessful) { "plan store: http ${res.code}" }
            val rows = Lineup.json.parseToJsonElement(res.body!!.string()).jsonArray
            val plan = (rows.firstOrNull() as? JsonObject)?.get("plan") ?: return@withContext null
            Lineup.json.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(ChannelDay.serializer()), plan)
        }
    }

    override suspend fun put(day: LocalDate, lineup: String, plans: List<ChannelDay>) = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("day", day.toString())
            put("lineup", lineup)
            put("plan", Lineup.json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(ChannelDay.serializer()), plans))
        }.toString().toRequestBody("application/json".toMediaType())
        val r = req("pravda_plans").post(body)
            // someone was faster: theirs stays, ours is dropped
            .header("Prefer", "resolution=ignore-duplicates,return=minimal")
            .build()
        http.newCall(r).execute().use { res -> check(res.isSuccessful || res.code == 409) { "plan store: http ${res.code}" } }
        Unit
    }

    companion object {
        /** the lineup's fingerprint: tvs only share plans made from the same schedule.json */
        fun lineupKey(scheduleJson: String): String {
            var h = -0x340d631b7bdddcdbL
            for (b in scheduleJson.toByteArray()) { h = h xor (b.toLong() and 0xff); h *= 0x100000001b3L }
            return java.lang.Long.toHexString(h)
        }
    }
}

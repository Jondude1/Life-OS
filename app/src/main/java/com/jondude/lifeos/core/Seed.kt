package com.jondude.lifeos.core

import org.json.JSONArray
import org.json.JSONObject

/** First-run content for Jon's copy, read from assets/jon-seed.json and added only to collections that are still empty. */
object Seed {
    data class SeedData(
        val compass: String,
        val facts: List<Idea>,
        val energy: List<Energy>,
        val roles: List<Role>,
        val people: List<Person>,
        val goals: List<Goal>,
        val habits: List<Habit>,
        val ideas: List<Idea>,
        val step: Step?,
    )

    private fun objs(a: JSONArray?): List<JSONObject> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    private fun strs(a: JSONArray?): List<String> =
        if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

    fun parse(json: String, now: Long): SeedData {
        val o = JSONObject(json)
        val stepText = o.optJSONObject("step")?.optString("text").orEmpty()
        return SeedData(
            compass = o.optString("compass"),
            facts = strs(o.optJSONArray("facts")).map { Idea(text = it) },
            energy = objs(o.optJSONArray("energy")).map { Energy(text = it.optString("text"), kind = it.optString("kind", "energy")) },
            roles = objs(o.optJSONArray("roles")).map {
                Role(title = it.optString("title"), company = it.optString("company"),
                    status = it.optString("status", "exploring"), notes = it.optString("notes"))
            },
            people = objs(o.optJSONArray("people")).map {
                val days = it.optLong("last_days_ago")
                Person(name = it.optString("name"), role = it.optString("role"), company = it.optString("company"),
                    how = it.optString("how"), notes = it.optString("notes"),
                    last = if (days > 0) now - days * 86_400_000L else 0L, next = "")
            },
            goals = objs(o.optJSONArray("goals")).map { g ->
                Goal(title = g.optString("title"), area = g.optString("area", "Career"),
                    horizon = g.optString("horizon", "quarter"), why = g.optString("why"),
                    milestones = objs(g.optJSONArray("milestones")).map { Milestone(it.optString("text"), it.optBoolean("done")) })
            },
            habits = objs(o.optJSONArray("habits")).map { Habit(name = it.optString("name"), area = it.optString("area", "Health")) },
            ideas = strs(o.optJSONArray("ideas")).map { Idea(text = it) },
            step = if (stepText.isBlank()) null else Step(week = Logic.weekId(now), text = stepText),
        )
    }

    /** Adds every item only if the collection is empty. */
    fun <T> seedCol(col: Col<T>, items: List<T>): Boolean {
        if (col.all.isNotEmpty()) return false
        items.forEach { col.add(it) }
        return items.isNotEmpty()
    }

    fun apply(data: SeedData): Boolean {
        var any = false
        any = seedCol(Store.facts, data.facts) or any
        any = seedCol(Store.energy, data.energy) or any
        any = seedCol(Store.roles, data.roles) or any
        any = seedCol(Store.people, data.people) or any
        any = seedCol(Store.goals, data.goals) or any
        any = seedCol(Store.habits, data.habits) or any
        any = seedCol(Store.ideas, data.ideas) or any
        if (data.compass.isNotBlank() && Store.compass.value.isBlank()) { Store.setCompass(data.compass); any = true }
        if (data.step != null && Store.currentStep() == null) { Store.steps.add(data.step); any = true }
        return any
    }

    fun run(ctx: android.content.Context): Boolean = try {
        val json = ctx.assets.open("jon-seed.json").bufferedReader().use { it.readText() }
        apply(parse(json, System.currentTimeMillis()))
    } catch (e: Exception) {
        android.util.Log.w("LifeOS", "Seed failed", e)
        false
    }
}

package com.jondude.lifeos.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The phone's own copy of everything, as small JSON files. It works with no network;
 * [com.jondude.lifeos.brain.VaultSync] mirrors it into the Obsidian vault on Nexus as markdown.
 */
class Col<T>(
    private val file: File,
    private val enc: (T) -> JSONObject,
    private val dec: (JSONObject) -> T,
    private val idOf: (T) -> String,
) {
    private val _items = MutableStateFlow<List<T>>(load())
    val items: StateFlow<List<T>> = _items
    val all: List<T> get() = _items.value

    private fun load(): List<T> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { dec(arr.getJSONObject(it)) }
        }
    } catch (_: Exception) { emptyList() }

    @Synchronized private fun save(list: List<T>) {
        _items.value = list
        val arr = JSONArray()
        list.forEach { arr.put(enc(it)) }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    @Synchronized fun add(item: T) = save(all + item)
    @Synchronized fun upsert(item: T) {
        val id = idOf(item)
        save(if (all.any { idOf(it) == id }) all.map { if (idOf(it) == id) item else it } else all + item)
    }
    @Synchronized fun remove(id: String) = save(all.filterNot { idOf(it) == id })
    @Synchronized fun replaceAll(list: List<T>) = save(list)
    fun get(id: String): T? = all.firstOrNull { idOf(it) == id }
}

object Store {
    lateinit var ideas: Col<Idea>
        private set
    lateinit var notes: Col<Note>
        private set
    lateinit var energy: Col<Energy>
        private set
    lateinit var roles: Col<Role>
        private set
    lateinit var steps: Col<Step>
        private set
    lateinit var chat: Col<Msg>
        private set
    lateinit var tasks: Col<LocalTask>
        private set
    lateinit var actions: Col<ActionRecord>
        private set
    /** Lasting facts Jon asked Atlas to remember (stored as plain text lines). */
    lateinit var facts: Col<Idea>
        private set
    /** Things Atlas made: sheets, models, docs, charts, checklists, pages. */
    lateinit var made: Col<com.jondude.lifeos.make.Made>
        private set

    lateinit var goals: Col<Goal>
        private set
    lateinit var habits: Col<Habit>
        private set
    lateinit var journal: Col<Journal>
        private set
    lateinit var big3: Col<Big3>
        private set
    lateinit var reviews: Col<Review>
        private set
    lateinit var people: Col<Person>
        private set
    /** Collections Atlas made for his faces, and their records. */
    lateinit var collections: Col<com.jondude.lifeos.make.CollectionDef>
        private set
    lateinit var records: Col<com.jondude.lifeos.make.Rec>
        private set
    /** How each face is used, so it can refine itself. Phone only. */
    lateinit var faceUse: Col<com.jondude.lifeos.make.FaceUse>
        private set
    /** Faces offered for needs that keep coming back. */
    lateinit var offers: Col<com.jondude.lifeos.make.Offer>
        private set

    fun today(): String = Logic.dayId(System.currentTimeMillis())
    fun big3Today(): Big3 = big3.get(today()) ?: Big3(today())
    fun journalToday(): Journal = journal.get(today()) ?: Journal(today())
    fun lastReview(): Review? = reviews.all.maxByOrNull { it.created }
    fun lifeContext(): String = LifeLogic.context(goals.all, habits.all, big3.get(today()), journal.get(today()), lastReview(), today())

    /** Atlas's written picture of what work gives Jon energy and what drains him. */
    val compass = MutableStateFlow("")
    private lateinit var compassFile: File

    fun init(ctx: Context) {
        val dir = File(ctx.filesDir, "store").apply { mkdirs() }
        ideas = Col<Idea>(File(dir, "ideas.json"), { it.json() }, { Idea.from(it) }) { it.id }
        notes = Col<Note>(File(dir, "notes.json"), { it.json() }, { Note.from(it) }) { it.id }
        energy = Col<Energy>(File(dir, "energy.json"), { it.json() }, { Energy.from(it) }) { it.id }
        roles = Col<Role>(File(dir, "roles.json"), { it.json() }, { Role.from(it) }) { it.id }
        steps = Col<Step>(File(dir, "steps.json"), { it.json() }, { Step.from(it) }) { it.id }
        chat = Col<Msg>(File(dir, "chat.json"), { it.json() }, { Msg.from(it) }) { it.id }
        tasks = Col<LocalTask>(File(dir, "tasks.json"), { it.json() }, { LocalTask.from(it) }) { it.id }
        actions = Col<ActionRecord>(File(dir, "actions.json"), { it.json() }, { ActionRecord.from(it) }) { it.id }
        facts = Col<Idea>(File(dir, "facts.json"), { it.json() }, { Idea.from(it) }) { it.id }
        made = Col<com.jondude.lifeos.make.Made>(File(dir, "made.json"), { it.json() }, { com.jondude.lifeos.make.Made.from(it) }) { it.id }
        goals = Col<Goal>(File(dir, "goals.json"), { it.json() }, { Goal.from(it) }) { it.id }
        habits = Col<Habit>(File(dir, "habits.json"), { it.json() }, { Habit.from(it) }) { it.id }
        journal = Col<Journal>(File(dir, "journal.json"), { it.json() }, { Journal.from(it) }) { it.day }
        big3 = Col<Big3>(File(dir, "big3.json"), { it.json() }, { Big3.from(it) }) { it.day }
        reviews = Col<Review>(File(dir, "reviews.json"), { it.json() }, { Review.from(it) }) { it.week }
        people = Col<Person>(File(dir, "people.json"), { it.json() }, { Person.from(it) }) { it.id }
        collections = Col(File(dir, "collections.json"), { it.json() }, { com.jondude.lifeos.make.CollectionDef.from(it) }) { it.name }
        records = Col(File(dir, "records.json"), { it.json() }, { com.jondude.lifeos.make.Rec.from(it) }) { it.id }
        faceUse = Col(File(dir, "face-use.json"), { it.json() }, { com.jondude.lifeos.make.FaceUse.from(it) }) { it.id }
        offers = Col(File(dir, "offers.json"), { it.json() }, { com.jondude.lifeos.make.Offer.from(it) }) { it.id }
        com.jondude.lifeos.make.Workshop.init(ctx)
        com.jondude.lifeos.brain.Memory.init(ctx)
        compassFile = File(dir, "compass.md")
        compass.value = if (compassFile.exists()) compassFile.readText() else ""
    }

    fun setCompass(text: String) {
        compass.value = text
        compassFile.writeText(text)
    }

    /** Keep the chat log from growing forever on the phone; the vault keeps the full record. */
    fun addChat(m: Msg) {
        val list = chat.all + m
        chat.replaceAll(if (list.size > 400) list.takeLast(400) else list)
    }

    fun currentStep(): Step? = steps.all.lastOrNull { it.week == Logic.weekId(System.currentTimeMillis()) }
}

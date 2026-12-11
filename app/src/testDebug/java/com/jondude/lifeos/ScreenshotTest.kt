package com.jondude.lifeos

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.jondude.lifeos.act.Weather
import com.jondude.lifeos.core.ActionRecord
import com.jondude.lifeos.core.Energy
import com.jondude.lifeos.core.Feed
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.LocalTask
import com.jondude.lifeos.core.Logic
import com.jondude.lifeos.core.Msg
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Prefs
import com.jondude.lifeos.core.Role
import com.jondude.lifeos.core.Step
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.ui.AtlasControl
import com.jondude.lifeos.ui.SearchPanel
import com.jondude.lifeos.brain.Brain
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.ui.AtlasScreen
import com.jondude.lifeos.ui.BootCheck
import com.jondude.lifeos.ui.BootSequence
import com.jondude.lifeos.ui.CareerScreen
import com.jondude.lifeos.ui.LifeScreen
import com.jondude.lifeos.core.Big3
import com.jondude.lifeos.core.Goal
import com.jondude.lifeos.core.Habit
import com.jondude.lifeos.core.Journal
import com.jondude.lifeos.core.LifeOps
import com.jondude.lifeos.core.Milestone
import com.jondude.lifeos.core.Review
import com.jondude.lifeos.ui.HubScreen
import com.jondude.lifeos.ui.HudBackground
import com.jondude.lifeos.ui.LifeTheme
import com.jondude.lifeos.ui.SetupScreen
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.made.MadeLibrary
import com.jondude.lifeos.ui.made.MadeScreen
import org.json.JSONObject
import com.jondude.lifeos.make.Face
import com.jondude.lifeos.make.Kind
import com.jondude.lifeos.core.GuideState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import org.junit.Before
import androidx.compose.runtime.CompositionLocalProvider
import com.jondude.lifeos.ui.LocalScreens
import com.jondude.lifeos.make.FaceOps
import org.junit.Rule
import com.jondude.lifeos.make.CollectionOps
import com.jondude.lifeos.make.Collections
import com.jondude.lifeos.make.FaceUse
import com.jondude.lifeos.make.Offer
import com.jondude.lifeos.make.Refine
import com.jondude.lifeos.make.Research
import com.jondude.lifeos.make.ResearchJob
import com.jondude.lifeos.act.ResearchJobs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders each screen with sample data and saves a PNG, so the design can be checked on every build.
 * CI pushes the pictures to the "screenshots" branch. Debug variant only; the release build never sees this.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi", application = Application::class)
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun seed() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Prefs.init(app)
        Store.init(app)
        val now = System.currentTimeMillis()
        Prefs.markDay("greet", Logic.dayId(now))
        Store.chat.replaceAll(listOf(
            Msg(role = "jon", text = "What's on my plate tomorrow?", ts = now - 60_000),
            Msg(role = "atlas", text = "Two things. Your call with the recruiter at 10, and the portfolio step you set for this week. " +
                "I've put a reminder at 9:30 so you can look over the role first.", ts = now - 50_000),
        ))
        Store.actions.replaceAll(listOf(
            ActionRecord(zone = "amber", label = "Add “Recruiter call” to your calendar, tomorrow 10:00", state = "pending"),
            ActionRecord(zone = "green", label = "Reminder at 9:30: look over the role", state = "done", undoRef = "remind:x"),
        ))
        Store.ideas.replaceAll(listOf(Idea(text = "A weekly review that writes itself from the vault"), Idea(text = "Garage workbench lighting")))
        Store.tasks.replaceAll(listOf(LocalTask(title = "Update the portfolio site"), LocalTask(title = "Book the car service", due = "Fri")))
        Store.roles.replaceAll(listOf(
            Role(title = "Product designer", company = "Studio North", status = "interviewing", notes = "Small team, real ownership"),
            Role(title = "Solutions engineer", status = "exploring"),
        ))
        Store.energy.replaceAll(listOf(
            Energy(text = "Sketching the new onboarding flow", kind = "energy"),
            Energy(text = "Two hours of status meetings", kind = "drain"),
        ))
        Store.steps.replaceAll(listOf(Step(week = Logic.weekId(now), text = "Send two portfolio pieces to a friend for honest feedback")))
        Store.notes.replaceAll(listOf(Note(title = "Recruiter call prep", body = "Questions to ask about the team and the roadmap.")))
        Weather.now.value = "34° overcast"
        val a = Feed.start("CALENDAR.QUERY", "tomorrow"); Feed.finish(a, "ok", "2 events")
        val b = Feed.start("REMINDER.SET", "9:30 look over the role"); Feed.finish(b, "ok")
        Feed.note("CALENDAR.ADD", "Recruiter call", "wait")
        Store.collections.replaceAll(emptyList()); Store.records.replaceAll(emptyList())
        Store.faceUse.replaceAll(emptyList()); Store.offers.replaceAll(emptyList())
        ResearchJobs.watching = false
        seedMade()
        seedLife()
    }

    private fun seedLife() {
        val now = System.currentTimeMillis()
        val dayMs = 24 * 60 * 60_000L
        Store.people.replaceAll(listOf(
            com.jondude.lifeos.core.Person(name = "Sam Rivera", role = "Product designer", company = "Studio North", how = "Old coworker",
                notes = "Coffee: said the team is hiring in spring", last = now - 23 * dayMs, next = Logic.dayId(now - dayMs)),
            com.jondude.lifeos.core.Person(name = "Priya Shah", role = "Solutions engineer", how = "Met at a meetup",
                last = now - 4 * dayMs, next = Logic.dayId(now + 10 * dayMs)),
            com.jondude.lifeos.core.Person(name = "Alex Morgan", role = "Engineering manager", company = "Brightline"),
        ))
        val today = Logic.dayId(now)
        fun ago(d: Int) = Logic.dayId(now - d * 24 * 60 * 60_000L)
        Store.big3.replaceAll(listOf(Big3(today, listOf("Send the portfolio pieces for feedback", "30 minute walk", "Book the car service"),
            listOf(true, false, false))))
        Store.habits.replaceAll(listOf(
            Habit(name = "Walk 20 minutes", area = "Health", days = (0..5).map { ago(it) } + ago(8)),
            Habit(name = "Read 10 pages", area = "Learning", days = listOf(ago(1), ago(2), ago(4), ago(5))),
            Habit(name = "No phone after 10", area = "Health", days = listOf(ago(0), ago(3))),
            Habit(name = "Apply or reach out", area = "Career", days = listOf(ago(1), ago(2), ago(3))),
        ))
        Store.goals.replaceAll(listOf(
            Goal(title = "Land a role I actually want", area = "Career", horizon = "quarter", why = "Work that gives energy, not drains it",
                milestones = listOf(Milestone("Write down what the right role looks like", true), Milestone("Refresh the portfolio", true),
                    Milestone("Talk to three people in roles I'm curious about"), Milestone("Apply to five that fit"))),
            Goal(title = "Run a 5k without stopping", area = "Health", horizon = "quarter",
                milestones = listOf(Milestone("Walk daily for two weeks", true), Milestone("Run-walk three times a week"), Milestone("Run 5k"))),
            Goal(title = "Finish the garage workbench", area = "Home", horizon = "month",
                milestones = listOf(Milestone("Build the frame", true), Milestone("Mount the lights"), Milestone("Add the pegboard"))),
        ))
        Store.journal.replaceAll(listOf(
            Journal(today, 4, "Good focus this morning. The feedback call is set for Friday.", listOf("Sent the portfolio pieces")),
            Journal(ago(1), 3, "Long meetings, but got a walk in at lunch.", listOf("Walked 3 days in a row")),
            Journal(ago(2), 2, "Slept badly. Kept it simple.", emptyList()),
            Journal(ago(3), 4, "Built the bench frame with a friend.", listOf("Bench frame is up")),
        ))
        val lastWeek = Logic.weekId(now - 7 * 24 * 60 * 60_000L)
        Store.reviews.replaceAll(listOf(Review(lastWeek, mapOf("Career" to 2, "Work" to 3, "Health" to 3, "Home" to 4, "Family" to 4,
            "Money" to 3, "Learning" to 2, "Fun" to 3), focus = listOf("Portfolio", "Walk daily", "Finish the bench frame"))))
    }

    private val made = mutableMapOf<String, String>()

    private fun seedMade() {
        Store.made.replaceAll(emptyList())
        fun mk(key: String, kind: String, title: String, json: String) {
            made[key] = Workshop.make(kind, title, JSONObject().put("content", JSONObject(json))).first.id
        }
        mk("sheet", "sheet", "Workbench lights compared", """{"columns":["Light","Lumens","Length","Price","Plug-in"],
            "rows":[["T5 linkable 6-pack","2,200","4 ft","$42","Yes"],["LED shop light","5,000","4 ft","$36","Yes"],
            ["2-light strip","4,000","4 ft","$58","No"],["LED bar","1,500","2 ft","$29","Yes"],
            ["Wraparound 4 ft","4,400","4 ft","$31","No"],["Linkable 3 ft","3,200","3 ft","$24","Yes"]],
            "notes":"Sample data for the screenshot."}""")
        mk("chart", "chart", "Spending by month", """{"chart":"bar","labels":["Jul","Aug","Sep","Oct","Nov","Dec"],
            "series":[{"name":"Groceries","values":[420,390,455,410,480,300]},{"name":"Eating out","values":[180,240,150,210,260,120]}],
            "unit":"$"}""")
        mk("doc", "doc", "Workbench lighting plan", """{"markdown":"# Workbench lighting plan\n\nTwo **4 ft LED strips** over the bench and one at the back wall gives even light with no shadows on the vise.\n\n## What to buy\n\n- 3 × LED shop lights\n- 1 × 6-outlet power strip with switch\n- Ceiling hooks and chain\n\n> Mount the lights about 30 in above the bench top.\n\n| Item | Cost |\n|---|---|\n| Lights | $108 |\n| Strip and hooks | $22 |\n"}""")
        mk("list", "checklist", "Saturday garage job", """{"sections":[{"title":"Before","items":["[x] Measure the bench","Buy lights and hooks","Charge the drill"]},
            {"title":"On the day","items":[{"text":"Find the joists","note":"Stud finder in the red bin"},"Hang the chains","Mount and plug in"]}]}""")
        mk("model", "model", "Workbench", """{"units":"in","parts":[
            {"name":"Top","shape":"box","size":[72,30,1.5],"pos":[0,0,35.25],"color":"#C8A27A"},
            {"name":"Leg FL","shape":"box","size":[3.5,3.5,34.5],"pos":[-33,-11.5,17.25],"color":"#8E6B4A"},
            {"name":"Leg FR","shape":"box","size":[3.5,3.5,34.5],"pos":[33,-11.5,17.25],"color":"#8E6B4A"},
            {"name":"Leg BL","shape":"box","size":[3.5,3.5,34.5],"pos":[-33,11.5,17.25],"color":"#8E6B4A"},
            {"name":"Leg BR","shape":"box","size":[3.5,3.5,34.5],"pos":[33,11.5,17.25],"color":"#8E6B4A"},
            {"name":"Shelf","shape":"box","size":[66,26,0.75],"pos":[0,0,8],"color":"#B08B63"},
            {"name":"Vise screw","shape":"cylinder","size":[1.2,10],"pos":[-30,-17,33],"rot":[90,0,0],"color":"#9AA4AE"}]}""")
    }

    private fun shot(name: String, advanceMs: Long = 1200, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { LifeTheme { Box(Modifier.fillMaxSize()) { HudBackground(); content() } } }
        rule.mainClock.advanceTimeBy(advanceMs)
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    /** The app's screens, as MainActivity provides them, so a screen face draws the real screen. */
    @Composable
    private fun Screens(ctl: AtlasControl, content: @Composable () -> Unit) {
        val screens: @Composable (String, () -> Unit) -> Unit = { n, close ->
            when (n) {
                "life" -> LifeScreen(ctl, close)
                "career" -> CareerScreen(ctl, close)
                "hub" -> HubScreen(ctl, 0) {}
                else -> SetupScreen({}, {})
            }
        }
        CompositionLocalProvider(LocalScreens provides screens) { content() }
    }

    /** One of the app's screens, opened the way Jon opens it: as a face over the front door. */
    private fun screenShot(name: String, screen: String) {
        val ctl = AtlasControl(rule.activity)
        val id = FaceOps.screen(screen)!!.id
        shot(name) { Screens(ctl) { MadeScreen(id, {}, {}, gl = false) } }
    }

    private fun pinScreen(name: String) {
        val m = FaceOps.screen(name)!!
        Workshop.update(m.copy(spec = Face.setPinned(m.specJson, true).toString()))
    }

    @Test fun core() {
        val ctl = AtlasControl(rule.activity)
        shot("1-core") { AtlasScreen(ctl, 0) }
    }

    /** The whole Core screen on a tall canvas, to see everything below the fold. */
    @Test @Config(qualifiers = "w393dp-h1500dp-xxhdpi")
    fun coreFull() {
        val ctl = AtlasControl(rule.activity)
        shot("1b-core-full") { AtlasScreen(ctl, 0) }
    }

    @Test fun lifeToday() { LifeOps.openView.value = "today"; lifeShot("8-life-today") }
    @Test fun lifeGoals() { LifeOps.openView.value = "goals"; lifeShot("8b-life-goals") }
    @Test fun lifeHabits() { LifeOps.openView.value = "habits"; lifeShot("8c-life-habits") }
    @Test fun lifeJournal() { LifeOps.openView.value = "journal"; lifeShot("8d-life-journal") }

    @Test @Config(qualifiers = "w393dp-h1500dp-xxhdpi")
    fun lifeReview() {
        val now = System.currentTimeMillis()
        Store.reviews.upsert(Review(Logic.weekId(now), mapOf("Career" to 3, "Work" to 3, "Health" to 4, "Home" to 4, "Family" to 5,
            "Money" to 3, "Learning" to 3, "Fun" to 2), "- Sent the portfolio pieces", "- Two hours of status meetings",
            listOf("Two informational calls", "Run-walk three times", "Mount the bench lights")))
        LifeOps.openView.value = "review"; lifeShot("8e-life-review")
    }

    private fun lifeShot(name: String) = screenShot(name, "life")

    @Test @Config(qualifiers = "w393dp-h1700dp-xxhdpi")
    fun careerFull() = screenShot("2b-career-full", "career")

    @Test @Config(qualifiers = "w393dp-h2700dp-xxhdpi")
    fun systemsFull() = screenShot("4b-systems-full", "systems")

    @Test fun career() = screenShot("2-career", "career")

    @Test fun hub() = screenShot("3-hub", "hub")

    @Test fun systems() = screenShot("4-systems", "systems")

    @Test fun madeSheet() { shot("5-made-sheet") { MadeScreen(made["sheet"]!!, {}, {}, gl = false) } }
    @Test fun madeChart() { shot("5b-made-chart") { MadeScreen(made["chart"]!!, {}, {}, gl = false) } }
    @Test fun madeDoc() { shot("5c-made-doc") { MadeScreen(made["doc"]!!, {}, {}, gl = false) } }
    @Test fun madeChecklist() { shot("5d-made-checklist") { MadeScreen(made["list"]!!, {}, {}, gl = false) } }
    @Test fun madeModel() { shot("5e-made-model") { MadeScreen(made["model"]!!, {}, {}, gl = false) } }
    @Test fun madeLibrary() { shot("5f-made-library") { MadeLibrary() } }

    private fun seedConversation() {
        val now = System.currentTimeMillis()
        val sheet = made["sheet"]!!
        Store.chat.replaceAll(listOf(
            Msg(role = "jon", text = "Can you compare lights for the workbench?", ts = now - 26 * 60 * 60_000L),
            Msg(role = "atlas", text = "Here's a sheet of six. The **LED shop light** gives the most light for the money.", ts = now - 26 * 60 * 60_000L + 40_000,
                made = listOf(sheet)),
            Msg(role = "jon", text = "What should I get done before Friday?", ts = now - 9 * 60_000),
            Msg(role = "atlas", text = "Three things, in this order:\n\n1. Send the two portfolio pieces to Sam for feedback\n" +
                "2. Read over the *Studio North* role before the call\n3. Book the car service\n\nThe first one is this week's career step.", ts = now - 8 * 60_000),
            Msg(role = "jon", text = "Remind me about the car on Thursday", ts = now - 2 * 60_000),
            Msg(role = "atlas", text = "I can't reach my brain right now (timeout). Your notes, ideas and career log still save on the phone.",
                ts = now - 2 * 60_000 + 5_000, failed = true),
        ))
    }

    @Test fun conversation() {
        seedConversation()
        val ctl = AtlasControl(rule.activity)
        ctl.chatOpen = true
        shot("6-conversation") { AtlasScreen(ctl, 0) }
    }

    @Test fun conversationLive() {
        seedConversation()
        Store.chat.replaceAll(Store.chat.all.dropLast(1))
        Brain.thinking.value = true
        Brain.step.value = "Checking calendar"
        Brain.live.value = "Thursday's open after 2, so I'll set it for **2:30**. Want it as a"
        val ctl = AtlasControl(rule.activity)
        ctl.chatOpen = true
        try { shot("6b-conversation-live") { AtlasScreen(ctl, 0) } }
        finally { Brain.thinking.value = false; Brain.live.value = ""; Brain.step.value = "" }
    }

    @Test fun search() {
        shot("7-search") { Box(Modifier.fillMaxSize().padding(top = 40.dp)) { SearchPanel({}, {}, initial = "workbench") } }
    }

    @Test fun boot() {
        shot("0-boot", advanceMs = 2600) {
            BootSequence("1.0.9", listOf(
                BootCheck("NEXUS UPLINK") { true }, BootCheck("NEURAL ROUTER") { true }, BootCheck("VAULT MEMORY") { true },
                BootCheck("CALENDAR SYNC") { false }, BootCheck("HOME LINK") { null }, BootCheck("VOICE SYSTEMS") { true },
            )) {}
        }
    }

    // ---------- The front door and faces ----------

    private fun face(need: String, pinned: Boolean = false): String {
        val (title, spec) = Face.template(need)!!
        if (pinned) spec.put("pinned", true)
        return Workshop.make(Kind.FACE, title, spec).first.id
    }

    /** A face Atlas might build, with each kind of block it holds. Sample data only. */
    private fun richFace(): String = Workshop.make(Kind.FACE, "Workbench build", JSONObject("""{"need":"help me plan the workbench build this weekend","blocks":[
        {"type":"text","text":"Saturday morning is clear. The lumber run fits before lunch."},
        {"type":"checklist","title":"Steps","items":[{"text":"Cut list from the model","done":true},{"text":"Buy lumber and screws","due":"2026-12-12"},{"text":"Assemble the frame"},{"text":"Hang the lights"}]},
        {"type":"numbers","title":"Budget","items":[{"label":"Lumber","value":"118","unit":"$"},{"label":"Lights","value":"108","unit":"$"},{"label":"Hardware","value":"","unit":"$","note":"no quote yet"}]},
        {"type":"calendar","days":3},
        {"type":"scratch","title":"Notes","text":"Check the stud spacing before hanging the chains."},
        {"type":"actions","items":[{"label":"Shopping list","ask":"Turn the steps into a shopping list"},{"label":"Add to tasks","do":{"type":"add_task","title":"Buy lumber"}}]}
    ]}""")).first.id

    @Test fun coreDoor() {
        // The door with what Jon pinned (a face he built, and the Life and Career screens) and one face kept unpinned.
        face("Plan my day", pinned = true); face("Prep for an interview"); pinScreen("life"); pinScreen("career")
        Store.chat.replaceAll(emptyList())
        val ctl = AtlasControl(rule.activity)
        shot("9-door") { AtlasScreen(ctl, 0) }
    }

    @Test fun coreTourOn() {
        GuideState.setOn(true)
        try {
            val ctl = AtlasControl(rule.activity)
            shot("9b-door-tour") { AtlasScreen(ctl, 0) }
        } finally { GuideState.setOn(false) }
    }

    @Test fun faceRich() { val id = richFace(); shot("9c-face") { MadeScreen(id, {}, {}, gl = false) } }

    @Test @Config(qualifiers = "w393dp-h1400dp-xxhdpi")
    fun faceInterview() { val id = face("Prep for an interview"); shot("9d-face-interview") { MadeScreen(id, {}, {}, gl = false) } }

    @Test fun faceToday() { val id = face("Plan my day"); shot("9e-face-today") { MadeScreen(id, {}, {}, gl = false) } }

    // ---------- Tablet: worked out from the screen, no setting ----------

    /** The door on a tablet, kept to a readable width in the middle, as MainActivity does. */
    @Composable
    private fun TabletDoor(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.fillMaxHeight().widthIn(max = 760.dp)) { content() }
        }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletCore() {
        face("Plan my day", pinned = true); face("Prep for an interview"); pinScreen("life"); pinScreen("career"); pinScreen("hub")
        val ctl = AtlasControl(rule.activity)
        shot("10-tablet-core") { TabletDoor { AtlasScreen(ctl, 0) } }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletFace() { val id = richFace(); shot("10b-tablet-face") { MadeScreen(id, {}, {}, gl = false) } }

    @Test @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    fun tabletPortrait() {
        val ctl = AtlasControl(rule.activity)
        shot("10c-tablet-portrait") { TabletDoor { AtlasScreen(ctl, 0) } }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletLife() { LifeOps.openView.value = "today"; screenShot("10d-tablet-life", "life") }

    // ---------- Phase 2, the rest: collections, custom blocks, tidying from use, offered faces ----------

    /** A face that keeps its own records, adds them up, and has a small page of its own. Sample data only. */
    private fun recordsFace(): String {
        val id = Workshop.make(Kind.FACE, "Paying things down", JSONObject("""{"need":"get on top of what I owe","blocks":[
            {"type":"numbers","title":"Where it stands","items":[{"label":"Total owed","from":"debts.balance","op":"sum","unit":"$"},
                {"label":"Accounts","from":"debts.balance","op":"count"},{"label":"Monthly target","value":"","unit":"$","note":"not set yet"}]},
            {"type":"collection","title":"Debts","name":"debts","fields":["Lender",{"name":"Balance","type":"money"},{"name":"Due","type":"date"}]},
            {"type":"custom","title":"Payoff calculator","height":150,"reads":["collection:debts"],
             "html":"<style>body{font-family:sans-serif;color:#EBF5FF;margin:0}b{color:#30D158;font-size:22px}</style><div>Paying <b>$400</b> a month clears it in about <b>8 months</b>.</div>"}
        ]}""")).first
        FaceOps.ensureCollections(id)
        CollectionOps.add("debts", JSONObject("""{"Lender":"Card A","Balance":"1,240","Due":"2026-12-28"}"""))
        CollectionOps.add("debts", JSONObject("""{"Lender":"Car loan","Balance":"1,980","Due":"2027-01-05"}"""))
        return id.id
    }

    @Test @Config(qualifiers = "w393dp-h1400dp-xxhdpi")
    fun faceRecords() { val id = recordsFace(); shot("11-face-records") { MadeScreen(id, {}, {}, gl = false) } }

    @Test @Config(qualifiers = "w393dp-h1400dp-xxhdpi")
    fun faceTidy() {
        // Lived with for ten days: the steps get used every time; the budget and the buttons never do.
        val id = richFace()
        val spec = Face.spec(Store.made.get(id)!!.specJson)
        val keys = spec.blocks.map { it.key }
        val now = System.currentTimeMillis()
        var u = FaceUse(id)
        for (d in 10 downTo 1) {
            val t = now - d * Refine.DAY
            u = Refine.opened(u, keys, t)
            u = Refine.touched(u, spec.blocks.first { it.type == "checklist" }.key, t)
            u = Refine.touched(u, spec.blocks.first { it.type == "scratch" }.key, t)
        }
        Store.faceUse.upsert(u)
        shot("11b-face-tidy") { MadeScreen(id, {}, {}, gl = false) }
    }

    @Test fun coreOffer() {
        Store.offers.add(Offer(key = "invoice", need = "which invoices are still unpaid", reason = "You've come back to \"invoices\" on 3 different days lately."))
        val ctl = AtlasControl(rule.activity)
        shot("9f-door-offer") { AtlasScreen(ctl, 0) }
    }

    // ---------- The Research face: watch Atlas work, then the report ----------

    private val topic = "Compare heat pumps and gas furnaces for a small house"

    /** A research face part way through: reading sources, with the counters and clock moving. Sample data only. */
    private fun researchWorking(): String {
        val started = System.currentTimeMillis() - 94_000
        val spec = Research.startSpec(topic, started)
        val job = ResearchJob(id = "r-sample", topic = topic, stage = "Reading", sources = 7, blocks = 0,
            plan = listOf("What does each cost to run in a typical year?", "How well do heat pumps cope with long cold spells?",
                "What do the two cost to put in?", "Which rebates are there for heat pumps?"),
            step = 2,
            recent = listOf("Heat pump buying guide" to "https://example.org/buying-guide", "Cold-climate performance" to "https://example.org/cold-climate",
                "Running costs compared" to "https://example.com/running-costs"))
        return Workshop.make(Kind.FACE, topic, Research.applyProgress(spec, job, System.currentTimeMillis()), source = "research").first.id
    }

    /** The same face once the report is in: summary, key points, a chart, and the sources. Sample data only. */
    private fun researchDone(): String {
        val spec = Research.startSpec(topic, System.currentTimeMillis() - 260_000)
        val report = JSONObject("""{"title":"Heat pump or gas furnace","summary":"For a small, well-sealed house a heat pump usually costs less to run and also cools in summer. Gas still wins on upfront cost and in long, very cold spells.",
          "blocks":[
            {"type":"points","title":"What matters","items":["A heat pump moves heat instead of burning fuel, so it typically uses a third to half the energy [1]",
              "In long spells well below freezing, a cold-climate model or a backup heater keeps it comfortable [2]",
              "A furnace is cheaper to put in, but needs a separate air conditioner for summer [3]",
              "Rebates can cover a large part of a heat pump's installed price; check what your area offers [4]"]},
            {"type":"chart","title":"Typical yearly running cost (sample figures)","kind":"bar","unit":"$","labels":["Heat pump","Gas furnace","Electric baseboard"],"values":[780,1040,1620]},
            {"type":"numbers","title":"At a glance","items":[{"label":"Installed, heat pump","value":"9,000–14,000","unit":"$"},{"label":"Installed, furnace + AC","value":"7,000–11,000","unit":"$"},{"label":"Lifespan","value":"15–20","unit":"yrs"}]},
            {"type":"sources","items":[{"title":"How heat pumps work","url":"https://example.org/heat-pumps"},{"title":"Cold-climate performance","url":"https://example.org/cold-climate"},
              {"title":"Furnace and AC costs","url":"https://example.com/furnace-costs"},{"title":"Home energy rebates","url":"https://example.net/rebates"}]}]}""")
        val job = ResearchJob(id = "r-sample", topic = topic, state = "done", stage = "Done", sources = 4, blocks = 4,
            title = report.optString("title"), summary = report.optString("summary"), report = report)
        val done = Research.reportSpec(spec, job, System.currentTimeMillis() - 60_000)
        return Workshop.make(Kind.FACE, "Heat pump or gas furnace", done, source = "research").first.id
    }

    @Test @Config(qualifiers = "w393dp-h1300dp-xxhdpi")
    fun researchWorkingFace() { val id = researchWorking(); shot("12-research-working") { MadeScreen(id, {}, {}, gl = false) } }

    @Test @Config(qualifiers = "w393dp-h1600dp-xxhdpi")
    fun researchReport() { val id = researchDone(); shot("12b-research-report") { MadeScreen(id, {}, {}, gl = false) } }

    @Test fun researchAtWork() {
        researchWorking(); researchDone()
        Store.chat.replaceAll(emptyList())
        val ctl = AtlasControl(rule.activity)
        shot("12c-research-core") { AtlasScreen(ctl, 0) }
    }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletResearch() { val id = researchDone(); shot("12d-tablet-research") { MadeScreen(id, {}, {}, gl = false) } }

    @Test @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tabletResearchWorking() { val id = researchWorking(); shot("12e-tablet-research-working") { MadeScreen(id, {}, {}, gl = false) } }
}

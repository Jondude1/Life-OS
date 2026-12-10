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
import com.jondude.lifeos.ui.HubScreen
import com.jondude.lifeos.ui.HudBackground
import com.jondude.lifeos.ui.LifeTheme
import com.jondude.lifeos.ui.SetupScreen
import com.jondude.lifeos.ui.TabBar
import com.jondude.lifeos.ui.TabGlyph
import com.jondude.lifeos.make.Workshop
import com.jondude.lifeos.ui.made.MadeLibrary
import com.jondude.lifeos.ui.made.MadeScreen
import org.json.JSONObject
import org.junit.Before
import org.junit.Rule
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
        seedMade()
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

    @Composable
    private fun WithTabs(selected: Int, content: @Composable () -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) { content() }
            TabBar(listOf("Core" to TabGlyph.CORE, "Career" to TabGlyph.COMPASS, "Hub" to TabGlyph.CALENDAR, "Systems" to TabGlyph.GEAR),
                selected) {}
        }
    }

    @Test fun core() {
        val ctl = AtlasControl(rule.activity)
        shot("1-core") { WithTabs(0) { AtlasScreen(ctl, 0) } }
    }

    /** The whole Core screen on a tall canvas, to see everything below the fold. */
    @Test @Config(qualifiers = "w393dp-h1500dp-xxhdpi")
    fun coreFull() {
        val ctl = AtlasControl(rule.activity)
        shot("1b-core-full") { WithTabs(0) { AtlasScreen(ctl, 0) } }
    }

    @Test fun career() {
        val ctl = AtlasControl(rule.activity)
        shot("2-career") { WithTabs(1) { CareerScreen(ctl) {} } }
    }

    @Test fun hub() {
        val ctl = AtlasControl(rule.activity)
        shot("3-hub") { WithTabs(2) { HubScreen(ctl, 0) {} } }
    }

    @Test fun systems() {
        shot("4-systems") { WithTabs(3) { SetupScreen({}, {}) } }
    }

    @Test fun madeSheet() { shot("5-made-sheet") { MadeScreen(made["sheet"]!!, {}, {}, gl = false) } }
    @Test fun madeChart() { shot("5b-made-chart") { MadeScreen(made["chart"]!!, {}, {}, gl = false) } }
    @Test fun madeDoc() { shot("5c-made-doc") { MadeScreen(made["doc"]!!, {}, {}, gl = false) } }
    @Test fun madeChecklist() { shot("5d-made-checklist") { MadeScreen(made["list"]!!, {}, {}, gl = false) } }
    @Test fun madeModel() { shot("5e-made-model") { MadeScreen(made["model"]!!, {}, {}, gl = false) } }
    @Test fun madeLibrary() { shot("5f-made-library") { WithTabs(2) { MadeLibrary() } } }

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
        shot("6-conversation") { WithTabs(0) { AtlasScreen(ctl, 0) } }
    }

    @Test fun conversationLive() {
        seedConversation()
        Store.chat.replaceAll(Store.chat.all.dropLast(1))
        Brain.thinking.value = true
        Brain.step.value = "Checking calendar"
        Brain.live.value = "Thursday's open after 2, so I'll set it for **2:30**. Want it as a"
        val ctl = AtlasControl(rule.activity)
        ctl.chatOpen = true
        try { shot("6b-conversation-live") { WithTabs(0) { AtlasScreen(ctl, 0) } } }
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
}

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

    @Test fun boot() {
        shot("0-boot", advanceMs = 2600) {
            BootSequence("1.0.9", listOf(
                BootCheck("NEXUS UPLINK") { true }, BootCheck("NEURAL ROUTER") { true }, BootCheck("VAULT MEMORY") { true },
                BootCheck("CALENDAR SYNC") { false }, BootCheck("HOME LINK") { null }, BootCheck("VOICE SYSTEMS") { true },
            )) {}
        }
    }
}

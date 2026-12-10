package com.jondude.lifeos.reach

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jondude.lifeos.MainActivity
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Idea
import com.jondude.lifeos.core.Note
import com.jondude.lifeos.core.Store
import com.jondude.lifeos.ui.Body
import com.jondude.lifeos.ui.Holo
import com.jondude.lifeos.ui.HoloButton
import com.jondude.lifeos.ui.HoloField
import com.jondude.lifeos.ui.Label
import com.jondude.lifeos.ui.LifeTheme
import com.jondude.lifeos.ui.pressable
import kotlinx.coroutines.delay

/**
 * Share anything into Life OS from any app (a link, a job post, a paragraph), or jot an idea from the widget or a
 * long-press on the icon. A small card floats over whatever you were doing; one tap and you're back.
 */
class CaptureActivity : ComponentActivity() {
    companion object { const val NEW_IDEA = "com.jondude.lifeos.NEW_IDEA" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared = sharedText(intent)
        val jot = intent?.action == NEW_IDEA || shared.isBlank()
        setContent { LifeTheme { CaptureCard(shared, jot) } }
    }

    private fun sharedText(i: Intent?): String {
        if (i?.action != Intent.ACTION_SEND) return ""
        val subject = i.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty().trim()
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().trim()
        return listOf(subject, text).filter { it.isNotBlank() }.distinct().joinToString("\n").take(20_000)
    }

    private fun toAtlas(prompt: String) {
        startActivity(Intent(this, MainActivity::class.java).putExtra("open", "ask:$prompt")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun done(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        Widget.refresh(this)
        finish()
    }

    @Composable
    private fun CaptureCard(shared: String, jot: Boolean) {
        var text by remember { mutableStateOf(shared) }
        val focus = remember { FocusRequester() }
        LaunchedEffect(jot) { if (jot) { delay(200); runCatching { focus.requestFocus() } } }
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { finish() }, contentAlignment = Alignment.BottomCenter) {
            Column(Modifier.fillMaxWidth().imePadding().navigationBarsPadding().padding(12.dp)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .background(Color(0xFF0E1215), RoundedCornerShape(28.dp))
                .border(1.dp, Holo.stroke, RoundedCornerShape(28.dp))
                .padding(20.dp)) {
                Label(if (jot) "New idea" else "Send to Life OS", Holo.cyan)
                Spacer(Modifier.height(10.dp))
                if (jot) {
                    HoloField(text, { text = it }, "What's the idea?", Modifier.fillMaxWidth().focusRequester(focus), singleLine = false, minLines = 3)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HoloButton("Save idea", filled = true, enabled = text.isNotBlank()) {
                            Store.ideas.add(Idea(text = text.trim())); VaultSync.ideas(); done("Saved to your ideas")
                        }
                        HoloButton("Ask Atlas", enabled = text.isNotBlank()) { toAtlas(text.trim()) }
                    }
                } else {
                    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())
                        .background(Holo.glass, RoundedCornerShape(16.dp)).padding(12.dp)) {
                        Body(text, Holo.text2, 14)
                    }
                    Spacer(Modifier.height(14.dp))
                    Choice("Ask Atlas about this", "Atlas reads it and answers in the app", Holo.cyan) {
                        toAtlas("I'm sharing this with you. Tell me what matters in it for me, briefly.\n\n$text")
                    }
                    Choice("Save as an idea", "Goes to your idea inbox", Holo.purple) {
                        Store.ideas.add(Idea(text = text.trim())); VaultSync.ideas(); done("Saved to your ideas")
                    }
                    Choice("Save as a note", "Kept in Hub › Notes and the vault", Holo.yellow) {
                        val title = text.lineSequence().first().take(60).ifBlank { "Shared note" }
                        val n = Note(title = title, body = text.trim())
                        Store.notes.add(n); VaultSync.note(n); done("Saved to your notes")
                    }
                    Choice("Make something from it", "A sheet, checklist or doc, whichever fits", Holo.green) {
                        toAtlas("Make me something useful from this (a sheet, checklist or doc, whichever fits best) and show it to me.\n\n$text")
                    }
                }
            }
        }
    }

    @Composable
    private fun Choice(title: String, sub: String, color: Color, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).pressable(scaleTo = 0.98f, onClick = onClick)
            .background(Holo.glass, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(28.dp).background(color, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Holo.text, fontFamily = Holo.sans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Text(sub, color = Holo.text2, fontFamily = Holo.sans, fontSize = 12.5.sp)
            }
            Text("›", color = Holo.text3, fontSize = 20.sp)
        }
    }
}

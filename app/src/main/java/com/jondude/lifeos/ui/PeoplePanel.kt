package com.jondude.lifeos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.PeopleLogic
import com.jondude.lifeos.core.Person
import com.jondude.lifeos.core.Store

/** Career → People: the network behind the job search, with who to follow up with and when. */
@Composable
fun PeoplePanel(ctl: AtlasControl, goToAtlas: () -> Unit) {
    val people by Store.people.items.collectAsState()
    val today = Store.today()
    val now = System.currentTimeMillis()
    val due = PeopleLogic.due(people, today)
    var adding by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    val ordered = PeopleLogic.ordered(people, today)
    Panel(if (due.isNotEmpty()) "People · ${due.size} to follow up" else "People", accent = if (due.isNotEmpty()) Holo.amber else Holo.hairline) {
        if (people.isEmpty()) Body("The best leads usually come from talking to people. Add someone in a role you're curious about, " +
            "a past coworker or a mentor, and I'll help you keep in touch.", Holo.muted, 15)
        (if (showAll) ordered else ordered.take(6)).forEachIndexed { i, p ->
            if (i > 0) Hairline()
            PersonRow(p, today, now) { prompt -> goToAtlas(); ctl.chatOpen = true; ctl.send(prompt) }
        }
        if (ordered.size > 6) HoloButton(if (showAll) "Show less" else "Show all ${ordered.size}", color = Holo.muted) { showAll = !showAll }
        if (adding) NewPerson { adding = false } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Add someone", filled = people.isEmpty()) { adding = true }
            if (people.isNotEmpty()) HoloButton("Who should I reach out to?", color = Holo.muted) {
                goToAtlas(); ctl.chatOpen = true
                ctl.send("Look at my people, roles and compass and suggest who I should reach out to this week and why. " +
                    "Then offer to draft a short message to the first one.")
            }
        }
    }
}

@Composable
private fun PersonRow(p: Person, today: String, now: Long, ask: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val isDue = p.next.isNotBlank() && p.next <= today
    Column(Modifier.fillMaxWidth().pressable(scaleTo = 0.99f, haptic = false) { open = !open }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).background(Holo.cyan.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Body(p.name.split(" ").mapNotNull { it.firstOrNull()?.uppercase() }.take(2).joinToString(""), Holo.cyan, 13, weight = FontWeight.SemiBold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Body(p.name, Holo.text, 16, weight = FontWeight.SemiBold)
                val sub = listOf(p.role, p.company).filter { it.isNotBlank() }.joinToString(" · ")
                Body(if (sub.isBlank()) PeopleLogic.lastLabel(p, now) else "$sub · ${PeopleLogic.lastLabel(p, now)}", Holo.text3, 12)
            }
            if (p.next.isNotBlank()) Pill(if (isDue) "Follow up" else "Follow up ${p.next.substring(5)}", if (isDue) Holo.amber else Holo.text2)
        }
        if (open) {
            if (p.how.isNotBlank()) Body("How you know them: ${p.how}", Holo.text2, 13)
            if (p.notes.isNotBlank()) p.notes.lines().takeLast(5).forEach { Body(it, Holo.text2, 13) }
            HoloField(note, { note = it }, "What did you talk about?", singleLine = false)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Talked today", color = Holo.green) {
                    Store.people.upsert(PeopleLogic.logContact(p, today, System.currentTimeMillis(), note)); note = ""; VaultSync.people()
                }
                HoloButton("Remind me in a week", color = Holo.muted) {
                    Store.people.upsert(p.copy(next = PeopleLogic.addDays(today, 7))); VaultSync.people()
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HoloButton("Draft a note") {
                    ask("Draft a short, friendly message from me to ${p.name}" +
                        (if (p.company.isNotBlank()) " at ${p.company}" else "") + " to keep in touch, using what my people notes say about them. " +
                        "Keep it under 80 words. I'll send it myself.")
                }
                HoloButton("Remove", color = Holo.muted) { Store.people.remove(p.id); VaultSync.people() }
            }
        }
    }
}

@Composable
private fun NewPerson(close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var company by remember { mutableStateOf("") }
    var how by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
        Label("Add someone", Holo.text3)
        HoloField(name, { name = it }, "Name")
        HoloField(role, { role = it }, "Their role (optional)")
        HoloField(company, { company = it }, "Company (optional)")
        HoloField(how, { how = it }, "How you know them (optional)")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HoloButton("Add", filled = true, enabled = name.isNotBlank()) {
                Store.people.add(Person(name = name.trim(), role = role.trim(), company = company.trim(), how = how.trim(),
                    next = PeopleLogic.addDays(Store.today(), 7)))
                VaultSync.people(); close()
            }
            HoloButton("Cancel", color = Holo.muted) { close() }
        }
    }
}

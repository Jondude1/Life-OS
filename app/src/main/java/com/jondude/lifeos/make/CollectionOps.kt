package com.jondude.lifeos.make

import com.jondude.lifeos.brain.VaultSync
import com.jondude.lifeos.core.Store
import org.json.JSONObject

/** Collections kept on the phone: make one, add, change and remove records, each change mirrored to the vault. */
object CollectionOps {
    fun def(name: String): CollectionDef? = Collections.slug(name).let { s ->
        Store.collections.get(s) ?: Store.collections.all.firstOrNull { it.title.equals(name.trim(), true) }
    }

    fun records(name: String): List<Rec> = def(name)?.let { Collections.rows(it, Store.records.all) } ?: emptyList()

    /**
     * Makes the collection when it's new. When it already exists, fields it doesn't have yet are added, and nothing
     * is ever taken away, so records stay readable. Returns the collection and whether it was new.
     */
    fun ensure(d: CollectionDef): Pair<CollectionDef, Boolean> {
        val old = Store.collections.get(d.name)
        if (old == null) {
            Store.collections.add(d)
            VaultSync.collection(d.name)
            return d to true
        }
        val extra = d.fields.filter { f -> old.fields.none { it.name == f.name } }
        if (extra.isEmpty()) return old to false
        val merged = old.copy(fields = (old.fields + extra).take(Collections.MAX_FIELDS))
        Store.collections.upsert(merged)
        VaultSync.collection(d.name)
        return merged to false
    }

    fun add(name: String, raw: JSONObject): Rec {
        val d = def(name) ?: throw SpecError("there's no \"$name\" collection yet")
        if (Store.records.all.count { it.coll == d.name } >= Collections.MAX_RECORDS) throw SpecError("${d.title} is full")
        val v = Collections.values(d, raw)
        if (d.fields.none { v.optString(it.name).isNotBlank() }) throw SpecError("a record needs at least one value")
        val r = Rec(coll = d.name, values = v)
        Store.records.add(r)
        VaultSync.collection(d.name)
        return r
    }

    fun update(r: Rec, raw: JSONObject): Rec {
        val d = def(r.coll) ?: throw SpecError("that collection is gone")
        val n = r.copy(values = Collections.values(d, raw, r.values), updated = System.currentTimeMillis())
        Store.records.upsert(n)
        VaultSync.collection(d.name)
        return n
    }

    fun put(r: Rec) { Store.records.upsert(r); VaultSync.collection(r.coll) }

    fun remove(id: String) {
        val r = Store.records.get(id) ?: return
        Store.records.remove(id)
        VaultSync.collection(r.coll)
    }

    /** Takes a collection away only while it holds nothing, so an undo can never lose records. */
    fun dropIfEmpty(name: String): Boolean {
        val d = def(name) ?: return false
        if (Store.records.all.any { it.coll == d.name }) return false
        Store.collections.remove(d.name)
        return true
    }
}

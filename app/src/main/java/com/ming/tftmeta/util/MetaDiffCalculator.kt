package com.ming.tftmeta.util

import com.ming.tftmeta.model.TeamComp

/** Human-readable differences between two meta snapshots (used by the update banner). */
object MetaDiffCalculator {

    fun changes(old: List<TeamComp>, new: List<TeamComp>): List<String> {
        val oldById = old.associateBy { it.id }
        val newById = new.associateBy { it.id }
        val tierMoves = new.mapNotNull { comp ->
            val prev = oldById[comp.id] ?: return@mapNotNull null
            if (prev.tier == comp.tier) null
            else "${comp.name}: ${prev.tier.label} → ${comp.tier.label}"
        }
        val added = new.count { it.id !in oldById }
        val removed = old.count { it.id !in newById }
        return buildList {
            addAll(tierMoves.take(8))
            if (added > 0) add("+$added đội hình mới")
            if (removed > 0) add("-$removed đội hình cũ")
        }
    }
}

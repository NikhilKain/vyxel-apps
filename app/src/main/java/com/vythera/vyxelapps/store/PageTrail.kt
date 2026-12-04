package com.vythera.vyxelapps.store

/** Pages remember where they were opened, including legacy add/edit flows. */
internal data class PageTrail(val current: String = "", val ancestors: List<String> = emptyList()) {
    fun open(target: String): PageTrail {
        if(target.isBlank()) return back()
        if(target==current) return this
        val existing=ancestors.indexOf(target)
        return if(existing>=0) PageTrail(target,ancestors.take(existing))
        else PageTrail(target,ancestors+listOf(current).filter {it.isNotBlank()})
    }

    fun back(): PageTrail = if(ancestors.isNotEmpty()) PageTrail(ancestors.last(),ancestors.dropLast(1))
        else PageTrail(when(current) {
            "Add repository" -> "Custom repos"
            "Track an installed app" -> "Updates and installed"
            else -> ""
        })
}

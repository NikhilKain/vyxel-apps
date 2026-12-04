package com.vythera.vyxelapps

/** Saved names outlive enums: old backups must not resurrect removed providers. */
internal fun isRemovedSource(raw: String?): Boolean =
    raw?.lowercase() in setOf("play", "patched")

internal fun retainedSourceNames(names: Set<String>): Set<String> =
    names.filterNot(::isRemovedSource).toSet()

/** A store link is offered only after the remaining sources found no installable file. */
internal fun needsPlayStoreLink(installer: String?, downloadUrl: String?): Boolean =
    installer == "com.android.vending" && downloadUrl.isNullOrBlank()

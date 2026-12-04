package com.vythera.vyxelapps.expressive.data.model

/** A device-only row has no verified store identity yet. */
val AppItem.isDeviceOnly: Boolean
    get() = id.startsWith("installed:") && sourceCodeUrl.isNullOrBlank() &&
        website.isNullOrBlank() && downloadUrl.isNullOrBlank()
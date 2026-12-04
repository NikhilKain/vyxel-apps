package com.vythera.vyxelapps.updater

import retrofit2.http.GET
import retrofit2.http.Path

interface GitLabScanService {
    @GET("api/v4/projects/{user}%2F{repo}/releases")
    suspend fun getReleases(
        @Path("user") user: String,
        @Path("repo") repo: String
    ): List<GitLabRelease>

    /** Only the numeric id is read: uploads in release notes are served under it. */
    @GET("api/v4/projects/{user}%2F{repo}")
    suspend fun getProject(
        @Path("user") user: String,
        @Path("repo") repo: String
    ): GitLabProject
}

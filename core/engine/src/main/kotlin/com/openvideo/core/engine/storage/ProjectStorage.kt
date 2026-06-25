package com.openvideo.core.engine.storage

import android.content.Context
import com.openvideo.core.model.Project
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class ProjectStorage(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        classDiscriminator = "__type"
    }

    private val projectsDir: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun save(project: Project): File {
        val file = File(projectsDir, "${project.id}.openvideo.json")
        file.writeText(json.encodeToString(project))
        return file
    }

    fun load(file: File): Project? = runCatching {
        json.decodeFromString<Project>(file.readText())
    }.getOrNull()

    fun list(): List<File> =
        projectsDir.listFiles { f -> f.isFile && f.name.endsWith(".openvideo.json") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
}

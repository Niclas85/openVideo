package com.openvideo.core.engine.storage

import android.content.Context
import com.openvideo.core.model.Project
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class StoredProjectSummary(
    val id: String,
    val name: String,
    val modifiedAtMillis: Long,
)

class ProjectStorage(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        classDiscriminator = "__type"
    }

    private val projectsDir: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun save(project: Project): File {
        require(SAFE_PROJECT_ID.matches(project.id)) { "Invalid project id" }
        val file = File(projectsDir, "${project.id}.openvideo.json")
        val temporary = File(projectsDir, "${project.id}.openvideo.json.tmp")
        temporary.writeText(json.encodeToString(project))
        try {
            try {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } catch (t: Throwable) {
            temporary.delete()
            throw t
        }
        return file
    }

    fun load(file: File): Project? = runCatching {
        json.decodeFromString<Project>(file.readText())
    }.getOrNull()

    fun loadById(projectId: String): Project? {
        if (!SAFE_PROJECT_ID.matches(projectId)) return null
        return load(File(projectsDir, "$projectId.openvideo.json"))
            ?.takeIf { it.id == projectId }
    }

    fun loadLatest(): Project? =
        list().firstNotNullOfOrNull(::load)

    fun list(): List<File> =
        projectsDir.listFiles { f -> f.isFile && f.name.endsWith(".openvideo.json") }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()

    fun summaries(): List<StoredProjectSummary> =
        list().mapNotNull { file ->
            load(file)?.let { project ->
                StoredProjectSummary(
                    id = project.id,
                    name = project.name,
                    modifiedAtMillis = file.lastModified(),
                )
            }
        }

    private companion object {
        val SAFE_PROJECT_ID = Regex("[A-Za-z0-9._-]{1,128}")
    }
}

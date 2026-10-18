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

class ProjectStorage internal constructor(private val filesDir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val json = Json {
        prettyPrint = true
        // Dynamic defaults (for example createdAtMillis) must survive a round trip.
        encodeDefaults = true
        ignoreUnknownKeys = true
        classDiscriminator = "__type"
    }

    private val projectsDir: File
        get() = File(filesDir, "projects").apply { mkdirs() }

    @Synchronized
    fun save(project: Project): File {
        require(SAFE_PROJECT_ID.matches(project.id)) { "Invalid project id" }
        val file = File(projectsDir, "${project.id}.openvideo.json")
        // Separate storage instances must not share a partially written file.
        val temporary = File.createTempFile("project-${project.id}.", ".tmp", projectsDir)
        try {
            temporary.writeText(json.encodeToString(project))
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

    @Synchronized
    fun rename(projectId: String, name: String): Project {
        val project = requireNotNull(loadById(projectId)) { "Projekt nicht gefunden" }
        val cleanName = name.trim().take(100)
        require(cleanName.isNotEmpty()) { "Bitte einen Projektnamen eingeben" }
        return project.copy(name = cleanName).also { save(it) }
    }

    @Synchronized
    fun duplicate(projectId: String): Project {
        val project = requireNotNull(loadById(projectId)) { "Projekt nicht gefunden" }
        return project.copy(id = java.util.UUID.randomUUID().toString(),
            name = "${project.name.take(90)} – Kopie", createdAtMillis = System.currentTimeMillis())
            .also { save(it) }
    }

    /** Recoverable deletion: keep the project in private trash, never touch source media. */
    @Synchronized
    fun moveToTrash(projectId: String) {
        require(SAFE_PROJECT_ID.matches(projectId)) { "Invalid project id" }
        val trash = File(filesDir, "project-trash").apply { mkdirs() }
        Files.move(File(projectsDir, "$projectId.openvideo.json").toPath(),
            File(trash, "$projectId.openvideo.json").toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    @Synchronized
    fun restoreFromTrash(projectId: String) {
        require(SAFE_PROJECT_ID.matches(projectId)) { "Invalid project id" }
        Files.move(File(filesDir, "project-trash/$projectId.openvideo.json").toPath(),
            File(projectsDir, "$projectId.openvideo.json").toPath())
    }

    fun trashSummaries(): List<StoredProjectSummary> =
        File(filesDir, "project-trash").listFiles { file -> file.name.endsWith(".openvideo.json") }
            ?.sortedByDescending { it.lastModified() }?.mapNotNull { file ->
                load(file)?.let { StoredProjectSummary(it.id, it.name, file.lastModified()) }
            }.orEmpty()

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

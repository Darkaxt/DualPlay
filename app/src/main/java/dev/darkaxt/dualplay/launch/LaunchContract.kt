/*
 * DualPlay — external launch contract (G-Shop and other launchers). GPL-3.0-or-later.
 */
package dev.darkaxt.dualplay.launch

import dev.darkaxt.dualplay.CoreRegistry
import dev.darkaxt.dualplay.CoreSpec
import dev.darkaxt.dualplay.library.GameSystem
import dev.darkaxt.dualplay.library.RomResolver

/**
 * Version 1 of the launch contract, documented in `docs/launch-contract.md`. A caller sends [ACTION] with the ROM as
 * the intent data (`content://` with a read grant, or `file://`) and the extras below. Every field is checked before
 * anything is read; a rejected launch names its [Rejection.code].
 */
object LaunchContract {
    const val VERSION = 1

    const val ACTION = "dev.darkaxt.dualplay.action.LAUNCH_GAME"
    const val EXTRA_VERSION = "dev.darkaxt.dualplay.extra.CONTRACT_VERSION"
    const val EXTRA_SYSTEM = "dev.darkaxt.dualplay.extra.SYSTEM"
    const val EXTRA_CORE = "dev.darkaxt.dualplay.extra.CORE"
    const val EXTRA_TITLE = "dev.darkaxt.dualplay.extra.TITLE"
    const val EXTRA_GAME_ID = "dev.darkaxt.dualplay.extra.GAME_ID"

    /** Result extras (set when the caller used startActivityForResult). */
    const val EXTRA_ERROR = "dev.darkaxt.dualplay.extra.ERROR"
    const val EXTRA_ERROR_MESSAGE = "dev.darkaxt.dualplay.extra.ERROR_MESSAGE"

    const val MAX_TITLE = 120

    data class Request(
        val scheme: String,
        val system: GameSystem,
        val core: CoreSpec,
        /** Name used for saves and settings; `null` means "the ROM's file name". */
        val title: String?,
        val gameId: String?,
    )

    data class Rejection(val code: String, val message: String)

    /** Validates the fields of a launch; [Result.success] holds the request, failure holds a [RejectionException]. */
    fun validate(version: Int?, scheme: String?, system: String?, core: String?, title: String?, gameId: String?): Result<Request> {
        fun reject(code: String, message: String) = Result.failure<Request>(RejectionException(Rejection(code, message)))
        if (version == null) return reject("missing_version", "$EXTRA_VERSION is required (int, current $VERSION).")
        if (version != VERSION) return reject("unsupported_version", "Contract version $version is not supported; this DualPlay speaks $VERSION.")
        val normalizedScheme = scheme?.lowercase()
        if (normalizedScheme == null) return reject("missing_rom", "The ROM must be the intent data (content:// or file://).")
        if (normalizedScheme !in SCHEMES) return reject("unsupported_scheme", "ROM scheme '$scheme' is not supported; use content:// or file://.")
        if (system.isNullOrBlank()) return reject("missing_system", "$EXTRA_SYSTEM is required (${systemIds()}).")
        val gameSystem = GameSystem.entries.firstOrNull { it.folder == system }
            ?: return reject("unknown_system", "Unknown system '$system'; supported: ${systemIds()}.")
        if (core.isNullOrBlank()) return reject("missing_core", "$EXTRA_CORE is required (${coreIds()}).")
        val coreSpec = CoreRegistry.byId(core)
            ?: return reject("unknown_core", "Unknown core '$core'; supported: ${coreIds()}.")
        if (coreSpec != gameSystem.core) {
            return reject("core_mismatch", "Core '$core' does not run '$system'; use '${gameSystem.core.id}'.")
        }
        val cleanTitle = title?.trim()?.takeIf(String::isNotEmpty)
        if (cleanTitle != null && cleanTitle.length > MAX_TITLE) return reject("invalid_title", "$EXTRA_TITLE is longer than $MAX_TITLE characters.")
        return Result.success(Request(normalizedScheme, gameSystem, coreSpec, cleanTitle, gameId?.take(MAX_TITLE)))
    }

    /** Checks the ROM's file name against the core; archives are opened later and must hold a matching ROM. */
    fun checkRomName(name: String, request: Request): Rejection? {
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension in request.core.extensions || extension in RomResolver.ARCHIVE_EXTENSIONS) return null
        val accepted = (request.core.extensions + RomResolver.ARCHIVE_EXTENSIONS).sorted().joinToString()
        return Rejection("unsupported_format", "'$name' is not a ${request.system.label} ROM ($accepted).")
    }

    class RejectionException(val rejection: Rejection) : Exception(rejection.message)

    private val SCHEMES = setOf("content", "file")
    private fun systemIds() = GameSystem.entries.joinToString { it.folder }
    private fun coreIds() = CoreRegistry.all.joinToString { it.id }
}

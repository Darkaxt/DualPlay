package dev.darkaxt.dualplay.launch

import dev.darkaxt.dualplay.CoreRegistry
import dev.darkaxt.dualplay.library.GameSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LaunchContractTest {

    private fun code(version: Int? = 1, scheme: String? = "content", system: String? = "gba", core: String? = "mgba", title: String? = null) =
        LaunchContract.validate(version, scheme, system, core, title, null)
            .exceptionOrNull()?.let { (it as LaunchContract.RejectionException).rejection.code }

    @Test fun acceptsEverySystemWithItsCore() {
        for (system in GameSystem.entries) {
            val request = LaunchContract.validate(1, "content", system.folder, system.core.id, " Pokemon Unbound ", "gs-42").getOrThrow()
            assertEquals(system, request.system)
            assertEquals(system.core, request.core)
            assertEquals("Pokemon Unbound", request.title)
            assertEquals("gs-42", request.gameId)
        }
    }

    @Test fun acceptsFileScheme() = assertNull(code(scheme = "FILE"))

    @Test fun blankTitleMeansFileName() =
        assertNull(LaunchContract.validate(1, "content", "gb", "gambatte", "  ", null).getOrThrow().title)

    @Test fun rejectsMissingOrOtherVersion() {
        assertEquals("missing_version", code(version = null))
        assertEquals("unsupported_version", code(version = 2))
        assertEquals("unsupported_version", code(version = 0))
    }

    @Test fun rejectsMissingOrForeignRom() {
        assertEquals("missing_rom", code(scheme = null))
        assertEquals("unsupported_scheme", code(scheme = "https"))
    }

    @Test fun rejectsUnknownSystem() {
        assertEquals("missing_system", code(system = null))
        assertEquals("unknown_system", code(system = "snes"))
        assertEquals("unknown_system", code(system = "GBA"))
    }

    @Test fun rejectsUnknownOrMismatchedCore() {
        assertEquals("missing_core", code(core = ""))
        assertEquals("unknown_core", code(core = "snes9x"))
        assertEquals("core_mismatch", code(system = "gba", core = "gambatte"))
        assertEquals("core_mismatch", code(system = "nds", core = "mgba"))
    }

    @Test fun rejectsOverlongTitle() = assertEquals("invalid_title", code(title = "x".repeat(LaunchContract.MAX_TITLE + 1)))

    @Test fun checksRomNamesAgainstTheCore() {
        val gba = LaunchContract.validate(1, "content", "gba", "mgba", null, null).getOrThrow()
        assertNull(LaunchContract.checkRomName("Pokemon Unbound.GBA", gba))
        assertNull(LaunchContract.checkRomName("Pokemon Unbound.zip", gba))
        assertNull(LaunchContract.checkRomName("Pokemon Unbound.7z", gba))
        assertEquals("unsupported_format", LaunchContract.checkRomName("Tetris.gb", gba)?.code)
        assertEquals("unsupported_format", LaunchContract.checkRomName("noextension", gba)?.code)
        val gbc = LaunchContract.validate(1, "content", "gbc", CoreRegistry.GAMBATTE.id, null, null).getOrThrow()
        assertNull(LaunchContract.checkRomName("Tetris.gb", gbc))
    }
}

/*
 * DualPlay — external launch entry point (G-Shop and other launchers). GPL-3.0-or-later.
 */
package dev.darkaxt.dualplay.launch

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import dev.darkaxt.dualplay.GameActivity
import dev.darkaxt.dualplay.library.RomResolver
import dev.darkaxt.dualplay.ui.Accent
import dev.darkaxt.dualplay.ui.DualPlayTheme
import dev.darkaxt.dualplay.ui.MenuRow
import dev.darkaxt.dualplay.ui.rememberInitialFocus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

/**
 * Receives [LaunchContract.ACTION], validates it, makes the ROM a local file (a `content://` ROM is copied into the
 * cache; archives are extracted) and hands it to [GameActivity]. A rejected launch is shown with its code and returned
 * to a caller that asked for a result.
 */
class LaunchActivity : ComponentActivity() {

    private var title by mutableStateOf("DualPlay")
    private var subtitle by mutableStateOf<String?>(null)
    private var bytes by mutableStateOf(0L)
    private var failure by mutableStateOf<LaunchContract.Rejection?>(null)

    private val resolver by lazy { RomResolver(File(cacheDir, "extracted")) }

    private val debuggable: Boolean
        get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DualPlayTheme { Screen() } }
        if (savedInstanceState != null) return
        val launch = intent
        val request = LaunchContract.validate(
            version = contractVersion(launch),
            scheme = launch.data?.scheme,
            system = launch.getStringExtra(LaunchContract.EXTRA_SYSTEM),
            core = launch.getStringExtra(LaunchContract.EXTRA_CORE),
            title = launch.getStringExtra(LaunchContract.EXTRA_TITLE),
            gameId = launch.getStringExtra(LaunchContract.EXTRA_GAME_ID),
        ).getOrElse { error ->
            reject((error as LaunchContract.RejectionException).rejection)
            return
        }
        val uri = launch.data!!
        title = request.title ?: "DualPlay"
        subtitle = request.system.label
        Log.i(TAG, "launch contract v${LaunchContract.VERSION} accepted caller=${callingPackage ?: referrer?.host} " +
            "system=${request.system.folder} core=${request.core.id} scheme=${request.scheme} gameId=${request.gameId}")
        lifecycleScope.launch {
            val started = System.nanoTime()
            val prepared = try {
                withContext(Dispatchers.IO) { prepare(uri, request) }
            } catch (error: LaunchContract.RejectionException) {
                reject(error.rejection)
                return@launch
            }
            Log.i(TAG, "launch contract ROM ready ${prepared.rom.name} bytes=${prepared.rom.length()} " +
                "ms=${(System.nanoTime() - started) / 1_000_000}")
            val game = Intent(this@LaunchActivity, GameActivity::class.java)
                .putExtra("rom", prepared.rom.absolutePath)
                .putExtra("core", request.core.id)
                .putExtra("title", prepared.title)
            if (debuggable) {
                for (key in listOf("selfTest", "testCoreSet", "testGameSet")) launch.getStringExtra(key)?.let { game.putExtra(key, it) }
            }
            setResult(RESULT_OK)
            startActivity(game)
            finish()
        }
    }

    /** The version extra as an int; a decimal string (as `am start --es` sends) is accepted too. */
    @Suppress("DEPRECATION")
    private fun contractVersion(launch: Intent): Int? = when (val value = launch.extras?.get(LaunchContract.EXTRA_VERSION)) {
        is Int -> value
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    private class Prepared(val rom: File, val title: String)

    /** Turns the intent's ROM into a playable local file. Runs off the main thread. */
    private fun prepare(uri: Uri, request: LaunchContract.Request): Prepared {
        fun fail(code: String, message: String): Nothing =
            throw LaunchContract.RejectionException(LaunchContract.Rejection(code, message))

        val source: File
        // A copied ROM's extraction is cached by its content, so relaunching the same archive skips extraction.
        var contentKey: String? = null
        val name: String
        if (request.scheme == "file") {
            if (!Environment.isExternalStorageManager()) {
                fail("no_storage_access", "DualPlay has no all-files access for file:// ROMs; pass a content:// URI with a read grant.")
            }
            source = File(uri.path ?: fail("unreadable_rom", "file:// URI has no path."))
            name = source.name
            LaunchContract.checkRomName(name, request)?.let { throw LaunchContract.RejectionException(it) }
            if (!source.isFile || !source.canRead()) fail("unreadable_rom", "Cannot read ${source.name}.")
        } else {
            name = displayName(uri)
            LaunchContract.checkRomName(name, request)?.let { throw LaunchContract.RejectionException(it) }
            val slot = File(cacheDir, "launch")
            slot.deleteRecursively()
            slot.mkdirs()
            source = File(slot, name)
            try {
                val input = contentResolver.openInputStream(uri) ?: fail("unreadable_rom", "The provider returned no stream.")
                input.use { stream ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    source.outputStream().buffered(1 shl 20).use { out ->
                        val buffer = ByteArray(1 shl 16)
                        var total = 0L
                        var reported = 0L
                        while (true) {
                            val read = stream.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            total += read
                            if (total - reported >= (4 shl 20)) {
                                reported = total
                                runOnUiThread { bytes = total }
                            }
                        }
                    }
                    contentKey = "content-" + digest.digest().joinToString("") { "%02x".format(it) }.take(32)
                }
            } catch (error: SecurityException) {
                fail("permission_denied", "No read grant for the ROM URI (add FLAG_GRANT_READ_URI_PERMISSION).")
            } catch (error: FileNotFoundException) {
                fail("unreadable_rom", "The provider could not open the ROM: ${error.message}")
            } catch (error: IOException) {
                fail("unreadable_rom", "Copying the ROM failed: ${error.message}")
            }
        }
        val playable = try {
            resolver.resolve(source, request.core.extensions, contentKey) { written -> runOnUiThread { bytes = written } }
        } catch (error: RomResolver.ResolveException) {
            fail("no_rom_in_archive", error.message ?: "No ${request.system.label} ROM inside $name.")
        } catch (error: IOException) {
            fail("unreadable_rom", "Opening $name failed: ${error.message}")
        }
        // An archive copied from a provider is only a carrier once extracted.
        if (request.scheme == "content" && playable != source) source.delete()
        return Prepared(playable, request.title ?: name.substringBeforeLast('.'))
    }

    /** The provider's display name, else the URI's last segment; never a path. */
    private fun displayName(uri: Uri): String {
        val provided = try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
        // A document id such as "primary:ROMs/gba/Game.gba" ends in the file name after its last ':' or '/'.
        val segment = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
        Log.i(TAG, "launch contract ROM name provided=$provided segment=$segment")
        val leaf = (provided ?: segment).orEmpty().substringAfterLast('/').substringAfterLast('\\').trim()
        return leaf.replace(Regex("[\\u0000-\\u001f]"), "").takeIf { it.isNotEmpty() && it != "." && it != ".." }
            ?: throw LaunchContract.RejectionException(LaunchContract.Rejection("unsupported_format", "The ROM has no file name."))
    }

    private fun reject(rejection: LaunchContract.Rejection) {
        Log.w(TAG, "launch contract rejected code=${rejection.code} caller=${callingPackage ?: referrer?.host}: ${rejection.message}")
        setResult(RESULT_CANCELED, Intent()
            .putExtra(LaunchContract.EXTRA_ERROR, rejection.code)
            .putExtra(LaunchContract.EXTRA_ERROR_MESSAGE, rejection.message))
        failure = rejection
    }

    @androidx.compose.runtime.Composable
    private fun Screen() {
        Column(Modifier.fillMaxSize().background(Color(0xFF0E1113)).padding(horizontal = 48.dp, vertical = 28.dp)) {
            Text(title, color = Accent, fontSize = 30.sp)
            subtitle?.let { Text(it, color = Color(0xFF9AA5A0), fontSize = 16.sp) }
            Column(Modifier.padding(top = 16.dp)) {
                val error = failure
                if (error == null) {
                    Text("Preparing… ${bytes / (1 shl 20)} MB", color = Color(0xFFE4E8E6), fontSize = 20.sp)
                } else {
                    val focus = rememberInitialFocus()
                    BackHandler { finish() }
                    Text("Could not launch (${error.code})", color = Color(0xFFE8A0A0), fontSize = 20.sp)
                    Text(error.message, color = Color(0xFFE4E8E6), fontSize = 16.sp)
                    Column(Modifier.padding(top = 16.dp)) {
                        MenuRow("Close", Modifier.focusRequester(focus)) { finish() }
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG = GameActivity.TAG
    }
}

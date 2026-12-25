package org.vetalguru.moneylog.screens

import java.util.concurrent.Executor
import org.vetalguru.moneylog.client.FolderAddress
import org.vetalguru.moneylog.client.FolderBooks
import org.vetalguru.moneylog.client.FolderBooks.Companion.FolderTakenException
import org.vetalguru.moneylog.client.FolderBooks.Companion.UnknownCodeException
import org.vetalguru.moneylog.client.Store
import org.vetalguru.offlinesync.NewerFormatException
import org.vetalguru.offlinesync.SpaceMissingException
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.StorageException
import org.vetalguru.offlinesync.WrongKeyException

enum class FolderProblem {
    BAD_ADDRESS,
    UNREACHABLE,

    /** The name, the password or the rights. */
    DENIED,
    FULL,

    /** It has books already: their code is needed. */
    TAKEN,
    WRONG_CODE,

    /** The books are not in it any more: emptied, or another disk is mounted there. */
    EMPTY,
    NEWER,
    OTHER,

    /** It worked, but the clocks differ, and the later change wins by the clock. */
    CLOCK,
}

data class FolderState(
    /** The folder's address, or null when none is connected. */
    val address: String? = null,
    val user: String = "",
    /** Opens the records in the folder on another device. */
    val code: String = "",
    /** The code was made just now: time to put it away. */
    val fresh: Boolean = false,
    val running: Boolean = false,
    val last: Long? = null,
    val waiting: Int = 0,
    val problem: FolderProblem? = null,
)

/**
 * The books in a folder on a NAS, with no server. The password and the code
 * stay in this device's own settings: they are neither synced nor copied.
 */
class FolderModel(
    private val store: Store,
    private val prefs: Prefs,
    private val background: Executor,
    private val changed: () -> Unit,
    private val open: (FolderAddress, user: String, password: String) -> Storage,
) {
    // One object for as long as the folder is the same.
    private var books: FolderBooks? = null

    @Volatile
    var state = FolderState()
        private set

    /**
     * Connects the folder. With no [code] this is the first device and the
     * folder gets the books of this one; with the code of another device
     * the books of both join. Nothing is lost on either side.
     */
    fun connect(address: String, user: String, password: String, code: String) {
        val folder = FolderAddress.parse(address) ?: return refresh { it.copy(problem = FolderProblem.BAD_ADDRESS) }
        refresh { it.copy(running = true, problem = null) }
        background.execute {
            finish {
                val storage = open(folder, user.trim(), password)
                val made = if (code.isBlank()) {
                    if (store.isEmpty) throw UnknownCodeException()
                    // Kept first: a start that is cut short goes on with the same code.
                    val own = prefs[NEW_CODE] ?: FolderBooks.newCode().also { prefs[NEW_CODE] = it }
                    FolderBooks.start(store, storage, own).also { prefs[CODE] = own }
                } else {
                    FolderBooks.join(store, storage, code).also { prefs[CODE] = code.trim().uppercase() }
                }
                prefs[NEW_CODE] = null
                prefs[USER] = user.trim()
                prefs[PASSWORD] = password
                prefs[ADDRESS] = folder.text
                books = made
                state = state.copy(fresh = code.isBlank())
                exchange(made)
            }
        }
    }

    /** The records stay here and in the folder. */
    fun disconnect() {
        background.execute {
            current()?.forget()
            books = null
            listOf(ADDRESS, USER, PASSWORD, CODE).forEach { prefs[it] = null }
            refresh { it.copy(problem = null, fresh = false) }
        }
    }

    /** The person has seen the new code. */
    fun codeSeen() = refresh { it.copy(fresh = false) }

    /** One exchange now, if a folder is connected and none is running. */
    fun syncNow() {
        if (prefs[ADDRESS] == null) return
        synchronized(this) {
            if (state.running) return
            state = state.copy(running = true)
        }
        changed()
        background.execute {
            finish { current()?.let(::exchange) }
            if (state.problem == null && state.waiting > 0) syncNow()
        }
    }

    private fun exchange(b: FolderBooks): FolderProblem? {
        val skew = b.sync().maxOf { kotlin.math.abs(it.clockSkewMs) }
        store.synced(REMOTE)
        return if (skew > SKEW_MS) FolderProblem.CLOCK else null
    }

    private fun current(): FolderBooks? {
        books?.let { return it }
        val address = prefs[ADDRESS]?.let(FolderAddress::parse) ?: return null
        val code = prefs[CODE] ?: return null
        return FolderBooks(store, open(address, prefs[USER].orEmpty(), prefs[PASSWORD].orEmpty()), code).also { books = it }
    }

    private fun finish(block: () -> FolderProblem?) {
        val problem = try {
            block()
        } catch (e: StorageException) {
            when (e) {
                is StorageException.Offline -> FolderProblem.UNREACHABLE
                is StorageException.Denied -> FolderProblem.DENIED
                is StorageException.Full -> FolderProblem.FULL
                is StorageException.NotFound, is StorageException.Broken -> FolderProblem.OTHER
            }
        } catch (_: FolderTakenException) {
            FolderProblem.TAKEN
        } catch (_: UnknownCodeException) {
            FolderProblem.WRONG_CODE
        } catch (_: WrongKeyException) {
            FolderProblem.WRONG_CODE
        } catch (_: SpaceMissingException) {
            FolderProblem.EMPTY
        } catch (_: NewerFormatException) {
            FolderProblem.NEWER
        }
        refresh { it.copy(running = false, problem = problem) }
    }

    /** Reads again what is kept; called after every change of the records too. */
    internal fun refresh(f: (FolderState) -> FolderState = { it }) {
        synchronized(this) {
            val on = prefs[ADDRESS] != null
            state = f(state).copy(
                address = prefs[ADDRESS],
                user = prefs[USER].orEmpty(),
                code = prefs[CODE].orEmpty(),
                last = if (on) store.lastSync(REMOTE) else null,
                waiting = books?.unsent ?: 0,
            )
        }
        changed()
    }

    private companion object {
        const val ADDRESS = "folder_address"
        const val USER = "folder_user"
        const val PASSWORD = "folder_password"
        const val CODE = "folder_code"
        const val NEW_CODE = "folder_new_code"
        const val REMOTE = "folder"
        const val SKEW_MS = 300_000L
    }
}

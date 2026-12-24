package io.github.scooper4711.scrollkeeper.library.store

import io.github.scooper4711.tabletopkit.accounts.Credentials
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

/**
 * Signing in as another Paizo customer (scrollkeeper#151): the new account's library replaces the old one's, never
 * mixes with it. Ported from the Swift's `AccountSwitchTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountSwitchTest {
    @TempDir
    lateinit var temporary: File

    private fun TestScope.harness() = StoreHarness(this, temporary).also { TwoCustomers(it.paizo) }

    private suspend fun LibraryStore.signIn(account: Credentials): AccountOutcome {
        val outcome = signIn(account.email, account.password)
        awaitIdle()
        return outcome
    }

    @Test
    fun `another account replaces the first one's titles`() = runTest {
        val harness = harness()
        harness.stored().saveTags(mapOf("PZO1E" to listOf("Mine"), "PZO2E" to listOf("Ours")))
        val store = harness.makeSyncedStore()
        assertNotNull(store.state.value.title("PZO1E"))

        assertEquals(AccountOutcome.Done, store.signIn(TwoCustomers.second))

        val state = store.state.value
        assertEquals(AccountState.SignedIn(TwoCustomers.second.email), state.account)
        assertEquals(listOf("PZO2E"), state.titles.map { it.id })
        assertEquals(listOf("Ours"), state.title("PZO2E")?.tags)
        assertEquals(1, harness.paizo.forgotten)
        assertEquals(listOf("second-1"), harness.stored().load().entitlements.map { it.packageID })
        assertEquals(listOf("Mine"), harness.stored().load().tags["PZO1E"], "the first one's tags wait for its return")
    }

    @Test
    fun `signing out, then in as another account, lists only the new one's titles`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()

        store.signOut()
        store.signIn(TwoCustomers.second)

        assertNotNull(store.state.value.title("PZO2E"))
        assertNull(store.state.value.title("PZO1E"))
        assertEquals(2, harness.paizo.forgotten, "at signing out, and when the other one signed in")
    }

    @Test
    fun `the same account with a new password keeps its titles without a full sync`() = runTest {
        val harness = harness()
        val store = harness.makeSyncedStore()
        val pages = harness.paizo.count("customer-library")
        val sameAccount = Credentials(" GAMER@example.com", TwoCustomers.first.password)

        store.signIn(TwoCustomers.first)
        store.signIn(sameAccount)

        assertEquals(AccountState.SignedIn(sameAccount.email), store.state.value.account)
        assertNotNull(store.state.value.title("PZO1E"))
        assertEquals(pages, harness.paizo.count("customer-library"))
        assertEquals(2, harness.paizo.forgotten, "the session signs in with the new password when it next needs to")
    }
}

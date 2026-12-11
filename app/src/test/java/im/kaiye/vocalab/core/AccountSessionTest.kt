package im.kaiye.vocalab.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountSessionTest {

    @Test
    fun `view models are cleared when the signed in user changes or signs out`() {
        assertTrue(shouldClearSessionViewModels(previousUid = "a", nextUid = null))
        assertTrue(shouldClearSessionViewModels(previousUid = "a", nextUid = "b"))
    }

    @Test
    fun `view models are kept on first sign in and on same user refresh`() {
        assertFalse(shouldClearSessionViewModels(previousUid = null, nextUid = "a"))
        assertFalse(shouldClearSessionViewModels(previousUid = null, nextUid = null))
        // Linking an anonymous account keeps the uid, so its data must stay loaded.
        assertFalse(shouldClearSessionViewModels(previousUid = "a", nextUid = "a"))
    }

    @Test
    fun `link errors are readable`() {
        val inUse = accountLinkErrorMessage("ERROR_CREDENTIAL_ALREADY_IN_USE", false, false, "raw")
        assertTrue(inUse.contains("已关联另一个 VocaLab 账号"))
        assertTrue(accountLinkErrorMessage(null, true, false, null).contains("网络"))
        assertTrue(accountLinkErrorMessage(null, false, true, null).contains("没有可用的 Google 账号"))
        assertEquals(
            "当前账号已绑定过 Google 账号，无需重复绑定。",
            accountLinkErrorMessage("ERROR_PROVIDER_ALREADY_LINKED", false, false, null)
        )
        assertEquals("绑定 Google 账号失败：boom", accountLinkErrorMessage("OTHER", false, false, " boom "))
        assertEquals("绑定 Google 账号失败，请稍后重试。", accountLinkErrorMessage(null, false, false, "  "))
    }
}

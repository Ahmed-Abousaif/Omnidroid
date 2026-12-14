package com.omnidroid.lib.backend

import com.omnidroid.lib.backend.switch_backend.SwitchKeys
import com.omnidroid.lib.backend.switch_backend.SwitchKeys.Check
import org.junit.Assert.assertEquals
import org.junit.Test

class SwitchKeysTest {
    private val key = "0123456789abcdef".repeat(2)

    @Test
    fun `keys dumped from a console are accepted`() {
        assertEquals(Check.VALID, SwitchKeys.check("; dumped\r\nheader_key = ${key.uppercase()}$key\r\nmaster_key_00 = $key\r\n"))
    }

    @Test
    fun `title keys are told apart`() {
        assertEquals(Check.TITLE_KEYS, SwitchKeys.check("$key = $key\n$key=$key"))
    }

    @Test
    fun `other files are rejected`() {
        assertEquals(Check.NOT_KEYS, SwitchKeys.check(""))
        assertEquals(Check.NOT_KEYS, SwitchKeys.check("<html><body class=\"a\">404</body></html>"))
        assertEquals(Check.NOT_KEYS, SwitchKeys.check("header_key = $key"))
        assertEquals(Check.NOT_KEYS, SwitchKeys.check("master_key_00 = $key"))
    }
}

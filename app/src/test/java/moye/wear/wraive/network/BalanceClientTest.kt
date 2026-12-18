package moye.wear.wraive.network

import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceClientTest {
    @Test fun generalTemplatePreservesConfiguredPathAndPort() {
        val base = "https://gateway.example:8443/team/v1/?id=2#section".toHttpUrl()
        assertEquals("https://gateway.example:8443/team/v1/user/balance", BalanceClient.generalEndpoint(base))
        assertEquals("https://gateway.example/user/balance", BalanceClient.generalEndpoint("https://gateway.example".toHttpUrl()))
    }

    @Test fun readsNumbersAndDecimalStringsWithoutTreatingErrorsAsZero() {
        fun read(json: String) = BalanceClient.general(JsonParser.parseString(json).asJsonObject, "Demo")
        assertEquals(BalanceState.Amount("$12.50", "Demo"), read("""{"balance":12.5}"""))
        assertEquals(BalanceState.Amount("$0.00", "Demo"), read("""{"balance":"0"}"""))
        assertEquals(BalanceState.Amount("-¥3.20", "Demo"), read("""{"data":{"balance":"-3.2","currency":"CNY"}}"""))
        for (bad in listOf("{}", """{"balance":null}""", """{"balance":"NaN"}""", """{"balance":"error"}""")) {
            assertTrue(read(bad) is BalanceState.Unavailable)
        }
    }
}

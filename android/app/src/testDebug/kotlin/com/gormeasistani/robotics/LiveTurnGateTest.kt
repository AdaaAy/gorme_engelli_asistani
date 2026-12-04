package com.gormeasistani.robotics

import org.junit.Assert.*
import org.junit.Test

class LiveTurnGateTest {
    private var clock = 0L
    private val gate = LiveTurnGate { clock }

    @Test fun `setup tamamlanmadan gonderim yapilmaz`() {
        val token = gate.begin()
        assertFalse(gate.canSend(token))
        gate.ready(token)
        assertTrue(gate.canSend(token))
    }

    @Test fun `bir saniye ve onceki turun tamamlanmasi birlikte gerekir`() {
        val token = gate.begin()
        gate.ready(token)
        assertTrue(gate.sent(token, 0))
        clock = 2_000
        assertFalse(gate.sent(token, 2_000))
        gate.complete(token)
        assertTrue(gate.sent(token, 2_000))
        clock = 2_100
        gate.complete(token)
        assertFalse(gate.sent(token, 2_100))
        clock = 3_000
        assertTrue(gate.sent(token, 3_000))
    }

    @Test fun `ilk metin ve tam yanit callback zamanindan olculur`() {
        val token = gate.begin()
        gate.ready(token)
        clock = 30
        gate.sent(token, 10)
        clock = 60
        gate.text(token)
        clock = 90
        gate.text(token)
        clock = 110
        assertEquals(LiveTurnGate.Timing(50, 100), gate.complete(token))
        assertNull(gate.complete(token))
    }

    @Test fun `bos tur ilk metin suresi uretmez`() {
        val token = gate.begin()
        gate.ready(token)
        gate.sent(token, 0)
        clock = 500
        assertEquals(LiveTurnGate.Timing(null, 500), gate.complete(token))
    }

    @Test fun `eski baglantinin callbackleri yeni oturumu degistiremez`() {
        val old = gate.begin()
        gate.close()
        val current = gate.begin()
        gate.ready(old)
        assertEquals(LiveTurnGate.Phase.CONNECTING, gate.phase)
        assertFalse(gate.current(old))
        assertNull(gate.complete(old))
        gate.ready(current)
        assertTrue(gate.canSend(current))
    }

    @Test fun `baglanti ve yanit beklemesi zaman asimina ugrar hazir oturum ugramaz`() {
        val token = gate.begin()
        clock = 19_999
        assertFalse(gate.timedOut())
        clock = 20_000
        assertTrue(gate.timedOut())
        gate.ready(token)
        assertFalse(gate.timedOut())
        gate.sent(token, clock)
        clock += 20_000
        assertTrue(gate.timedOut())
        gate.close()
        assertFalse(gate.timedOut())
        assertFalse(gate.canSend(token))
    }
}

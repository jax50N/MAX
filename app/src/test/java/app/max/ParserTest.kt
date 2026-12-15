package app.max

import java.util.GregorianCalendar
import org.junit.Assert.*
import org.junit.Test

class ParserTest {
  private val now = GregorianCalendar(2026, 11, 15, 10, 0, 0)
  private fun p(s: String) = parse(s, now)
  @Test fun commands() {
    assertEquals(Action.Call("Amma"), p("Call Amma"))
    assertEquals(Action.Call("അമ്മ"), p("അമ്മയെ വിളിക്കൂ"))
    assertEquals(Action.Open("YouTube"), p("YouTube തുറക്കൂ"))
  }
  @Test fun alarms() {
    assertEquals(Action.Alarm(10, 20), p("alarm in 20 minutes"))
    assertEquals(Action.Alarm(7, 0), p("alarm tomorrow at 7 am"))
    assertTrue(p("alarm tomorrow at 11 am") is Action.Clarify)
    assertTrue(p("alarm at 7") is Action.Clarify)
  }
  @Test fun negation() { assertTrue(p("don't call Amma") is Action.Clarify) }
}

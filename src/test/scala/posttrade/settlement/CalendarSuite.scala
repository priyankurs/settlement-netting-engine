package posttrade.settlement

import munit.FunSuite
import posttrade.settlement.calendar.BusinessCalendar
import posttrade.settlement.domain.Market

import java.time.LocalDate

class CalendarSuite extends FunSuite:

  private def d(s: String) = LocalDate.parse(s)

  test("US settles T+1") {
    assertEquals(BusinessCalendar.settlementDate(Market.US, d("2026-12-15")), d("2026-12-16"))
  }

  test("EU and UK settle T+2") {
    assertEquals(BusinessCalendar.settlementDate(Market.EU, d("2026-12-15")), d("2026-12-17"))
    assertEquals(BusinessCalendar.settlementDate(Market.UK, d("2026-12-15")), d("2026-12-17"))
  }

  test("Friday trade skips the weekend") {
    assertEquals(BusinessCalendar.settlementDate(Market.US, d("2026-12-18")), d("2026-12-21"))
    assertEquals(BusinessCalendar.settlementDate(Market.EU, d("2026-12-18")), d("2026-12-22"))
  }

  test("US Christmas Eve trade rolls over Christmas Day and the weekend") {
    assertEquals(BusinessCalendar.settlementDate(Market.US, d("2026-12-24")), d("2026-12-28"))
  }

  test("UK Christmas Eve trade also skips the Boxing Day substitute holiday") {
    // 25 Dec holiday, 26-27 weekend, 28 Dec substitute Boxing Day -> T+1 = 29th, T+2 = 30th
    assertEquals(BusinessCalendar.settlementDate(Market.UK, d("2026-12-24")), d("2026-12-30"))
  }

  test("Easter: Good Friday and Easter Monday are TARGET2 holidays") {
    assertEquals(BusinessCalendar.settlementDate(Market.EU, d("2027-03-25")), d("2027-03-31"))
  }

  test("counting business days for fails ageing") {
    assertEquals(BusinessCalendar.Target2.businessDaysBetween(d("2026-12-17"), d("2026-12-24")), 5)
    assertEquals(BusinessCalendar.Target2.businessDaysBetween(d("2026-12-17"), d("2026-12-17")), 0)
  }

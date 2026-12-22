package posttrade.settlement.calendar

import posttrade.settlement.domain.Market

import java.time.{DayOfWeek, LocalDate}
import scala.annotation.tailrec

/** Business-day calendar: weekends plus an explicit holiday list. */
final case class BusinessCalendar(name: String, holidays: Set[LocalDate]):

  def isBusinessDay(date: LocalDate): Boolean =
    date.getDayOfWeek != DayOfWeek.SATURDAY &&
      date.getDayOfWeek != DayOfWeek.SUNDAY &&
      !holidays.contains(date)

  /** Moves forward `n` business days. `addBusinessDays(d, 0)` rolls a non-business day forward to the next one. */
  def addBusinessDays(date: LocalDate, n: Int): LocalDate =
    require(n >= 0, "n must be non-negative")

    @tailrec
    def loop(d: LocalDate, remaining: Int): LocalDate =
      if remaining == 0 then d
      else
        val next = d.plusDays(1)
        if isBusinessDay(next) then loop(next, remaining - 1) else loop(next, remaining)

    @tailrec
    def rollForward(d: LocalDate): LocalDate = if isBusinessDay(d) then d else rollForward(d.plusDays(1))

    if n == 0 then rollForward(date) else loop(date, n)

  /** Business days strictly after `from`, up to and including `to`. Used to age settlement fails. */
  def businessDaysBetween(from: LocalDate, to: LocalDate): Int =
    if !to.isAfter(from) then 0
    else Iterator.iterate(from.plusDays(1))(_.plusDays(1)).takeWhile(!_.isAfter(to)).count(isBusinessDay)

object BusinessCalendar:

  private def dates(ds: String*): Set[LocalDate] = ds.map(s => LocalDate.parse(s)).toSet

  // Sample holiday lists for the demo window (Nov 2026 - Apr 2027). Production code would load these from a
  // reference-data service (e.g. Bloomberg / Copp Clark calendars).
  val NewYork: BusinessCalendar = BusinessCalendar(
    "NYSE / DTC",
    dates("2026-11-26", "2026-12-25", "2027-01-01", "2027-01-18", "2027-02-15", "2027-03-26")
  )

  val London: BusinessCalendar = BusinessCalendar(
    "LSE / CREST",
    dates("2026-12-25", "2026-12-28", "2027-01-01", "2027-03-26", "2027-03-29")
  )

  val Target2: BusinessCalendar = BusinessCalendar(
    "TARGET2 / Clearstream",
    dates("2026-12-25", "2027-01-01", "2027-03-26", "2027-03-29")
  )

  def forMarket(market: Market): BusinessCalendar = market match
    case Market.US => NewYork
    case Market.UK => London
    case Market.EU => Target2

  /** Standard (contractual) settlement date: trade date + the market's cycle in business days. */
  def settlementDate(market: Market, tradeDate: LocalDate): LocalDate =
    forMarket(market).addBusinessDays(tradeDate, market.settlementCycle)

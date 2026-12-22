package posttrade.settlement

import munit.ScalaCheckSuite
import org.scalacheck.{Gen, Prop}
import posttrade.settlement.Fixtures.*
import posttrade.settlement.domain.*
import posttrade.settlement.netting.*

import java.time.LocalDate

class NettingSuite extends ScalaCheckSuite:

  private val alwaysNet: String => Boolean = _ => true

  test("buys and sells in the same ISIN, counterparty and value date net into one position") {
    val trades = List(
      trade("T1", Side.Buy, 1000, BigDecimal("189.25"), BigDecimal("94.63")),
      trade("T2", Side.Buy, 500, BigDecimal("189.40"), BigDecimal("47.35")),
      trade("T3", Side.Sell, 300, BigDecimal("189.60"), BigDecimal("25.44"))
    )
    val positions = NettingEngine.net(trades, alwaysNet)
    assertEquals(positions.size, 1)
    val p = positions.head
    assertEquals(p.netQuantity, BigDecimal(1200))
    assertEquals(p.netCash, BigDecimal("-227237.42"))
    assertEquals(NettingEngine.classify(p), Right(SettlementType.ReceiveVsPayment))
  }

  test("different settlement dates are never netted together") {
    val trades = List(
      trade("T1", Side.Buy, 100, 10),
      trade("T2", Side.Sell, 100, 10, tradeDate = LocalDate.of(2026, 12, 16))
    )
    assertEquals(NettingEngine.net(trades, alwaysNet).size, 2)
  }

  test("counterparties without a netting agreement settle gross") {
    val trades = List(trade("T1", Side.Buy, 100, 10), trade("T2", Side.Sell, 40, 10))
    assertEquals(NettingEngine.net(trades, _ => false).size, 2)
  }

  test("exactly offsetting trades need no instruction") {
    val trades = List(trade("T1", Side.Buy, 200, BigDecimal("412.10")), trade("T2", Side.Sell, 200, BigDecimal("412.10")))
    val p      = NettingEngine.net(trades, alwaysNet).head
    assertEquals(NettingEngine.classify(p), Right(SettlementType.FullyOffset))
  }

  test("securities flat but cash left over is an exception") {
    val trades = List(
      trade("T1", Side.Buy, 200, BigDecimal("412.10"), commission = 20),
      trade("T2", Side.Sell, 200, BigDecimal("412.10"), commission = 20)
    )
    val p = NettingEngine.net(trades, alwaysNet).head
    assert(NettingEngine.classify(p).isLeft)
  }

  test("net delivery classifies as DVP") {
    val trades = List(trade("T1", Side.Sell, 800, BigDecimal("132.40")), trade("T2", Side.Buy, 300, BigDecimal("132.10")))
    val p      = NettingEngine.net(trades, alwaysNet).head
    assertEquals(NettingEngine.classify(p), Right(SettlementType.DeliverVsPayment))
  }

  private val genTrade: Gen[AffirmedTrade] =
    for
      side  <- Gen.oneOf(Side.Buy, Side.Sell)
      qty   <- Gen.choose(1, 10000).map(BigDecimal(_))
      cents <- Gen.choose(100, 50000)
      isin  <- Gen.oneOf("US0378331005", "US5949181045")
      cpty  <- Gen.oneOf("BRKAUS33", "BRKXUS33")
      ref   <- Gen.uuid.map(_.toString)
    yield trade(ref, side, qty, BigDecimal(cents) / 100, counterparty = cpty, isin = isin)

  property("netting conserves total securities and cash") {
    Prop.forAll(Gen.listOf(genTrade)) { trades =>
      val positions = NettingEngine.net(trades, _ == "BRKAUS33")
      positions.map(_.netQuantity).sum == trades.map(_.signedQuantity).sum &&
      positions.map(_.netCash).sum == trades.map(_.signedCash).sum
    }
  }

  property("every trade lands in exactly one position") {
    Prop.forAll(Gen.listOf(genTrade)) { trades =>
      val refs = NettingEngine.net(trades, _ == "BRKAUS33").flatMap(_.tradeRefs)
      refs.sorted == trades.map(_.ref).sorted
    }
  }

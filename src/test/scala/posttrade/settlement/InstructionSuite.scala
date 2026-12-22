package posttrade.settlement

import munit.FunSuite
import posttrade.settlement.Fixtures.*
import posttrade.settlement.domain.*
import posttrade.settlement.instruction.Mt54xRenderer
import posttrade.settlement.netting.NettingEngine
import posttrade.settlement.penalty.CsdrPenalty

class InstructionSuite extends FunSuite:

  test("SWIFT amounts use a decimal comma and always carry it") {
    assertEquals(Mt54xRenderer.swiftAmount(BigDecimal(1000)), "1000,")
    assertEquals(Mt54xRenderer.swiftAmount(BigDecimal("189344.63")), "189344,63")
    assertEquals(Mt54xRenderer.swiftAmount(BigDecimal("0.50")), "0,5")
  }

  test("a net receive becomes an MT541 with DEAG, PSET and settlement amount") {
    val trades = List(
      trade("T1", Side.Buy, 1000, BigDecimal("189.25"), BigDecimal("94.63")),
      trade("T2", Side.Sell, 400, BigDecimal("189.50"), BigDecimal("37.90"))
    )
    val result = SettlementRun.run(trades, ssis)
    assertEquals(result.instructions.size, 1)
    val i   = result.instructions.head
    val msg = Mt54xRenderer.render(i)
    assertEquals(i.messageType, "MT541")
    assertEquals(i.reference, "R261216-0001")
    assert(msg.contains(":36B::SETT//UNIT/600,"), msg)
    assert(msg.contains(":95P::DEAG//BRKAUS33"), msg)
    assert(msg.contains(":95P::PSET//DTCYUS33"), msg)
    assert(msg.contains(":98A::SETT//20261216"), msg)
    // pay 189344.63, receive 75762.10 -> pay 113582.53
    assert(msg.contains(":19A::SETT//USD113582,53"), msg)
  }

  test("a net delivery becomes an MT543 with REAG") {
    val trades = List(
      trade("T1", Side.Sell, 800, BigDecimal("132.40"), market = Market.EU, counterparty = "BRKCDEFF", isin = "DE0007164600", currency = "EUR")
    )
    val i = SettlementRun.run(trades, ssis).instructions.head
    assertEquals(i.messageType, "MT543")
    assert(Mt54xRenderer.render(i).contains(":95P::REAG//BRKCDEFF"))
  }

  test("a missing SSI is reported as an exception, never defaulted") {
    val trades = List(trade("T1", Side.Buy, 100, 410, counterparty = "BRKCDEFF", isin = "US88160R1014"))
    val result = SettlementRun.run(trades, ssis)
    assert(result.instructions.isEmpty)
    assert(result.exceptions.head.reason.contains("No SSI"))
  }

  test("CSDR lack-of-securities penalty: 1 bp per day of reference value for liquid shares") {
    // 500 shares x 132.32 x 1 bp = 6.616 -> 6.62
    assertEquals(CsdrPenalty.lackOfSecurities(500, BigDecimal("132.32"), InstrumentClass.LiquidShare), BigDecimal("6.62"))
    assertEquals(CsdrPenalty.lackOfSecurities(-500, BigDecimal("132.32"), InstrumentClass.SovereignDebt), BigDecimal("0.66"))
    assertEquals(CsdrPenalty.accrued(BigDecimal("6.62"), 5), BigDecimal("33.10"))
  }

  test("CSDR exposure only applies to EU deliveries") {
    val euSell = trade("T1", Side.Sell, 500, 100, market = Market.EU, counterparty = "BRKCDEFF", currency = "EUR")
    val usSell = trade("T2", Side.Sell, 500, 100)
    val positions = NettingEngine.net(List(euSell, usSell), _ => true)
    val byMarket  = positions.map(p => p.key.market -> CsdrPenalty.deliveryFailExposure(p)).toMap
    assertEquals(byMarket(Market.EU), Some(BigDecimal("5.00")))
    assertEquals(byMarket(Market.US), None)
  }

  test("sample run: 11 trades -> 5 instructions, 1 offset, 1 exception") {
    val result = SettlementRun.run(SampleTrades.all, ssis)
    assertEquals(result.instructions.map(_.reference), List("R261216-0001", "R261217-0002", "D261217-0003", "D261217-0004", "R261228-0005"))
    assertEquals(result.offsets.flatMap(_.tradeRefs), List("T4", "T5"))
    assertEquals(result.exceptions.flatMap(_.position.tradeRefs), List("T10"))
    assertEquals(result.instructionsSaved, 5)
  }

package expo.modules.contractnotifications

import org.junit.Assert.*
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

class PaymentParserTest {
  private fun time(date: String): Long = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("Asia/Seoul")
  }.parse(date)!!.time
  private val posted = time("2026-12-02 14:00")

  @Test fun parsesProvidedCardApprovalWithoutRetainingCardDigits() {
    assertEquals(ParsedPayment("카카오", 5390, "2026-11-18"),
      PaymentParser.parse("승인 5,390원 / 카카오 / 카드(1202) / 11.18 13:31", posted))
  }
  @Test fun parsesLineBreaksAndExplicitFields() {
    assertEquals(ParsedPayment("넷플릭스", 17000, "2026-11-02"),
      PaymentParser.parse("[카드] 승인\n가맹점: 넷플릭스\n금액: 17,000원\n결제일: 2026-11-02", posted))
  }
  @Test fun monthAndDayCanUseASlashAndYearBoundaryUsesPreviousYear() {
    assertEquals("2026-11-18", PaymentParser.parse("승인 5,390원 / 카카오 / 카드(1202) / 11/18 13:31", posted)?.paidDate)
    assertEquals("2025-12-31", PaymentParser.parse("승인 5,390원 / 카카오 / 카드(1202) / 12.31 13:31",
      time("2026-01-01 10:00"))?.paidDate)
  }
  @Test fun missingDateUsesNotificationDateInKorea() {
    assertEquals("2026-12-02", PaymentParser.parse("승인 5,390원 / 카카오 / 카드(1202)", posted)?.paidDate)
  }
  @Test fun cancellationFailuresAndAdvertisementsAreNotPayments() {
    for (word in listOf("취소", "승인거절", "결제실패", "결제예정"))
      assertNull(PaymentParser.parse("$word 5,390원 / 카카오 / 11.18 13:31", posted))
    assertNull(PaymentParser.parse("카카오 할인 혜택 5,390원", posted))
  }
  @Test fun invalidOrFutureFullDatesAreRejected() {
    for (date in listOf("2026-02-29", "2026-11-31", "2026-13-18", "2026-12-03"))
      assertNull(PaymentParser.parse("승인 5,390원 / 카카오 / $date", posted))
  }
  @Test fun ambiguousMerchantOrAmountIsNotGuessed() {
    assertNull(PaymentParser.parse("승인 5,390원 / 카카오 / 넷플릭스 / 11.18", posted))
    assertNull(PaymentParser.parse("승인 5,390원 / 9,000원 / 카카오 / 11.18", posted))
  }
  @Test fun cumulativeAmountDoesNotOverrideApprovedAmount() {
    assertEquals(5390L, PaymentParser.parse("승인 5,390원 / 카카오 / 누적 100,000원 / 11.18", posted)?.amount)
  }
  @Test fun malformedZeroDecimalAndOversizedAmountsAreRejected() {
    for (amount in listOf("0", "5,39", "5,390.50", "10000000000000", "-5390"))
      assertNull(PaymentParser.parse("승인 ${amount}원 / 카카오 / 11.18", posted))
  }
}

package expo.modules.contractnotifications

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class ParsedPayment(val merchantName: String, val amount: Long, val paidDate: String)

/** Conservative parser: ambiguous amounts/merchants are discarded, never guessed. */
object PaymentParser {
  private val money = Regex("(?<![\\d.,-])([1-9]\\d{0,2}(?:,\\d{3})+|[1-9]\\d{0,12})\\s*원(?![\\d.])")
  private val fullDate = Regex("(?<!\\d)(20\\d{2})[./-](\\d{1,2})[./-](\\d{1,2})(?!\\d)")
  private val shortDate = Regex("(?<![\\d.])(\\d{1,2})[./](\\d{1,2})(?![\\d.])")
  private val zone = TimeZone.getTimeZone("Asia/Seoul")

  fun parse(text: String, postedAt: Long): ParsedPayment? {
    if (!Regex("승인|결제\\s*완료").containsMatchIn(text) ||
      Regex("취소|거절|실패|예정").containsMatchIn(text)) return null

    val segments = text.split(Regex("[\\r\\n]+|\\s*/\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
    val amounts = segments.filterNot { Regex("누적|잔액|한도|합계").containsMatchIn(it) }
      .flatMap { money.findAll(it).map { match -> match.groupValues[1].replace(",", "") }.toList() }
      .distinct()
    if (amounts.size != 1) return null
    val amount = amounts.single().toLongOrNull()?.takeIf { it in 1..9_999_999_999_999L } ?: return null

    val namedMerchant = Regex("(?:가맹점|사용처|상호|결제처)\\s*[:：]\\s*([^\\r\\n/]+)")
      .find(text)?.groupValues?.get(1)?.trim()
    val merchants = if (namedMerchant != null) listOf(namedMerchant) else segments.filter { segment ->
      segment.length <= 200 && Regex("[가-힣A-Za-z]").containsMatchIn(segment) &&
        !Regex("승인|결제|카드|일시불|할부|누적|잔액|한도|합계|님|[*•]|^\\[").containsMatchIn(segment) &&
        !money.containsMatchIn(segment) && !fullDate.containsMatchIn(segment) && !shortDate.containsMatchIn(segment)
    }.distinct()
    if (merchants.size != 1 || merchants.single().length !in 1..200) return null

    val today = Calendar.getInstance(zone).apply { timeInMillis = postedAt }
    val full = fullDate.findAll(text).toList()
    val short = if (full.isEmpty()) shortDate.findAll(text).toList() else emptyList()
    if (full.size > 1 || short.size > 1) return null
    val date = when {
      full.isNotEmpty() -> checkedDate(full.single().groupValues[1].toInt(),
        full.single().groupValues[2].toInt(), full.single().groupValues[3].toInt())
      short.isNotEmpty() -> {
        val match = short.single()
        val candidate = checkedDate(today.get(Calendar.YEAR), match.groupValues[1].toInt(), match.groupValues[2].toInt())
          ?: return null
        if (candidate > formatted(today.timeInMillis))
          checkedDate(today.get(Calendar.YEAR) - 1, match.groupValues[1].toInt(), match.groupValues[2].toInt())
        else candidate
      }
      else -> formatted(postedAt)
    } ?: return null
    if (date > formatted(postedAt)) return null
    return ParsedPayment(merchants.single(), amount, date)
  }

  private fun formatted(time: Long) = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(time)

  private fun checkedDate(year: Int, month: Int, day: Int): String? {
    val value = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false; timeZone = zone }
    return try { if (format.format(format.parse(value)!!) == value) value else null } catch (_: Exception) { null }
  }
}

package com.example.domain.calculation

import java.math.BigDecimal
import java.math.RoundingMode

data class VoucherLineInput(
  val itemType: String, // "TIME" or "QUANTITY"
  val unitOptionId: String,
  val unitName: String,
  val quantityOrDuration: Double,
  val conversionFactor: Double,
  val unitPrice: Double,
  val currency: String,
)

data class CalculatedLineResult(
  val input: VoucherLineInput,
  val effectiveQuantity: Double,
  val lineTotal: Double,
)

data class VoucherCalculationSummary(
  val lines: List<CalculatedLineResult>,
  val subtotal: Double,
)

object WaterCalculationEngine {

  /**
   * Computes exact line total without unauthorized rounding of duration/quantity.
   * For example, 45 minutes with factor 1.0 at price 100/min = 4500.00;
   * or 0.75 hours (45 min) at 6000/hr = 4500.00.
   * Final currency amount is rounded only to 2 decimal places HALF_UP.
   */
  fun calculateLine(input: VoucherLineInput): CalculatedLineResult {
    require(input.quantityOrDuration > 0.0) { "الكمية أو المدة يجب أن تكون أكبر من صفر." }
    require(input.conversionFactor > 0.0) { "معامل التحويل يجب أن يكون أكبر من صفر." }
    require(input.unitPrice >= 0.0) { "سعر الوحدة لا يمكن أن يكون سالبًا." }

    val qty = BigDecimal.valueOf(input.quantityOrDuration)
    val factor = BigDecimal.valueOf(input.conversionFactor)
    val price = BigDecimal.valueOf(input.unitPrice)

    val effectiveQty = qty.multiply(factor)
    val total = effectiveQty.multiply(price).setScale(2, RoundingMode.HALF_UP)

    return CalculatedLineResult(
      input = input,
      effectiveQuantity = effectiveQty.setScale(4, RoundingMode.HALF_UP).toDouble(),
      lineTotal = total.toDouble(),
    )
  }

  fun calculateVoucher(items: List<VoucherLineInput>): VoucherCalculationSummary {
    require(items.isNotEmpty()) { "يجب إضافة بند احتساب واحد على الأقل." }
    val currencies = items.map { it.currency }.distinct()
    require(currencies.size == 1) { "لا يمكن خلط عملات مختلفة في السند الواحد." }

    val calculated = items.map { calculateLine(it) }
    val subtotal =
      calculated
        .fold(BigDecimal.ZERO) { acc, line -> acc.add(BigDecimal.valueOf(line.lineTotal)) }
        .setScale(2, RoundingMode.HALF_UP)
        .toDouble()
    return VoucherCalculationSummary(lines = calculated, subtotal = subtotal)
  }
}

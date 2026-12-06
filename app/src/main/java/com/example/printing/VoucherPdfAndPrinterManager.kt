package com.example.printing

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.local.entity.VoucherEntity
import com.example.data.local.entity.VoucherItemEntity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BondedPrinterDevice(
  val name: String,
  val address: String,
)

object VoucherPdfAndPrinterManager {
  private val sppUuid: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

  fun generateVoucherPdf(
    context: Context,
    voucher: VoucherEntity,
    items: List<VoucherItemEntity>,
    tenantName: String,
    headerTitle: String = "إدارة منظومة المياه",
    contactPhone: String = "",
  ): File {
    val dir = File(context.cacheDir, "vouchers").apply { mkdirs() }
    val outFile = File(dir, "voucher_${voucher.voucherNumber}.pdf")

    val pageWidth = 595
    val pageHeight = 842
    val margin = 36f
    val contentWidth = (pageWidth - margin * 2).toInt()

    val doc = PdfDocument()
    try {
      val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
      val page = doc.startPage(pageInfo)
      val canvas = page.canvas

      // Clean high-contrast header banner (Black & Gold aesthetic for PDF)
      val bannerPaint = Paint().apply { color = Color.rgb(17, 21, 30) }
      canvas.drawRect(margin, margin, pageWidth - margin, margin + 88f, bannerPaint)

      val goldBorder = Paint().apply {
        color = Color.rgb(212, 175, 55)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
      }
      canvas.drawRect(margin, margin, pageWidth - margin, margin + 88f, goldBorder)

      val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(242, 208, 107)
        textSize = 18f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }
      val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(244, 239, 228)
        textSize = 12f
      }
      val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 24, 24)
        textSize = 12f
      }
      val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(17, 21, 30)
        textSize = 13f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }

      drawRtlText(canvas, headerTitle.ifBlank { tenantName }, titlePaint, margin + 12f, margin + 14f, contentWidth - 24)
      val sub = buildString {
        append("المؤسسة: $tenantName")
        if (contactPhone.isNotBlank()) append("  |  هاتف: $contactPhone")
      }
      drawRtlText(canvas, sub, subtitlePaint, margin + 12f, margin + 48f, contentWidth - 24)

      var y = margin + 110f
      val dateText = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(voucher.createdAt))

      val metaLines = listOf(
        "سند تسليم مياه رقم: ${voucher.voucherNumber}",
        "التاريخ والوقت: $dateText",
        "الحالة: ${translateStatus(voucher.status)}   |   طريقة الاحتساب: ${voucher.calculationMethodNameSnapshot}",
        "البئر: ${voucher.wellNameSnapshot} (${voucher.wellCodeSnapshot})",
        "المستفيد: ${voucher.beneficiaryNameSnapshot}   |   الهاتف: ${voucher.beneficiaryPhoneSnapshot}",
        "المُصدر: ${voucher.createdByName}",
      )

      metaLines.forEachIndexed { idx, line ->
        val paint = if (idx == 0) boldBodyPaint else bodyPaint
        y += drawRtlText(canvas, line, paint, margin, y, contentWidth) + 6f
      }

      val dividerPaint = Paint().apply {
        color = Color.rgb(212, 175, 55)
        strokeWidth = 1.5f
      }
      y += 8f
      canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
      y += 14f

      y += drawRtlText(canvas, "تفاصيل بنود التسليم:", boldBodyPaint, margin, y, contentWidth) + 8f

      items.forEachIndexed { index, item ->
        val lineDesc =
          "${index + 1}. ${item.unitNameSnapshot} — الكمية/المدة: ${item.quantityOrDuration} × السعر: ${item.unitPriceSnapshot} = ${item.lineTotal} ${item.currency}"
        y += drawRtlText(canvas, lineDesc, bodyPaint, margin, y, contentWidth) + 6f
      }

      y += 10f
      canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
      y += 14f

      val totals = listOf(
        "المجموع الفرعي: ${voucher.subtotal} ${voucher.currency}",
        "التعديلات/التسويات: ${voucher.adjustmentTotal} ${voucher.currency}",
        "الإجمالي المستحق: ${voucher.total} ${voucher.currency}",
        "المبلغ المدفوع: ${voucher.paidAmount} ${voucher.currency}",
        "المبلغ المتبقي: ${voucher.remainingAmount} ${voucher.currency}",
      )
      totals.forEachIndexed { idx, line ->
        val p = if (idx == 2 || idx == 4) boldBodyPaint else bodyPaint
        y += drawRtlText(canvas, line, p, margin, y, contentWidth) + 6f
      }

      if (voucher.notes.isNotBlank()) {
        y += 8f
        drawRtlText(canvas, "ملاحظات: ${voucher.notes}", bodyPaint, margin, y, contentWidth)
      }

      doc.finishPage(page)
      FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
      return outFile
    } catch (e: RuntimeException) {
      val isNativeUnavailable = e.message?.contains("closed", ignoreCase = true) == true
      if (!isNativeUnavailable) throw e
      writePortableFallbackPdf(outFile, voucher, items, tenantName, headerTitle, contactPhone)
      return outFile
    } catch (_: UnsatisfiedLinkError) {
      writePortableFallbackPdf(outFile, voucher, items, tenantName, headerTitle, contactPhone)
      return outFile
    } finally {
      runCatching { doc.close() }
    }
  }

  private fun writePortableFallbackPdf(
    outFile: File,
    voucher: VoucherEntity,
    items: List<VoucherItemEntity>,
    tenantName: String,
    headerTitle: String,
    contactPhone: String,
  ) {
    val lines = buildList {
      add("Water System Voucher: ${voucher.voucherNumber}")
      add("Header: $headerTitle | Tenant: $tenantName | Tel: $contactPhone")
      add("Well: ${voucher.wellCodeSnapshot} | Beneficiary: ${voucher.beneficiaryPhoneSnapshot}")
      add("Method: ${voucher.calculationMethodId} | Status: ${voucher.status}")
      items.forEachIndexed { i, it ->
        add("Item ${i + 1}: qty=${it.quantityOrDuration} rate=${it.unitPriceSnapshot} total=${it.lineTotal} ${it.currency}")
      }
      add("Subtotal: ${voucher.subtotal} | Adj: ${voucher.adjustmentTotal} | Total: ${voucher.total} ${voucher.currency}")
      add("Paid: ${voucher.paidAmount} | Remaining: ${voucher.remainingAmount} ${voucher.currency}")
    }
    val streamContent = buildString {
      append("BT /F1 11 Tf 40 780 Td 16 TL ")
      lines.forEach { l ->
        val esc = l.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        append("($esc) Tj T* ")
      }
      append("ET")
    }
    val streamBytes = streamContent.toByteArray(StandardCharsets.ISO_8859_1)
    val objects = listOf(
      "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
      "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
      "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n",
      "4 0 obj << /Length ${streamBytes.size} >> stream\n$streamContent\nendstream endobj\n",
      "5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n",
    )
    val sb = StringBuilder("%PDF-1.4\n")
    val offsets = mutableListOf<Int>()
    objects.forEach { obj ->
      offsets.add(sb.length)
      sb.append(obj)
    }
    val xrefPos = sb.length
    sb.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { off -> sb.append(String.format(Locale.US, "%010d 00000 n \n", off)) }
    sb.append("trailer << /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
    outFile.writeBytes(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
  }

  fun generateReportPdf(
    context: Context,
    report: com.example.data.repository.ComprehensiveReport,
    tenantName: String,
    filterLabel: String,
    headerTitle: String = "إدارة منظومة المياه",
  ): File {
    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
    val outFile = File(dir, "water_report_${System.currentTimeMillis()}.pdf")

    val pageWidth = 595
    val pageHeight = 842
    val margin = 36f
    val contentWidth = (pageWidth - margin * 2).toInt()

    val doc = PdfDocument()
    try {
      val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
      val page = doc.startPage(pageInfo)
      val canvas = page.canvas

      val bannerPaint = Paint().apply { color = Color.rgb(17, 21, 30) }
      canvas.drawRect(margin, margin, pageWidth - margin, margin + 82f, bannerPaint)
      val goldBorder = Paint().apply {
        color = Color.rgb(212, 175, 55)
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
      }
      canvas.drawRect(margin, margin, pageWidth - margin, margin + 82f, goldBorder)

      val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(242, 208, 107)
        textSize = 17f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }
      val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(244, 239, 228)
        textSize = 11.5f
      }
      val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(24, 24, 24)
        textSize = 11.5f
      }
      val boldBodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(17, 21, 30)
        textSize = 12.5f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
      }

      drawRtlText(canvas, "${headerTitle.ifBlank { tenantName }} — التقرير المالي والتشغيلي", titlePaint, margin + 12f, margin + 14f, contentWidth - 24)
      val nowStr = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date())
      drawRtlText(canvas, "المؤسسة: $tenantName | الفلتر: $filterLabel | التاريخ: $nowStr", subtitlePaint, margin + 12f, margin + 46f, contentWidth - 24)

      var y = margin + 104f
      fun fmtMap(m: Map<String, Double>): String =
        if (m.isEmpty()) "0" else m.entries.joinToString(" | ") { "${it.value} ${it.key}" }

      val summaryLines = listOf(
        "ملخص السندات والتشغيل:",
        "إجمالي السندات: ${report.voucherCount} (مدفوعة: ${report.paidVoucherCount}، جزئية: ${report.partialVoucherCount}، غير مدفوعة: ${report.unpaidVoucherCount}، ملغاة: ${report.cancelledVoucherCount})",
        "دورات التشغيل: ${report.operationCount} | التسليمات: ${report.deliveryCount} | المصروفات: ${report.expenseCount}",
        "الإيرادات المفوترة: ${fmtMap(report.revenueByCurrency)}",
        "التحصيلات النقدية الفعلية: ${fmtMap(report.collectedByCurrency)}",
        "الديون المتبقية: ${fmtMap(report.receivablesByCurrency)}",
        "إجمالي المصروفات: ${fmtMap(report.expensesByCurrency)}",
        "صافي الربح الفعلي: ${fmtMap(report.netProfitByCurrency)}",
        "أرصدة الصناديق الحالية: ${fmtMap(report.cashboxTotalsByCurrency)}",
      )
      summaryLines.forEachIndexed { idx, line ->
        val p = if (idx == 0 || idx == 7) boldBodyPaint else bodyPaint
        y += drawRtlText(canvas, line, p, margin, y, contentWidth) + 6f
      }

      if (report.wellSummaries.isNotEmpty() && y < pageHeight - 120f) {
        y += 8f
        y += drawRtlText(canvas, "ملخص أداء الآبار:", boldBodyPaint, margin, y, contentWidth) + 6f
        report.wellSummaries.take(8).forEach { ws ->
          if (y < pageHeight - 60f) {
            y += drawRtlText(
              canvas,
              "• ${ws.wellName}: تشغيل ${ws.operationCount}، سندات ${ws.voucherCount} | إيراد ${fmtMap(ws.revenueByCurrency)} | مصروف ${fmtMap(ws.expensesByCurrency)}",
              bodyPaint,
              margin,
              y,
              contentWidth,
            ) + 4f
          }
        }
      }

      if (report.beneficiarySummaries.isNotEmpty() && y < pageHeight - 100f) {
        y += 8f
        y += drawRtlText(canvas, "أرصدة المستفيدين:", boldBodyPaint, margin, y, contentWidth) + 6f
        report.beneficiarySummaries.take(8).forEach { bs ->
          if (y < pageHeight - 50f) {
            y += drawRtlText(
              canvas,
              "• ${bs.fullName} (${bs.phone}): سندات ${bs.voucherCount} | متبقي ${fmtMap(bs.remainingDebtByCurrency)}",
              bodyPaint,
              margin,
              y,
              contentWidth,
            ) + 4f
          }
        }
      }

      doc.finishPage(page)
      FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
      return outFile
    } catch (e: RuntimeException) {
      val isNativeUnavailable = e.message?.contains("closed", ignoreCase = true) == true
      if (!isNativeUnavailable) throw e
      writePortableFallbackReportPdf(outFile, report, tenantName, filterLabel)
      return outFile
    } catch (_: UnsatisfiedLinkError) {
      writePortableFallbackReportPdf(outFile, report, tenantName, filterLabel)
      return outFile
    } finally {
      runCatching { doc.close() }
    }
  }

  private fun writePortableFallbackReportPdf(
    outFile: File,
    report: com.example.data.repository.ComprehensiveReport,
    tenantName: String,
    filterLabel: String,
  ) {
    val lines = listOf(
      "Water System Financial Report",
      "Tenant: $tenantName | Filter: $filterLabel",
      "Vouchers: ${report.voucherCount} (Paid=${report.paidVoucherCount}, Partial=${report.partialVoucherCount}, Unpaid=${report.unpaidVoucherCount})",
      "Operations: ${report.operationCount} | Deliveries: ${report.deliveryCount} | Expenses: ${report.expenseCount}",
      "Revenue: ${report.revenueByCurrency}",
      "Collected: ${report.collectedByCurrency}",
      "Receivables: ${report.receivablesByCurrency}",
      "Expenses: ${report.expensesByCurrency}",
      "NetProfit: ${report.netProfitByCurrency}",
      "Cashboxes: ${report.cashboxTotalsByCurrency}",
    )
    val streamContent = buildString {
      append("BT /F1 11 Tf 40 780 Td 16 TL ")
      lines.forEach { l ->
        val esc = l.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        append("($esc) Tj T* ")
      }
      append("ET")
    }
    val streamBytes = streamContent.toByteArray(StandardCharsets.ISO_8859_1)
    val objects = listOf(
      "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
      "2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
      "3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n",
      "4 0 obj << /Length ${streamBytes.size} >> stream\n$streamContent\nendstream endobj\n",
      "5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n",
    )
    val sb = StringBuilder("%PDF-1.4\n")
    val offsets = mutableListOf<Int>()
    objects.forEach { obj ->
      offsets.add(sb.length)
      sb.append(obj)
    }
    val xrefPos = sb.length
    sb.append("xref\n0 ${objects.size + 1}\n0000000000 65535 f \n")
    offsets.forEach { off -> sb.append(String.format(Locale.US, "%010d 00000 n \n", off)) }
    sb.append("trailer << /Size ${objects.size + 1} /Root 1 0 R >>\nstartxref\n$xrefPos\n%%EOF\n")
    outFile.writeBytes(sb.toString().toByteArray(StandardCharsets.ISO_8859_1))
  }

  private fun drawRtlText(
    canvas: android.graphics.Canvas,
    text: String,
    paint: TextPaint,
    x: Float,
    y: Float,
    width: Int,
  ): Float {
    val safeWidth = width.coerceAtLeast(100)
    val layout =
      StaticLayout.Builder.obtain(text, 0, text.length, paint, safeWidth)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .setTextDirection(TextDirectionHeuristics.RTL)
        .setIncludePad(false)
        .build()
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
    return layout.height.toFloat()
  }

  fun shareVoucherPdf(context: Context, pdfFile: File, voucherNumber: String) {
    sharePdf(context, pdfFile, "سند تسليم مياه رقم $voucherNumber", "مشاركة السند PDF")
  }

  fun sharePdf(context: Context, pdfFile: File, subject: String, chooserTitle: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdfFile)
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, subject)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
  }

  fun printVoucherPdf(activity: Activity, pdfFile: File, voucherNumber: String) {
    printPdf(activity, pdfFile, "سند_$voucherNumber", "voucher_$voucherNumber.pdf")
  }

  fun printPdf(activity: Activity, pdfFile: File, jobName: String, docFileName: String) {
    val printManager = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
    val adapter =
      object : PrintDocumentAdapter() {
        override fun onLayout(
          oldAttributes: PrintAttributes?,
          newAttributes: PrintAttributes?,
          cancellationSignal: CancellationSignal?,
          callback: LayoutResultCallback,
          extras: Bundle?,
        ) {
          if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
          }
          val info =
            PrintDocumentInfo.Builder(docFileName)
              .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
              .setPageCount(1)
              .build()
          callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
          pages: Array<out PageRange>?,
          destination: ParcelFileDescriptor,
          cancellationSignal: CancellationSignal?,
          callback: WriteResultCallback,
        ) {
          try {
            FileInputStream(pdfFile).use { input ->
              FileOutputStream(destination.fileDescriptor).use { output ->
                input.copyTo(output)
              }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
          } catch (e: Exception) {
            callback.onWriteFailed(e.localizedMessage)
          }
        }
      }
    printManager.print(jobName, adapter, PrintAttributes.Builder().build())
  }

  fun hasBluetoothConnectPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
    } else {
      true
    }
  }

  @SuppressLint("MissingPermission")
  fun getBondedPrinters(context: Context): Result<List<BondedPrinterDevice>> {
    if (!hasBluetoothConnectPermission(context)) {
      return Result.failure(SecurityException("يرجى منح صلاحية البلوتوث للوصول إلى الطابعات المقترنة."))
    }
    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter: BluetoothAdapter =
      btManager?.adapter ?: return Result.failure(IllegalStateException("لا يدعم الجهاز البلوتوث."))
    if (!adapter.isEnabled) {
      return Result.failure(IllegalStateException("يرجى تفعيل البلوتوث في الهاتف أولاً."))
    }
    val devices =
      adapter.bondedDevices.orEmpty().map { d: BluetoothDevice ->
        BondedPrinterDevice(name = d.name ?: "طابعة بلوتوث", address = d.address)
      }
    return Result.success(devices)
  }

  @SuppressLint("MissingPermission")
  suspend fun printReceiptToBluetoothDevice(
    context: Context,
    deviceAddress: String,
    voucher: VoucherEntity,
    items: List<VoucherItemEntity>,
    tenantName: String,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (!hasBluetoothConnectPermission(context)) {
      return@withContext Result.failure(SecurityException("صلاحية البلوتوث مطلوبة للطباعة."))
    }
    val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    val adapter = btManager?.adapter
      ?: return@withContext Result.failure(IllegalStateException("محول البلوتوث غير متاح."))
    if (!adapter.isEnabled) {
      return@withContext Result.failure(IllegalStateException("البلوتوث مغلق."))
    }
    val device =
      try {
        adapter.getRemoteDevice(deviceAddress)
      } catch (e: Exception) {
        return@withContext Result.failure(e)
      }

    val receiptText = buildString {
      appendLine("===============================")
      appendLine(tenantName)
      appendLine("سند رقم: ${voucher.voucherNumber}")
      appendLine("البئر: ${voucher.wellNameSnapshot}")
      appendLine("المستفيد: ${voucher.beneficiaryNameSnapshot}")
      appendLine("-------------------------------")
      items.forEach { item ->
        appendLine("${item.unitNameSnapshot}: ${item.quantityOrDuration} x ${item.unitPriceSnapshot} = ${item.lineTotal}")
      }
      appendLine("-------------------------------")
      appendLine("الإجمالي: ${voucher.total} ${voucher.currency}")
      appendLine("المدفوع: ${voucher.paidAmount} ${voucher.currency}")
      appendLine("المتبقي: ${voucher.remainingAmount} ${voucher.currency}")
      appendLine("===============================")
      appendLine("\n\n")
    }

    return@withContext try {
      val socket = device.createRfcommSocketToServiceRecord(sppUuid)
      socket.use { s ->
        s.connect()
        val out = s.outputStream
        // ESC/POS init + UTF-8 text + paper feed
        out.write(byteArrayOf(0x1B, 0x40))
        out.write(receiptText.toByteArray(StandardCharsets.UTF_8))
        out.write(byteArrayOf(0x1B, 0x64, 0x03))
        out.flush()
      }
      Result.success(Unit)
    } catch (e: Exception) {
      Result.failure(IllegalStateException("تعذر الاتصال بطابعة البلوتوث: ${e.localizedMessage ?: "خطأ اتصال"}"))
    }
  }

  private fun translateStatus(status: String): String =
    when (status) {
      "PAID" -> "مدفوع بالكامل"
      "PARTIAL" -> "مدفوع جزئيًا"
      "UNPAID" -> "غير مدفوع"
      "DRAFT" -> "مسودة"
      "CANCELLED" -> "ملغى"
      else -> status
    }
}

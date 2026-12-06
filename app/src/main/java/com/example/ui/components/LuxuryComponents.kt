package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.CurrencyCode
import com.example.security.BiometricCapability
import com.example.security.BiometricHelper
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberSuspended
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonArchived
import com.example.ui.theme.CrimsonContainer
import com.example.ui.theme.EmeraldActive
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.GoldContainerDark
import com.example.ui.theme.RoyalGold
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LuxuryCard(
  modifier: Modifier = Modifier,
  highlighted: Boolean = false,
  onClick: (() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val borderColor =
    if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    else MaterialTheme.colorScheme.outline
  val containerColor = MaterialTheme.colorScheme.surface
  if (onClick != null) {
    Card(
      onClick = onClick,
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(18.dp),
      colors = CardDefaults.cardColors(containerColor = containerColor),
      border = BorderStroke(1.dp, borderColor),
    ) {
      Column(modifier = Modifier.padding(16.dp), content = content)
    }
  } else {
    Card(
      modifier = modifier.fillMaxWidth(),
      shape = RoundedCornerShape(18.dp),
      colors = CardDefaults.cardColors(containerColor = containerColor),
      border = BorderStroke(1.dp, borderColor),
    ) {
      Column(modifier = Modifier.padding(16.dp), content = content)
    }
  }
}

@Composable
fun GoldHeroBanner(
  title: String,
  subtitle: String,
  badgeText: String? = null,
  icon: ImageVector,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
    color = Color.Transparent,
  ) {
    Box(
      modifier =
        Modifier.background(
          Brush.linearGradient(
            colors =
              listOf(
                MaterialTheme.colorScheme.surface,
                GoldContainerDark,
              )
          )
        ).padding(18.dp)
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
          modifier = Modifier.size(52.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = icon,
              contentDescription = title,
              tint = BrightGold,
              modifier = Modifier.size(28.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = BrightGold,
            fontWeight = FontWeight.Bold,
          )
          Spacer(Modifier.height(4.dp))
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (!badgeText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            StatusBadge(text = badgeText, tone = BadgeTone.GOLD)
          }
        }
      }
    }
  }
}

enum class BadgeTone { GOLD, EMERALD, AMBER, CRIMSON, NEUTRAL }

@Composable
fun StatusBadge(
  text: String,
  tone: BadgeTone,
  modifier: Modifier = Modifier,
) {
  val (bg, fg) =
    when (tone) {
      BadgeTone.GOLD -> GoldContainerDark to BrightGold
      BadgeTone.EMERALD -> EmeraldContainer to EmeraldActive
      BadgeTone.AMBER -> AmberContainer to AmberSuspended
      BadgeTone.CRIMSON -> CrimsonContainer to CrimsonArchived
      BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(50),
    color = bg,
    border = BorderStroke(0.8.dp, fg.copy(alpha = 0.55f)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelMedium,
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}

@Composable
fun KpiMetricTile(
  label: String,
  value: String,
  icon: ImageVector,
  tone: BadgeTone = BadgeTone.GOLD,
  modifier: Modifier = Modifier,
) {
  val accent =
    when (tone) {
      BadgeTone.GOLD -> RoyalGold
      BadgeTone.EMERALD -> EmeraldActive
      BadgeTone.AMBER -> AmberSuspended
      BadgeTone.CRIMSON -> CrimsonArchived
      BadgeTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant,
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(imageVector = icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
fun GoldTextField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  singleLine: Boolean = true,
  enabled: Boolean = true,
  keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
  visualTransformation: VisualTransformation = VisualTransformation.None,
  leadingIcon: @Composable (() -> Unit)? = null,
  trailingIcon: @Composable (() -> Unit)? = null,
) {
  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    singleLine = singleLine,
    enabled = enabled,
    keyboardOptions = keyboardOptions,
    visualTransformation = visualTransformation,
    leadingIcon = leadingIcon,
    trailingIcon = trailingIcon,
    shape = RoundedCornerShape(14.dp),
    colors =
      OutlinedTextFieldDefaults.colors(
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        focusedLabelColor = MaterialTheme.colorScheme.primary,
      ),
    modifier = modifier.fillMaxWidth(),
  )
}

@Composable
fun GoldPrimaryButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(14.dp),
    colors =
      ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
      ),
    modifier = modifier.height(50.dp),
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(8.dp))
    }
    Text(text = text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
  }
}

@Composable
fun GoldOutlinedButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
    modifier = modifier.height(48.dp),
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(Modifier.width(6.dp))
    }
    Text(text = text, style = MaterialTheme.typography.labelLarge)
  }
}

@Composable
fun SectionHeader(
  title: String,
  subtitle: String? = null,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      color = BrightGold,
      fontWeight = FontWeight.Bold,
    )
    if (!subtitle.isNullOrBlank()) {
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Spacer(Modifier.height(4.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
  }
}

fun formatMoney(amount: Double, currencyCode: String): String {
  val nf = NumberFormat.getNumberInstance(Locale.US).apply {
    minimumFractionDigits = 0
    maximumFractionDigits = 2
  }
  val sym = CurrencyCode.fromString(currencyCode).symbol
  return "${nf.format(amount)} $sym"
}

fun formatMultiCurrencyMap(map: Map<String, Double>): String {
  if (map.isEmpty()) return "0.00"
  return map.entries.joinToString("  |  ") { (curr, valNum) -> formatMoney(valNum, curr) }
}

fun formatArabicTimestamp(epochMillis: Long): String {
  return SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(epochMillis))
}

fun statusTone(status: String): BadgeTone =
  when (status.uppercase()) {
    "ACTIVE", "PAID", "DELIVERED", "COMPLETED", "TRUSTED", "USED", "SYNCED", "DONE" -> BadgeTone.EMERALD
    "PARTIAL", "PENDING", "RUNNING", "TODO", "IN_PROGRESS", "OPEN", "MEDIUM" -> BadgeTone.AMBER
    "UNPAID", "SUSPENDED", "ARCHIVED", "CANCELLED", "REVOKED", "EXPIRED", "FAILED", "REVERSED", "HIGH" -> BadgeTone.CRIMSON
    else -> BadgeTone.GOLD
  }

fun statusArabicLabel(status: String): String =
  when (status.uppercase()) {
    "ACTIVE" -> "نشط"
    "SUSPENDED" -> "موقوف"
    "ARCHIVED" -> "مؤرشف"
    "PAID" -> "مدفوع بالكامل"
    "PARTIAL" -> "مدفوع جزئيًا"
    "UNPAID" -> "غير مدفوع"
    "DRAFT" -> "مسودة"
    "CANCELLED" -> "ملغى"
    "RUNNING" -> "قيد التشغيل"
    "COMPLETED" -> "مكتمل"
    "DELIVERED" -> "تم التسليم"
    "PENDING" -> "قيد الانتظار"
    "USED" -> "مستخدم"
    "EXPIRED" -> "منتهي"
    "TRUSTED" -> "موثوق"
    "REVOKED" -> "ملغى الثقة"
    "OPEN" -> "مفتوح"
    "TODO" -> "قيد الانتظار"
    "IN_PROGRESS" -> "جارٍ التنفيذ"
    "DONE" -> "منجزة"
    "REVERSED" -> "معكوسة"
    "HIGH" -> "عالية"
    "MEDIUM" -> "متوسطة"
    "LOW" -> "منخفضة"
    else -> status
  }

fun runWithSensitiveOpGuard(
  context: Context,
  requireBiometric: Boolean,
  actionTitle: String,
  onError: (String) -> Unit,
  onAuthorized: () -> Unit,
) {
  if (requireBiometric && BiometricHelper.checkCapability(context) == BiometricCapability.AVAILABLE) {
    BiometricHelper.authenticate(
      context = context,
      title = actionTitle,
      subtitle = "مطلوب تأكيد الهوية بالبصمة قبل تنفيذ هذه العملية الحساسة",
      onSuccess = onAuthorized,
      onError = onError,
    )
  } else {
    onAuthorized()
  }
}

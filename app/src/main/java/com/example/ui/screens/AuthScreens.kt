package com.example.ui.screens

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.repository.OtpDispatchResult
import com.example.security.BiometricHelper
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.components.BadgeTone
import com.example.ui.components.GoldOutlinedButton
import com.example.ui.components.GoldPrimaryButton
import com.example.ui.components.GoldTextField
import com.example.ui.components.LuxuryCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.BrightGold
import com.example.viewmodel.AuthScreenStage
import com.example.viewmodel.WaterAppViewModel

@Composable
fun AuthFlowHost(
  viewModel: WaterAppViewModel,
  stage: AuthScreenStage,
  isBusy: Boolean,
  biometricPhone: String?,
  pendingDevicePhone: String,
  otpResult: OtpDispatchResult?,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember { CredentialManager.create(context) }
  var showCloudOwnerDialog by remember { mutableStateOf(false) }
  var cloudOwnerError by remember { mutableStateOf<String?>(null) }

  Box(modifier = modifier.fillMaxSize()) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 20.dp, vertical = 24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Spacer(Modifier.height(12.dp))
      Image(
        painter = painterResource(R.drawable.water_emblem_icon),
        contentDescription = "شعار إدارة منظومة المياه",
        modifier = Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)),
      )
      Text(
        text = "إدارة منظومة المياه",
        style = MaterialTheme.typography.headlineSmall,
        color = BrightGold,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "المنصة المتكاملة لإدارة الآبار والضخ والسندات والصناديق",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      when (stage) {
        AuthScreenStage.SPLASH -> {
          LuxuryCard {
            Column(
              modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
              Text("جارٍ التحقق من الجلسة النشطة...", style = MaterialTheme.typography.bodyMedium)
            }
          }
        }

        AuthScreenStage.LOGIN -> {
          LoginFormCard(
            isBusy = isBusy,
            biometricPhone = biometricPhone,
            onLogin = viewModel::login,
            onGoActivate = { viewModel.setAuthStage(AuthScreenStage.FIRST_ACTIVATION) },
            onGoRecover = { viewModel.setAuthStage(AuthScreenStage.FORGOT_PASSWORD) },
            onBiometricUnlock = {
              BiometricHelper.authenticate(
                context = context,
                title = "تأكيد الهوية",
                subtitle = "استخدم بصمتك للدخول إلى حسابك",
                onSuccess = { viewModel.unlockWithBiometricHardware() },
                onError = { /* feedback handled if needed */ },
              )
            },
          )

          // Unobtrusive owner cloud admin trigger (NEVER a Developer role chip on user login)
          TextButton(
            onClick = {
              cloudOwnerError = null
              showCloudOwnerDialog = true
            },
            modifier = Modifier.testTag("cloud_owner_access_button"),
          ) {
            Icon(
              Icons.Rounded.AdminPanelSettings,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
              "صلاحية المالك السحابي (Google)",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        AuthScreenStage.FIRST_ACTIVATION -> {
          FirstActivationCard(
            isBusy = isBusy,
            onActivate = viewModel::activateWithInvitation,
            onBackToLogin = { viewModel.setAuthStage(AuthScreenStage.LOGIN) },
          )
        }

        AuthScreenStage.FORGOT_PASSWORD -> {
          ForgotPasswordCard(
            isBusy = isBusy,
            otpResult = otpResult,
            onRequestOtp = { phone -> viewModel.requestOtp(phone, "RECOVERY") },
            onCompleteRecovery = viewModel::recoverPassword,
            onBackToLogin = { viewModel.setAuthStage(AuthScreenStage.LOGIN) },
          )
        }

        AuthScreenStage.NEW_DEVICE_OTP -> {
          NewDeviceOtpCard(
            phone = pendingDevicePhone,
            otpResult = otpResult,
            isBusy = isBusy,
            onVerify = viewModel::verifyNewDeviceOtp,
            onCancel = { viewModel.setAuthStage(AuthScreenStage.LOGIN) },
          )
        }
      }
    }
  }

  if (showCloudOwnerDialog) {
    AlertDialog(
      onDismissRequest = { showCloudOwnerDialog = false },
      title = { Text("تحقق حساب المالك السحابي") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            "هذا المسار مخصص لمالك التطبيق المصرح له (mjdnaqda@gmail.com) عبر مصادقة Google الرسمية لإنشاء المؤسسات وإصدار دعوات التفعيل ومراقبة النظام.",
            style = MaterialTheme.typography.bodySmall,
          )
          if (!cloudOwnerError.isNullOrBlank()) {
            StatusBadge(cloudOwnerError!!, BadgeTone.CRIMSON)
          }
        }
      },
      confirmButton = {
        GoldPrimaryButton(
          text = "المصادقة عبر Google",
          onClick = {
            val activity = context as? Activity
            if (activity != null) {
              onGoogleSignInClicked(
                context = activity,
                credentialManager = credentialManager,
                onAuthSuccess = {
                  showCloudOwnerDialog = false
                  viewModel.unlockDeveloperFromVerifiedGoogle()
                },
                onAuthError = { msg -> cloudOwnerError = msg },
                scope = scope,
              )
            }
          },
        )
      },
      dismissButton = {
        TextButton(onClick = { showCloudOwnerDialog = false }) { Text("إغلاق") }
      },
    )
  }
}

@Composable
private fun LoginFormCard(
  isBusy: Boolean,
  biometricPhone: String?,
  onLogin: (String, String) -> Unit,
  onGoActivate: () -> Unit,
  onGoRecover: () -> Unit,
  onBiometricUnlock: () -> Unit,
) {
  var phone by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  var showPassword by rememberSaveable { mutableStateOf(false) }

  LuxuryCard(highlighted = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text(
        "تسجيل الدخول",
        style = MaterialTheme.typography.titleLarge,
        color = BrightGold,
        fontWeight = FontWeight.Bold,
      )
      Text(
        "أدخل رقم الهاتف وكلمة المرور للوصول إلى مؤسستك.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      GoldTextField(
        value = phone,
        onValueChange = { phone = it },
        label = "رقم الهاتف",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
        modifier = Modifier.testTag("login_phone_input"),
      )
      GoldTextField(
        value = password,
        onValueChange = { password = it },
        label = "كلمة المرور",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        trailingIcon = {
          IconButton(onClick = { showPassword = !showPassword }) {
            Icon(
              if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
              contentDescription = "إظهار أو إخفاء كلمة المرور",
            )
          }
        },
        modifier = Modifier.testTag("login_password_input"),
      )
      GoldPrimaryButton(
        text = if (isBusy) "جارٍ التحقق..." else "دخول",
        enabled = !isBusy,
        onClick = { onLogin(phone, password) },
        modifier = Modifier.fillMaxWidth().testTag("login_submit_button"),
      )

      if (!biometricPhone.isNullOrBlank()) {
        GoldOutlinedButton(
          text = "الدخول السريع بالبصمة ($biometricPhone)",
          icon = Icons.Rounded.Fingerprint,
          onClick = onBiometricUnlock,
          modifier = Modifier.fillMaxWidth().testTag("biometric_unlock_button"),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        TextButton(onClick = onGoActivate, modifier = Modifier.testTag("goto_first_activation")) {
          Text("تفعيل الحساب لأول مرة")
        }
        TextButton(onClick = onGoRecover, modifier = Modifier.testTag("goto_forgot_password")) {
          Text("نسيت كلمة المرور؟")
        }
      }
    }
  }
}

@Composable
private fun FirstActivationCard(
  isBusy: Boolean,
  onActivate: (String, String, String, String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  var phone by rememberSaveable { mutableStateOf("") }
  var inviteCode by rememberSaveable { mutableStateOf("") }
  var password by rememberSaveable { mutableStateOf("") }
  var confirmPassword by rememberSaveable { mutableStateOf("") }
  var showPass by rememberSaveable { mutableStateOf(false) }

  LuxuryCard(highlighted = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          "التفعيل الأول للحساب",
          style = MaterialTheme.typography.titleLarge,
          color = BrightGold,
          fontWeight = FontWeight.Bold,
        )
        StatusBadge("بدون SMS", BadgeTone.EMERALD)
      }
      Text(
        "أدخل رقم هاتفك وكود الدعوة الممنوح لك، ثم عيّن كلمة المرور فورًا.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      GoldTextField(
        value = phone,
        onValueChange = { phone = it },
        label = "رقم الهاتف المسجل في الدعوة",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
        modifier = Modifier.testTag("activate_phone_input"),
      )
      GoldTextField(
        value = inviteCode,
        onValueChange = { inviteCode = it.uppercase() },
        label = "كود الدعوة (مثال: WM-XXXX-YYYY)",
        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
        modifier = Modifier.testTag("activate_code_input"),
      )
      GoldTextField(
        value = password,
        onValueChange = { password = it },
        label = "كلمة المرور الجديدة (8 أحرف + رقم)",
        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
          IconButton(onClick = { showPass = !showPass }) {
            Icon(if (showPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, contentDescription = "تبديل")
          }
        },
        modifier = Modifier.testTag("activate_password_input"),
      )
      GoldTextField(
        value = confirmPassword,
        onValueChange = { confirmPassword = it },
        label = "تأكيد كلمة المرور",
        visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = Modifier.testTag("activate_confirm_input"),
      )
      GoldPrimaryButton(
        text = if (isBusy) "جارٍ التفعيل..." else "تفعيل الحساب والدخول",
        enabled = !isBusy,
        onClick = { onActivate(phone, inviteCode, password, confirmPassword) },
        modifier = Modifier.fillMaxWidth().testTag("activate_submit_button"),
      )
      TextButton(onClick = onBackToLogin, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text("العودة إلى تسجيل الدخول")
      }
    }
  }
}

@Composable
private fun ForgotPasswordCard(
  isBusy: Boolean,
  otpResult: OtpDispatchResult?,
  onRequestOtp: (String) -> Unit,
  onCompleteRecovery: (String, String, String, String) -> Unit,
  onBackToLogin: () -> Unit,
) {
  var phone by rememberSaveable { mutableStateOf("") }
  var otpCode by rememberSaveable { mutableStateOf("") }
  var newPass by rememberSaveable { mutableStateOf("") }
  var confirm by rememberSaveable { mutableStateOf("") }

  LuxuryCard(highlighted = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("استعادة الحساب وتعيين كلمة مرور", style = MaterialTheme.typography.titleLarge, color = BrightGold, fontWeight = FontWeight.Bold)
      Text(
        "تُحفظ جميع مؤسساتك وآبارك وسجلاتك السابقة دون إنشاء حساب جديد.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      GoldTextField(
        value = phone,
        onValueChange = { phone = it },
        label = "رقم الهاتف المسجل",
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
      )
      GoldOutlinedButton(
        text = "طلب رمز التحقق (OTP)",
        enabled = !isBusy && phone.isNotBlank(),
        onClick = { onRequestOtp(phone) },
        modifier = Modifier.fillMaxWidth(),
      )
      if (otpResult != null) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
          color = MaterialTheme.colorScheme.surfaceVariant,
        ) {
          Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(otpResult.deliveryNotice, style = MaterialTheme.typography.bodySmall)
            Text(
              "رمز الاختبار المحلي المؤقت: ${otpResult.localSimulationOtpForOfflineTesting}",
              style = MaterialTheme.typography.titleSmall,
              color = BrightGold,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
      GoldTextField(value = otpCode, onValueChange = { otpCode = it }, label = "رمز التحقق")
      GoldTextField(value = newPass, onValueChange = { newPass = it }, label = "كلمة المرور الجديدة", visualTransformation = PasswordVisualTransformation())
      GoldTextField(value = confirm, onValueChange = { confirm = it }, label = "تأكيد كلمة المرور", visualTransformation = PasswordVisualTransformation())
      GoldPrimaryButton(
        text = "تأكيد الاستعادة",
        enabled = !isBusy,
        onClick = { onCompleteRecovery(phone, otpCode, newPass, confirm) },
        modifier = Modifier.fillMaxWidth(),
      )
      TextButton(onClick = onBackToLogin, modifier = Modifier.align(Alignment.CenterHorizontally)) {
        Text("العودة لتسجيل الدخول")
      }
    }
  }
}

@Composable
private fun NewDeviceOtpCard(
  phone: String,
  otpResult: OtpDispatchResult?,
  isBusy: Boolean,
  onVerify: (String) -> Unit,
  onCancel: () -> Unit,
) {
  var otp by rememberSaveable { mutableStateOf("") }
  LuxuryCard(highlighted = true) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Text("توثيق جهاز جديد", style = MaterialTheme.typography.titleLarge, color = BrightGold, fontWeight = FontWeight.Bold)
      Text("تم رصد دخول من جهاز جديد لحساب $phone. أدخل رمز التحقق لربط الجهاز.", style = MaterialTheme.typography.bodySmall)
      if (otpResult != null) {
        StatusBadge("الرمز المؤقت: ${otpResult.localSimulationOtpForOfflineTesting}", BadgeTone.GOLD)
      }
      GoldTextField(value = otp, onValueChange = { otp = it }, label = "رمز التحقق (6 أرقام)", keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
      GoldPrimaryButton(text = "تأكيد الجهاز والدخول", enabled = !isBusy, onClick = { onVerify(otp) }, modifier = Modifier.fillMaxWidth())
      TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("إلغاء") }
    }
  }
}

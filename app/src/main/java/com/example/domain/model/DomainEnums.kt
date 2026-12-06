package com.example.domain.model

enum class UserRole(val arabicLabel: String) {
  DEVELOPER("المطور"),
  MANAGER("المدير"),
  ACCOUNTANT("المحاسب"),
  WORKER("العامل");

  companion object {
    fun fromString(raw: String): UserRole =
      entries.firstOrNull { it.name == raw } ?: WORKER
  }
}

enum class RecordStatus(val arabicLabel: String) {
  ACTIVE("نشط"),
  SUSPENDED("موقوف"),
  ARCHIVED("مؤرشف");

  companion object {
    fun fromString(raw: String): RecordStatus =
      entries.firstOrNull { it.name == raw } ?: ACTIVE
  }
}

enum class CurrencyCode(val arabicLabel: String, val symbol: String) {
  YER("ريال يمني", "ر.ي"),
  SAR("ريال سعودي", "ر.س"),
  USD("دولار أمريكي", "$");

  companion object {
    fun fromString(raw: String): CurrencyCode =
      entries.firstOrNull { it.name == raw } ?: YER
  }
}

enum class WellOperatingType(val arabicLabel: String) {
  SOLAR("شمسية"),
  DIESEL("ديزل"),
  HYBRID("مختلطة"),
  CUSTOM("مخصصة");

  companion object {
    fun fromString(raw: String): WellOperatingType =
      entries.firstOrNull { it.name == raw } ?: SOLAR
  }
}

enum class CalculationMethodType(val arabicLabel: String) {
  TIME("بالوقت"),
  QUANTITY("بالكمية"),
  MIXED("مختلط");

  companion object {
    fun fromString(raw: String): CalculationMethodType =
      entries.firstOrNull { it.name == raw } ?: TIME
  }
}

enum class DomainModule {
  TENANTS,
  WELLS,
  USERS,
  OPERATIONS,
  DELIVERIES,
  VOUCHERS,
  PAYMENTS,
  CASHBOXES,
  EXPENSES,
  REPORTS,
  AUDIT,
  DEVELOPER_CENTER,
}

enum class PermissionAction {
  VIEW,
  ADD,
  EDIT,
  APPROVE,
  CANCEL,
  PRINT,
  SHARE,
  COLLECT,
  CLOSE,
}

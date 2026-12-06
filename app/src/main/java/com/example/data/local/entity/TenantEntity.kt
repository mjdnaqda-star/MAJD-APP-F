package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "tenants",
  indices = [
    Index(value = ["code"], unique = true),
    Index(value = ["managerUid"]),
    Index(value = ["status"]),
  ],
)
data class TenantEntity(
  @PrimaryKey val id: String,
  val code: String,
  val name: String,
  val ownerName: String,
  val managerUid: String,
  val phone: String,
  val email: String? = null,
  val address: String = "",
  val activityDescription: String = "",
  val defaultCurrency: String = "YER",
  val status: String = "ACTIVE",
  val subscriptionPlan: String = "STANDARD",
  val createdAt: Long,
  val updatedAt: Long,
  val createdBy: String,
  val updatedBy: String,
)

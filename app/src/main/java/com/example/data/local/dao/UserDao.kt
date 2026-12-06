package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.UserEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {
  @Query("SELECT * FROM users WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeUsersByTenant(tenantId: String): Flow<List<UserEntity>>

  @Query("SELECT * FROM users WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  suspend fun getUsersByTenant(tenantId: String): List<UserEntity>

  @Query("SELECT * FROM users WHERE uid = :uid AND tenantId = :tenantId LIMIT 1")
  suspend fun getUserByUidAndTenant(uid: String, tenantId: String): UserEntity?

  @Query("SELECT * FROM users WHERE uid = :uid LIMIT 1")
  suspend fun getUserByUidForAuth(uid: String): UserEntity?

  @Query("SELECT * FROM users WHERE phone = :phone LIMIT 1")
  suspend fun getUserByPhone(phone: String): UserEntity?

  @Query("SELECT COUNT(*) FROM users WHERE tenantId = :tenantId AND status = 'ACTIVE'")
  fun observeActiveUserCount(tenantId: String): Flow<Int>

  @Query("SELECT COUNT(*) FROM users")
  suspend fun countAllUsersForDeveloper(): Int

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertUser(user: UserEntity)

  @Update
  suspend fun updateUser(user: UserEntity)
}

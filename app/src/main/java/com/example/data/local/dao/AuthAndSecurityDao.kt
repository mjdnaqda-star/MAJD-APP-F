package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.InvitationEntity
import com.example.data.local.entity.TrustedDeviceEntity
import com.example.data.local.entity.UserSessionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AuthAndSecurityDao {
  @Query("SELECT * FROM invitations WHERE tenantId = :tenantId ORDER BY createdAt DESC")
  fun observeInvitationsByTenant(tenantId: String): Flow<List<InvitationEntity>>

  @Query("SELECT * FROM invitations ORDER BY createdAt DESC")
  fun observeAllInvitationsForDeveloper(): Flow<List<InvitationEntity>>

  @Query("SELECT * FROM invitations WHERE inviteCode = :inviteCode LIMIT 1")
  suspend fun getInvitationByCode(inviteCode: String): InvitationEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertInvitation(invitation: InvitationEntity)

  @Update
  suspend fun updateInvitation(invitation: InvitationEntity)

  @Query("SELECT * FROM trusted_devices WHERE tenantId = :tenantId AND userUid = :userUid ORDER BY lastSeenAt DESC")
  fun observeDevicesForUser(tenantId: String, userUid: String): Flow<List<TrustedDeviceEntity>>

  @Query("SELECT * FROM trusted_devices WHERE userUid = :userUid AND deviceFingerprint = :fingerprint LIMIT 1")
  suspend fun getDevice(userUid: String, fingerprint: String): TrustedDeviceEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDevice(device: TrustedDeviceEntity)

  @Query("UPDATE trusted_devices SET status = 'REVOKED' WHERE id = :deviceId AND tenantId = :tenantId")
  suspend fun revokeDevice(deviceId: String, tenantId: String)

  @Query("SELECT * FROM user_sessions WHERE tenantId = :tenantId AND userUid = :userUid ORDER BY createdAt DESC")
  fun observeSessionsForUser(tenantId: String, userUid: String): Flow<List<UserSessionEntity>>

  @Query("SELECT * FROM user_sessions WHERE isActive = 1 ORDER BY createdAt DESC LIMIT 1")
  suspend fun getLatestActiveSession(): UserSessionEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insertSession(session: UserSessionEntity)

  @Query("UPDATE user_sessions SET isActive = 0, revokedAt = :revokedAt WHERE userUid = :userUid AND isActive = 1")
  suspend fun deactivateUserSessions(userUid: String, revokedAt: Long)

  @Query("UPDATE user_sessions SET isActive = 0, revokedAt = :revokedAt WHERE id = :sessionId AND tenantId = :tenantId")
  suspend fun revokeSession(sessionId: String, tenantId: String, revokedAt: Long)
}

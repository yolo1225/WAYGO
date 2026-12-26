package com.waygo.identity.mapper;

import com.waygo.identity.entity.AccountEntity;
import com.waygo.identity.entity.MailTaskEntity;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AuthMapper {
  Long lockManagementGuard();

  Integer lockAccountStatus(@Param("userId") long userId);

  Integer accountStatus(@Param("userId") long userId);

  int activeManagerCount();

  void setAccountStatus(@Param("userId") long userId, @Param("status") int status);

  List<String> roles(@Param("userId") long userId);

  List<String> permissions(@Param("userId") long userId);

  List<Long> findAccountIds(@Param("email") String email);

  void insertAccount(@Param("email") String email, @Param("passwordHash") String passwordHash);

  long findAccountId(@Param("email") String email);

  void markEmailVerified(@Param("userId") long userId);

  List<AccountEntity> findLoginAccounts(@Param("email") String email);

  void insertSession(
      @Param("userId") long userId,
      @Param("sessionDigest") byte[] sessionDigest,
      @Param("csrfSecret") byte[] csrfSecret,
      @Param("expiresAt") Timestamp expiresAt);

  int deleteSession(@Param("sessionDigest") byte[] sessionDigest);

  Long countRecentResetRequests(@Param("kind") int kind, @Param("email") String email);

  void invalidateTokens(@Param("userId") long userId, @Param("kind") int kind);

  void updatePassword(@Param("passwordHash") String passwordHash, @Param("userId") long userId);

  void deleteUserSessions(@Param("userId") long userId);

  void updateGender(@Param("gender") Integer gender, @Param("userId") long userId);

  List<Map<String, Object>> findPublicProfile(
      @Param("target") long target, @Param("viewer") long viewer);

  List<Long> findActiveSessionUsers(@Param("sessionDigest") byte[] sessionDigest);

  Boolean hasBlockBetween(@Param("firstUser") long firstUser, @Param("secondUser") long secondUser);

  List<String> findAvatarKeys(@Param("userId") long userId);

  void updateAvatarKey(@Param("key") String key, @Param("userId") long userId);

  Boolean isEligible(@Param("userId") long userId);

  List<byte[]> findActiveSessionCsrfSecrets(@Param("sessionDigest") byte[] sessionDigest);

  List<Map<String, Object>> findOwnProfile(@Param("userId") long userId);

  void insertProfile(@Param("userId") long userId);

  void insertScheduleLock(@Param("userId") long userId);

  void insertToken(
      @Param("userId") long userId,
      @Param("kind") int kind,
      @Param("tokenDigest") byte[] tokenDigest,
      @Param("expiresAt") Timestamp expiresAt);

  long findTokenId(@Param("tokenDigest") byte[] tokenDigest);

  void insertMailTask(
      @Param("tokenId") long tokenId,
      @Param("email") String email,
      @Param("keyVersion") String keyVersion,
      @Param("nonce") byte[] nonce,
      @Param("ciphertext") byte[] ciphertext);

  List<MailTaskEntity> lockAvailableMailTasks(
      @Param("maxAttempts") int maxAttempts, @Param("batchSize") int batchSize);

  void deleteMailTask(@Param("taskId") long taskId);

  int rescheduleMailTask(
      @Param("retrySeconds") int retrySeconds,
      @Param("taskId") long taskId,
      @Param("maxAttempts") int maxAttempts);

  List<Long> lockUnusedTokenUsers(
      @Param("tokenDigest") byte[] tokenDigest, @Param("kind") int kind);

  int markTokenUsed(@Param("tokenDigest") byte[] tokenDigest);

  void updateNickname(@Param("value") String value, @Param("userId") long userId);

  void updateSchool(@Param("value") String value, @Param("userId") long userId);

  void updateCollege(@Param("value") String value, @Param("userId") long userId);
}

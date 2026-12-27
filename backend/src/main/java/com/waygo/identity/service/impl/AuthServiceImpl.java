package com.waygo.identity.service.impl;

import com.waygo.identity.dto.response.AvatarResponse;
import com.waygo.identity.dto.response.CsrfResponse;
import com.waygo.identity.dto.response.LoginResponse;
import com.waygo.identity.dto.response.OwnProfileResponse;
import com.waygo.identity.dto.response.PublicProfileResponse;
import com.waygo.identity.entity.AccountEntity;
import com.waygo.identity.entity.MailTaskEntity;
import com.waygo.identity.mapper.AuthMapper;
import com.waygo.identity.service.AuthService;
import com.waygo.identity.validation.CredentialLimits;
import com.waygo.platform.exception.ApiError;
import com.waygo.platform.exception.ApiStatus;
import com.waygo.platform.security.SecurityContext;
import com.waygo.storage.exception.StorageException;
import com.waygo.storage.exception.StorageException.Kind;
import com.waygo.storage.service.FileStorageService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AuthServiceImpl implements AuthService {
  private static final Logger LOG = LoggerFactory.getLogger(AuthServiceImpl.class);
  private static final int VERIFY_TOKEN_KIND = 1;
  private static final int RESET_TOKEN_KIND = 2;
  private static final int GENDER_MALE = 1;
  private static final int GENDER_FEMALE = 2;
  private static final int GENDER_NON_BINARY = 3;
  private static final int GENDER_OTHER = 4;
  private static final int CSRF_LIFETIME_HOURS = 12;
  private static final int TOKEN_BYTES = 32;
  private static final int NONCE_BYTES = 12;
  private static final int GCM_TAG_BITS = 128;
  private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;
  private static final int MAX_AVATAR_DIMENSION = 4096;
  private static final int MAIL_BATCH_SIZE = 10;
  private static final int MAIL_MAX_ATTEMPTS = 5;
  private static final int MAIL_RETRY_SECONDS = 60;
  private static final int NICKNAME_MAXIMUM_LENGTH = 50;
  private static final int SCHOOL_MAXIMUM_LENGTH = 120;
  private static final int EDITABLE_PROFILE_FIELD_COUNT = 4;
  private static final int TOKEN_ENCRYPTION_ALGORITHM = 2;
  private static final int SESSION_LIFETIME_DAYS = 30;
  private static final long VERIFY_TOKEN_LIFETIME_HOURS = 24L;
  private static final long RESET_TOKEN_LIFETIME_MINUTES = 30L;
  private static final Map<String, Integer> GENDERS =
      Map.of(
          "MALE", GENDER_MALE,
          "FEMALE", GENDER_FEMALE,
          "NON_BINARY", GENDER_NON_BINARY,
          "OTHER", GENDER_OTHER);

  private final AuthMapper mapper;
  private final org.springframework.mail.javamail.JavaMailSender mailSender;
  private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
  private final SecureRandom random = new SecureRandom();
  private final byte[] encryptionKey;
  private final String publicUrl;
  private final boolean secureCookie;
  private final int resetRequestLimit;
  private final FileStorageService storage;
  private final boolean avatarUploadEnabled;

  public AuthServiceImpl(
      AuthMapper mapper,
      org.springframework.mail.javamail.JavaMailSender mailSender,
      @Value("${waygo.token-encryption-key:}") String encryptionKey,
      @Value("${waygo.public-url}") String publicUrl,
      @Value("${waygo.cookie-secure:true}") boolean secureCookie,
      @Value("${waygo.reset-request-limit:5}") int resetRequestLimit,
      FileStorageService storage,
      @Value("${waygo.avatar-upload-enabled:true}") boolean avatarUploadEnabled) {
    this.mapper = mapper;
    this.mailSender = mailSender;
    this.encryptionKey = encryptionKey.isBlank() ? null : Base64.getDecoder().decode(encryptionKey);
    this.publicUrl = publicUrl;
    this.secureCookie = secureCookie;
    this.resetRequestLimit = resetRequestLimit;
    this.storage = storage;
    this.avatarUploadEnabled = avatarUploadEnabled;
  }

  @Override
  public CsrfResponse csrf(HttpServletRequest request) {
    Long userId = findSessionUser(request);
    if (userId != null) {
      String sessionToken = sessionCsrfToken(request);
      if (sessionToken != null) return new CsrfResponse(sessionToken, Long.toString(userId));
    }
    String existing = cookie(request, CSRF_COOKIE);
    if (existing != null && validCsrfSignature(existing)) return new CsrfResponse(existing, null);
    String token = signedCsrfToken();
    setCookie(request, CSRF_COOKIE, token, Duration.ofHours(CSRF_LIFETIME_HOURS));
    return new CsrfResponse(token, null);
  }

  @Transactional
  @Override
  public void register(String email, String password) {
    validatePassword(password);
    String normalizedEmail = normalizeEmail(email);
    if (!mapper.findAccountIds(normalizedEmail).isEmpty()) return;
    mapper.insertAccount(normalizedEmail, passwords.encode(password));
    long userId = mapper.findAccountId(normalizedEmail);
    createProfileAndSchedule(userId);
  }

  @Transactional
  @Override
  public void verify(String token) {
    long userId = consumeToken(token, VERIFY_TOKEN_KIND);
    mapper.markEmailVerified(userId);
  }

  @Override
  public boolean sessionActive(String token, long userId) {
    return token != null && mapper.findActiveSessionUsers(digest(token)).contains(userId);
  }

  @Transactional
  @Override
  public LoginResponse login(String email, String password, HttpServletRequest request) {
    mapper.lockManagementGuard();
    List<AccountEntity> accounts = mapper.findLoginAccounts(normalizeEmail(email));
    AccountEntity account = accounts.isEmpty() ? null : accounts.getFirst();
    if (account == null
        || account.status() != 1
        || !passwords.matches(password, account.passwordHash()))
      throw new ApiError(ApiStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "邮箱或密码不正确");
    LoginResponse result = new LoginResponse(Long.toString(account.id()), eligible(account.id()));
    String previousSession = cookie(request, SESSION_COOKIE);
    if (previousSession != null) mapper.deleteSession(digest(previousSession));
    String session = randomToken();
    Duration lifetime = Duration.ofDays(SESSION_LIFETIME_DAYS);
    mapper.insertSession(
        account.id(),
        digest(session),
        randomBytes(TOKEN_BYTES),
        Timestamp.from(Instant.now().plus(lifetime)));
    updateSessionCookiesAfterCommit(request, session, lifetime);
    return result;
  }

  @Transactional
  @Override
  public void logout(HttpServletRequest request) {
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
    if (mapper.deleteSession(digest(session)) == 0)
      throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    updateSessionCookiesAfterCommit(request, "", Duration.ZERO);
  }

  @Transactional
  @Override
  public void requestReset(String email) {
    String normalizedEmail = normalizeEmail(email);
    Long count = mapper.countRecentResetRequests(RESET_TOKEN_KIND, normalizedEmail);
    if (count != null && count >= resetRequestLimit)
      throw new ApiError(ApiStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "请求过于频繁，请稍后再试");
    List<Long> ids = mapper.findAccountIds(normalizedEmail);
    if (ids.isEmpty()) return;
    mapper.invalidateTokens(ids.getFirst(), RESET_TOKEN_KIND);
    createToken(
        ids.getFirst(),
        RESET_TOKEN_KIND,
        randomToken(),
        Duration.ofMinutes(RESET_TOKEN_LIFETIME_MINUTES),
        normalizedEmail);
  }

  @Transactional
  @Override
  public void reset(String token, String newPassword) {
    validatePassword(newPassword);
    long userId = consumeToken(token, RESET_TOKEN_KIND);
    mapper.updatePassword(passwords.encode(newPassword), userId);
    mapper.deleteUserSessions(userId);
  }

  @Override
  public OwnProfileResponse me(HttpServletRequest request) {
    long userId = requireSession(request);
    return ownProfile(userId);
  }

  @Override
  public OwnProfileResponse patchProfile(
      HttpServletRequest request, tools.jackson.databind.JsonNode patch) {
    long userId = requireSession(request);
    if (patch == null || !patch.isObject() || patch.isEmpty())
      throw invalidField("profile", "请填写资料");
    int editableFieldCount = 0;
    for (String field : List.of("nickname", "school", "college", "gender")) {
      if (patch.has(field)) editableFieldCount++;
    }
    if (patch.size() > EDITABLE_PROFILE_FIELD_COUNT || patch.size() != editableFieldCount)
      throw invalidField("profile", "存在不可编辑字段");
    String nickname = field(patch, "nickname");
    String school = field(patch, "school");
    String college = field(patch, "college");
    String genderValue = field(patch, "gender");
    if (patch.has("nickname")
        && (nickname == null || nickname.isBlank() || nickname.length() > NICKNAME_MAXIMUM_LENGTH))
      throw invalidField("nickname", "昵称长度须为 1 到 50 个字符");
    if (patch.has("school") && school != null && school.length() > SCHOOL_MAXIMUM_LENGTH)
      throw invalidField("school", "学校最多 120 个字符");
    if (patch.has("college") && college != null && college.length() > SCHOOL_MAXIMUM_LENGTH)
      throw invalidField("college", "学院最多 120 个字符");
    Integer gender = genderValue == null ? null : GENDERS.get(genderValue);
    if (patch.has("gender") && genderValue != null && gender == null)
      throw invalidField("gender", "性别选项无效");
    if (patch.has("nickname")) mapper.updateNickname(nickname, userId);
    if (patch.has("school")) mapper.updateSchool(nullIfEmpty(school), userId);
    if (patch.has("college")) mapper.updateCollege(nullIfEmpty(college), userId);
    if (patch.has("gender")) mapper.updateGender(gender, userId);
    return ownProfile(userId);
  }

  @Override
  public PublicProfileResponse publicProfile(HttpServletRequest request, String requestedId) {
    long viewer = requireSession(request);
    long target;
    try {
      target = Long.parseLong(requestedId);
    } catch (NumberFormatException exception) {
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资料不存在");
    }
    List<Map<String, Object>> rows = mapper.findPublicProfile(target, viewer);
    if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资料不存在");
    return projectProfile(rows.getFirst());
  }

  private long requireSession(HttpServletRequest request) {
    Long userId = findSessionUser(request);
    if (userId == null) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
    return userId;
  }

  @Override
  public void requireEligibleUser() {
    long userId = SecurityContext.userId();
    if (!eligible(userId)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先完善昵称");
  }

  @Override
  public Long findSessionUser(HttpServletRequest request) {
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) return null;
    List<Long> ids = mapper.findActiveSessionUsers(digest(session));
    return ids.isEmpty() ? null : ids.getFirst();
  }

  @Override
  public long publicViewer() {
    long userId = SecurityContext.userId();
    if (!eligible(userId)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先完善昵称");
    return userId;
  }

  @Override
  public byte[] avatar(HttpServletRequest request, String userId) {
    long viewer = requireSession(request);
    long target;
    try {
      target = Long.parseLong(userId);
    } catch (NumberFormatException exception) {
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    }
    if (viewer != target) {
      if (!eligible(viewer)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先完善昵称");
      boolean hidden = Boolean.TRUE.equals(mapper.hasBlockBetween(viewer, target));
      if (hidden) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    }
    List<String> keys = mapper.findAvatarKeys(target);
    if (keys.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    try {
      return storage.read(keys.getFirst());
    } catch (StorageException exception) {
      if (exception.kind() == Kind.NOT_FOUND) {
        throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
      }
      throw new ApiError(ApiStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "头像暂时无法读取，请稍后重试");
    }
  }

  @Override
  public AvatarResponse uploadAvatar(
      HttpServletRequest request, String filename, byte[] bytes, String contentType) {
    long userId = requireSession(request);
    if (!avatarUploadEnabled) {
      throw new ApiError(ApiStatus.SERVICE_UNAVAILABLE, "AVATAR_UPLOAD_PAUSED", "头像上传暂时维护中，请稍后重试");
    }
    if (bytes.length > MAX_AVATAR_BYTES)
      throw new ApiError(ApiStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "头像文件不能超过 2 MiB");
    if (!"image/png".equals(contentType) && !"image/jpeg".equals(contentType))
      throw new ApiError(
          ApiStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "请选择 JPEG 或 PNG 图片");
    byte[] normalized = normalizeAvatar(bytes);
    String key = randomToken().replace("-", "_") + ".png";
    try {
      storage.write(key, normalized);
    } catch (StorageException exception) {
      if (exception.kind() == Kind.UNAVAILABLE) {
        LOG.warn("AVATAR_UPLOAD_UNCERTAIN key={}", key);
      }
      throw new ApiError(ApiStatus.SERVICE_UNAVAILABLE, "STORAGE_UNAVAILABLE", "头像暂时无法保存，请稍后重试");
    }
    try {
      if (mapper.updateAvatarKey(key, userId) != 1) {
        throw new IllegalStateException("Avatar profile update failed");
      }
    } catch (RuntimeException exception) {
      compensateAvatar(key, userId);
      throw new ApiError(
          ApiStatus.SERVICE_UNAVAILABLE, "AVATAR_SAVE_UNAVAILABLE", "头像暂时无法保存，请稍后重试");
    }
    return new AvatarResponse("/api/v1/users/" + userId + "/avatar");
  }

  private byte[] normalizeAvatar(byte[] bytes) {
    try (var imageStream =
        new javax.imageio.stream.MemoryCacheImageInputStream(
            new java.io.ByteArrayInputStream(bytes))) {
      var readers = javax.imageio.ImageIO.getImageReaders(imageStream);
      if (!readers.hasNext())
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
      var reader = readers.next();
      java.awt.image.BufferedImage input;
      try {
        reader.setInput(imageStream, true, true);
        if (reader.getWidth(0) > MAX_AVATAR_DIMENSION
            || reader.getHeight(0) > MAX_AVATAR_DIMENSION) {
          throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片尺寸过大");
        }
        input = reader.read(0);
      } finally {
        reader.dispose();
      }
      if (input == null) throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
      var output =
          new java.awt.image.BufferedImage(
              input.getWidth(), input.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
      var graphics = output.createGraphics();
      try {
        graphics.drawImage(input, 0, 0, null);
      } finally {
        graphics.dispose();
      }
      var normalized = new java.io.ByteArrayOutputStream();
      if (!javax.imageio.ImageIO.write(output, "PNG", normalized))
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "无法处理图片");
      return normalized.toByteArray();
    } catch (java.io.IOException exception) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
    }
  }

  private void compensateAvatar(String key, long userId) {
    try {
      // A commit can succeed even when its acknowledgement is lost. Never delete a referenced key.
      if (mapper.findAvatarKeys(userId).contains(key)) return;
      storage.delete(key);
    } catch (RuntimeException exception) {
      LOG.error("AVATAR_CLEANUP_PENDING key={}", key);
    }
  }

  @org.springframework.scheduling.annotation.Scheduled(
      fixedDelayString = "${WAYGO_MAIL_POLL_MILLIS:5000}")
  public void pollMailTasks() {
    deliverMailTasks(mailSender);
  }

  @Override
  public boolean eligible(long userId) {
    return Boolean.TRUE.equals(mapper.isEligible(userId));
  }

  @Override
  public boolean csrfValid(HttpServletRequest request, boolean authenticated) {
    String submitted = request.getHeader("X-CSRF-Token");
    if (submitted == null) return false;
    String expected = authenticated ? sessionCsrfToken(request) : cookie(request, CSRF_COOKIE);
    if (expected == null || (!authenticated && !validCsrfSignature(expected))) return false;
    return MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8));
  }

  private String sessionCsrfToken(HttpServletRequest request) {
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) return null;
    List<byte[]> secrets = mapper.findActiveSessionCsrfSecrets(digest(session));
    return secrets.isEmpty()
        ? null
        : Base64.getUrlEncoder().withoutPadding().encodeToString(secrets.getFirst());
  }

  private OwnProfileResponse ownProfile(long userId) {
    List<Map<String, Object>> rows = mapper.findOwnProfile(userId);
    if (rows.isEmpty()) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    Map<String, Object> row = rows.getFirst();
    PublicProfileResponse profile = projectProfile(row);
    return new OwnProfileResponse(
        profile.userId(),
        profile.nickname(),
        profile.school(),
        profile.college(),
        profile.gender(),
        profile.avatarUrl(),
        (String) row.get("email"),
        row.get("email_verified_at") != null,
        profile.nickname() != null && !profile.nickname().isBlank(),
        mapper.roles(userId),
        mapper.permissions(userId));
  }

  private PublicProfileResponse projectProfile(Map<String, Object> row) {
    String userId = String.valueOf(row.get("userId"));
    String gender = null;
    if (row.get("gender") instanceof Number number) {
      gender =
          GENDERS.entrySet().stream()
              .filter(entry -> entry.getValue().equals(number.intValue()))
              .map(Map.Entry::getKey)
              .findFirst()
              .orElse(null);
    }
    return new PublicProfileResponse(
        userId,
        (String) row.get("nickname"),
        (String) row.get("school"),
        (String) row.get("college"),
        gender,
        row.get("avatar_key") == null ? null : "/api/v1/users/" + userId + "/avatar");
  }

  private void createProfileAndSchedule(long userId) {
    mapper.insertProfile(userId);
    mapper.insertScheduleLock(userId);
  }

  private void createToken(long userId, int kind, String token, Duration lifetime, String email) {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES)
      throw new IllegalStateException(
          "WAYGO_TOKEN_ENCRYPTION_KEY must contain 32 base64-decoded bytes");
    mapper.insertToken(userId, kind, digest(token), Timestamp.from(Instant.now().plus(lifetime)));
    long tokenId = mapper.findTokenId(digest(token));
    byte[] nonce = randomBytes(NONCE_BYTES);
    byte[] ciphertext;
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(
          Cipher.ENCRYPT_MODE,
          new SecretKeySpec(encryptionKey, "AES"),
          new GCMParameterSpec(GCM_TAG_BITS, nonce));
      ciphertext = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
    } catch (Exception exception) {
      throw new IllegalStateException("Unable to protect email delivery token", exception);
    }
    mapper.insertMailTask(
        tokenId, email, Integer.toString(TOKEN_ENCRYPTION_ALGORITHM), nonce, ciphertext);
  }

  @Transactional
  public int deliverMailTasks(org.springframework.mail.javamail.JavaMailSender sender) {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES) return 0;
    List<MailTaskEntity> tasks = mapper.lockAvailableMailTasks(MAIL_MAX_ATTEMPTS, MAIL_BATCH_SIZE);
    for (MailTaskEntity task : tasks) {
      if (task.usedAt() != null || task.expiresAt().toInstant().isBefore(Instant.now())) {
        mapper.deleteMailTask(task.id());
        continue;
      }
      try {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(
            Cipher.DECRYPT_MODE,
            new SecretKeySpec(encryptionKey, "AES"),
            new GCMParameterSpec(GCM_TAG_BITS, task.nonce()));
        String token = new String(cipher.doFinal(task.ciphertext()), StandardCharsets.UTF_8);
        String route = task.kind() == VERIFY_TOKEN_KIND ? "verify-email" : "reset-password";
        String action = task.kind() == VERIFY_TOKEN_KIND ? "验证邮箱" : "重设密码";
        var message = sender.createMimeMessage();
        var helper =
            new org.springframework.mail.javamail.MimeMessageHelper(
                message, StandardCharsets.UTF_8.name());
        helper.setTo(task.email());
        helper.setSubject("WAYGO · " + action);
        helper.setText(
            "<p>请打开以下链接"
                + action
                + "。</p><p><a href=\""
                + publicUrl
                + "/"
                + route
                + "?token="
                + java.net.URLEncoder.encode(token, StandardCharsets.UTF_8)
                + "\">"
                + action
                + "</a></p><p>若你没有发起此请求，请忽略邮件。</p>",
            true);
        sender.send(message);
        mapper.deleteMailTask(task.id());
      } catch (Exception exception) {
        int attempts = mapper.rescheduleMailTask(MAIL_RETRY_SECONDS, task.id(), MAIL_MAX_ATTEMPTS);
        if (attempts == 0 || task.attempts() + 1 >= MAIL_MAX_ATTEMPTS)
          mapper.deleteMailTask(task.id());
      }
    }
    return tasks.size();
  }

  private long consumeToken(String token, int kind) {
    List<Long> ids = mapper.lockUnusedTokenUsers(digest(token), kind);
    if (ids.isEmpty()) throw new ApiError(ApiStatus.BAD_REQUEST, "TOKEN_INVALID", "链接无效或已过期");
    int updated = mapper.markTokenUsed(digest(token));
    if (updated != 1) throw new ApiError(ApiStatus.BAD_REQUEST, "TOKEN_INVALID", "链接无效或已过期");
    return ids.getFirst();
  }

  private String nullIfEmpty(String value) {
    return value != null && value.isEmpty() ? null : value;
  }

  private String field(tools.jackson.databind.JsonNode patch, String name) {
    if (!patch.has(name) || patch.get(name).isNull()) return null;
    if (!patch.get(name).isTextual()) throw invalidField(name, "字段格式无效");
    return patch.get(name).asText();
  }

  private void validatePassword(String password) {
    int length = password.getBytes(StandardCharsets.UTF_8).length;
    if (length < CredentialLimits.PASSWORD_MINIMUM_BYTES
        || length > CredentialLimits.PASSWORD_MAXIMUM_BYTES)
      throw invalidField("password", "密码长度须为 8 到 72 个 UTF-8 字节");
  }

  private String normalizeEmail(String email) {
    String normalized = email.strip().toLowerCase(java.util.Locale.ROOT);
    if (normalized.length() > CredentialLimits.EMAIL_MAXIMUM_LENGTH
        || !normalized.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
      throw invalidField("email", "请输入有效邮箱地址");
    return normalized;
  }

  private ApiError invalidField(String field, String message) {
    return new ApiError(
        ApiStatus.BAD_REQUEST,
        "VALIDATION_FAILED",
        message,
        List.of(Map.of("field", field, "message", message)));
  }

  private String randomToken() {
    return Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes(TOKEN_BYTES));
  }

  private String signedCsrfToken() {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES)
      throw new IllegalStateException(
          "WAYGO_TOKEN_ENCRYPTION_KEY must contain 32 base64-decoded bytes");
    String nonce = randomToken();
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(csrfSigningKey(), "HmacSHA256"));
      return nonce
          + "."
          + Base64.getUrlEncoder()
              .withoutPadding()
              .encodeToString(mac.doFinal(nonce.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception exception) {
      throw new IllegalStateException("Unable to sign CSRF token", exception);
    }
  }

  private boolean validCsrfSignature(String token) {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES) return false;
    int separator = token.lastIndexOf('.');
    if (separator <= 0 || separator == token.length() - 1) return false;
    String nonce = token.substring(0, separator);
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(csrfSigningKey(), "HmacSHA256"));
      byte[] submitted = Base64.getUrlDecoder().decode(token.substring(separator + 1));
      return MessageDigest.isEqual(submitted, mac.doFinal(nonce.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception exception) {
      return false;
    }
  }

  private byte[] csrfSigningKey() {
    byte[] context = "WAYGO CSRF signing key v1".getBytes(StandardCharsets.UTF_8);
    byte[] material = new byte[context.length + encryptionKey.length];
    System.arraycopy(context, 0, material, 0, context.length);
    System.arraycopy(encryptionKey, 0, material, context.length, encryptionKey.length);
    return digest(material);
  }

  private byte[] randomBytes(int size) {
    byte[] bytes = new byte[size];
    random.nextBytes(bytes);
    return bytes;
  }

  private byte[] digest(String value) {
    return digest(value.getBytes(StandardCharsets.UTF_8));
  }

  private byte[] digest(byte[] value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value);
    } catch (Exception exception) {
      throw new IllegalStateException(exception);
    }
  }

  private String cookie(HttpServletRequest request, String name) {
    if (request.getCookies() == null) return null;
    for (Cookie cookie : request.getCookies())
      if (name.equals(cookie.getName())) return cookie.getValue();
    return null;
  }

  private void updateSessionCookiesAfterCommit(
      HttpServletRequest request, String session, Duration lifetime) {
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            setCookie(request, SESSION_COOKIE, session, lifetime);
            setCookie(request, CSRF_COOKIE, "", Duration.ZERO);
          }
        });
  }

  private void setCookie(HttpServletRequest request, String name, String value, Duration lifetime) {
    HttpServletResponse response = (HttpServletResponse) request.getAttribute("waygo.response");
    if (response == null)
      response =
          ((org.springframework.web.context.request.ServletRequestAttributes)
                  org.springframework.web.context.request.RequestContextHolder
                      .currentRequestAttributes())
              .getResponse();
    if (response == null) return;
    org.springframework.http.ResponseCookie.ResponseCookieBuilder builder =
        org.springframework.http.ResponseCookie.from(name, value)
            .httpOnly(true)
            .secure(secureCookie)
            .sameSite("Lax")
            .path("/")
            .maxAge(lifetime);
    response.addHeader("Set-Cookie", builder.build().toString());
  }
}

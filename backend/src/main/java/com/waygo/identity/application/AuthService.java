package com.waygo.identity.application;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
  public static final String SESSION_COOKIE = "WAYGO_SESSION";
  public static final String CSRF_COOKIE = "WAYGO_CSRF";
  private static final int VERIFY_TOKEN_KIND = 1;
  private static final int RESET_TOKEN_KIND = 2;
  public static final int PASSWORD_MINIMUM_BYTES = 8;
  public static final int PASSWORD_MAXIMUM_BYTES = 72;
  public static final int EMAIL_MAXIMUM_LENGTH = 254;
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
  private static final String[] PUBLIC_FIELDS = {
    "userId", "nickname", "school", "college", "gender", "avatarUrl"
  };
  private static final Map<String, Integer> GENDERS =
      Map.of(
          "MALE", GENDER_MALE,
          "FEMALE", GENDER_FEMALE,
          "NON_BINARY", GENDER_NON_BINARY,
          "OTHER", GENDER_OTHER);

  private final JdbcTemplate jdbc;
  private final org.springframework.mail.javamail.JavaMailSender mailSender;
  private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
  private final SecureRandom random = new SecureRandom();
  private final byte[] encryptionKey;
  private final String publicUrl;
  private final boolean secureCookie;
  private final int resetRequestLimit;
  private final java.nio.file.Path avatars;

  public AuthService(
      JdbcTemplate jdbc,
      org.springframework.mail.javamail.JavaMailSender mailSender,
      @Value("${waygo.token-encryption-key:}") String encryptionKey,
      @Value("${waygo.public-url}") String publicUrl,
      @Value("${waygo.cookie-secure:true}") boolean secureCookie,
      @Value("${waygo.reset-request-limit:5}") int resetRequestLimit,
      @Value("${waygo.avatar-directory:.data/avatars}") String avatarDirectory) {
    this.jdbc = jdbc;
    this.mailSender = mailSender;
    this.encryptionKey = encryptionKey.isBlank() ? null : Base64.getDecoder().decode(encryptionKey);
    this.publicUrl = publicUrl;
    this.secureCookie = secureCookie;
    this.resetRequestLimit = resetRequestLimit;
    this.avatars = java.nio.file.Path.of(avatarDirectory).toAbsolutePath().normalize();
  }

  public String csrf(HttpServletRequest request) {
    String existing = cookie(request, CSRF_COOKIE);
    if (existing != null && validCsrfSignature(existing)) return existing;
    String token = signedCsrfToken();
    setCookie(request, CSRF_COOKIE, token, Duration.ofHours(CSRF_LIFETIME_HOURS), true);
    return token;
  }

  @Transactional
  public void register(String email, String password) {
    validatePassword(password);
    String normalizedEmail = normalizeEmail(email);
    if (!jdbc.queryForList(
            "SELECT id FROM user_account WHERE email_normalized=?", Long.class, normalizedEmail)
        .isEmpty()) return;
    String token = randomToken();
    jdbc.update(
        "INSERT INTO user_account (email_normalized,password_hash,created_at) VALUES (?,?,UTC_TIMESTAMP(3))",
        normalizedEmail,
        passwords.encode(password));
    long userId =
        jdbc.queryForObject(
            "SELECT id FROM user_account WHERE email_normalized=?", Long.class, normalizedEmail);
    createProfileAndSchedule(userId);
    createToken(
        userId,
        VERIFY_TOKEN_KIND,
        token,
        Duration.ofHours(VERIFY_TOKEN_LIFETIME_HOURS),
        normalizedEmail);
  }

  @Transactional
  public void verify(String token) {
    long userId = consumeToken(token, VERIFY_TOKEN_KIND);
    jdbc.update("UPDATE user_account SET email_verified_at=UTC_TIMESTAMP(3) WHERE id=?", userId);
  }

  @Transactional
  public Map<String, Object> login(String email, String password, HttpServletRequest request) {
    List<Account> accounts =
        jdbc.query(
            "SELECT id, password_hash, status, email_verified_at FROM user_account WHERE email_normalized=?",
            (rs, row) ->
                new Account(
                    rs.getLong("id"),
                    rs.getString("password_hash"),
                    rs.getInt("status"),
                    rs.getTimestamp("email_verified_at")),
            normalizeEmail(email));
    Account account = accounts.isEmpty() ? null : accounts.getFirst();
    if (account == null
        || account.status() != 1
        || !passwords.matches(password, account.passwordHash()))
      throw new ApiError(ApiStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "邮箱或密码不正确");
    String session = randomToken();
    byte[] csrfSecret = randomBytes(TOKEN_BYTES);
    jdbc.update(
        "INSERT INTO login_session (user_id,session_digest,csrf_secret,created_at,expires_at) VALUES (?,?,?,UTC_TIMESTAMP(3),?)",
        account.id(),
        digest(session),
        csrfSecret,
        Timestamp.from(Instant.now().plus(Duration.ofDays(SESSION_LIFETIME_DAYS))));
    String csrf = signedCsrfToken();
    setCookie(request, SESSION_COOKIE, session, Duration.ofDays(SESSION_LIFETIME_DAYS), false);
    setCookie(request, CSRF_COOKIE, csrf, Duration.ofHours(CSRF_LIFETIME_HOURS), true);
    jdbc.update(
        "UPDATE login_session SET csrf_secret=? WHERE session_digest=?",
        digest(csrf),
        digest(session));
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("userId", Long.toString(account.id()));
    result.put("emailVerified", account.emailVerifiedAt() != null);
    result.put("profileComplete", profileComplete(account.id()));
    return result;
  }

  @Transactional
  public void logout(HttpServletRequest request) {
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
    if (jdbc.update("DELETE FROM login_session WHERE session_digest=?", digest(session)) == 0)
      throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    setCookie(request, SESSION_COOKIE, "", Duration.ZERO, false);
    setCookie(request, CSRF_COOKIE, "", Duration.ZERO, true);
  }

  @Transactional
  public void requestReset(String email) {
    String normalizedEmail = normalizeEmail(email);
    Long count =
        jdbc.queryForObject(
            "SELECT COUNT(*) FROM auth_token WHERE kind=? AND created_at > DATE_SUB(UTC_TIMESTAMP(3), INTERVAL 1 HOUR) AND user_id=(SELECT id FROM user_account WHERE email_normalized=?)",
            Long.class,
            RESET_TOKEN_KIND,
            normalizedEmail);
    if (count != null && count >= resetRequestLimit)
      throw new ApiError(ApiStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "请求过于频繁，请稍后再试");
    List<Long> ids =
        jdbc.queryForList(
            "SELECT id FROM user_account WHERE email_normalized=?", Long.class, normalizedEmail);
    if (ids.isEmpty()) return;
    jdbc.update(
        "UPDATE auth_token SET used_at=UTC_TIMESTAMP(3) WHERE user_id=? AND kind=? AND used_at IS NULL",
        ids.getFirst(),
        RESET_TOKEN_KIND);
    createToken(
        ids.getFirst(),
        RESET_TOKEN_KIND,
        randomToken(),
        Duration.ofMinutes(RESET_TOKEN_LIFETIME_MINUTES),
        normalizedEmail);
  }

  @Transactional
  public void reset(String token, String newPassword) {
    validatePassword(newPassword);
    long userId = consumeToken(token, RESET_TOKEN_KIND);
    jdbc.update(
        "UPDATE user_account SET password_hash=? WHERE id=?",
        passwords.encode(newPassword),
        userId);
    jdbc.update("DELETE FROM login_session WHERE user_id=?", userId);
  }

  public Map<String, Object> me(HttpServletRequest request) {
    long userId = requireSession(request);
    return ownProfile(userId);
  }

  public Map<String, Object> patchProfile(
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
    if (patch.has("nickname")) updateField(userId, "nickname", nickname);
    if (patch.has("school")) updateField(userId, "school", school);
    if (patch.has("college")) updateField(userId, "college", college);
    if (patch.has("gender"))
      jdbc.update(
          "UPDATE user_profile SET gender=?,updated_at=UTC_TIMESTAMP(3) WHERE user_id=?",
          new Object[] {gender, userId},
          new int[] {java.sql.Types.INTEGER, java.sql.Types.BIGINT});
    return ownProfile(userId);
  }

  public Map<String, Object> publicProfile(HttpServletRequest request, String requestedId) {
    long viewer = requireSession(request);
    long target;
    try {
      target = Long.parseLong(requestedId);
    } catch (NumberFormatException exception) {
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资料不存在");
    }
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            "SELECT CAST(a.id AS CHAR) AS userId,p.nickname,p.school,p.college,p.gender,p.avatar_key FROM user_account a JOIN user_profile p ON p.user_id=a.id WHERE a.id=? AND a.status=1 AND p.nickname IS NOT NULL AND NOT EXISTS (SELECT 1 FROM user_block b WHERE (b.actor_id=? AND b.target_id=a.id) OR (b.actor_id=a.id AND b.target_id=?))",
            target,
            viewer,
            viewer);
    if (rows.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "资料不存在");
    return projectProfile(rows.getFirst(), false);
  }

  public long requireSession(HttpServletRequest request) {
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
    List<Long> ids =
        jdbc.queryForList(
            "SELECT s.user_id FROM login_session s JOIN user_account a ON a.id=s.user_id WHERE s.session_digest=? AND s.expires_at>UTC_TIMESTAMP(3) AND a.status=1",
            Long.class,
            digest(session));
    if (ids.isEmpty()) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    return ids.getFirst();
  }

  public void requireEligibleUser() {
    long userId = SecurityContext.userId();
    if (!eligible(userId)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先验证邮箱并完善昵称");
  }

  public long requireSessionValueForFilter(String cookie) {
    return requireSessionValue(cookie);
  }

  public long publicViewer() {
    long userId = SecurityContext.userId();
    if (!eligible(userId)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先验证邮箱并完善昵称");
    return userId;
  }

  public byte[] avatar(HttpServletRequest request, String userId) {
    long viewer = requireSession(request);
    long target;
    try {
      target = Long.parseLong(userId);
    } catch (NumberFormatException exception) {
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    }
    if (viewer != target) {
      if (!eligible(viewer)) throw new ApiError(ApiStatus.FORBIDDEN, "FORBIDDEN", "请先验证邮箱并完善昵称");
      boolean hidden =
          Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS(SELECT 1 FROM user_block WHERE actor_id=? AND target_id=?) OR EXISTS(SELECT 1 FROM user_block WHERE actor_id=? AND target_id=?)",
                  Boolean.class,
                  viewer,
                  target,
                  target,
                  viewer));
      if (hidden) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    }
    List<String> keys =
        jdbc.queryForList(
            "SELECT p.avatar_key FROM user_profile p JOIN user_account a ON a.id=p.user_id AND a.status=1 WHERE p.user_id=? AND p.avatar_key IS NOT NULL",
            String.class,
            target);
    if (keys.isEmpty()) throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    try {
      return java.nio.file.Files.readAllBytes(avatarPath().resolve(keys.getFirst()));
    } catch (java.io.IOException exception) {
      throw new ApiError(ApiStatus.NOT_FOUND, "NOT_FOUND", "头像不存在");
    }
  }

  public Map<String, Object> uploadAvatar(
      HttpServletRequest request, String filename, byte[] bytes, String contentType) {
    long userId = requireSession(request);
    if (bytes.length > MAX_AVATAR_BYTES)
      throw new ApiError(ApiStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "头像文件不能超过 2 MiB");
    if (!"image/png".equals(contentType) && !"image/jpeg".equals(contentType))
      throw new ApiError(
          ApiStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "请选择 JPEG 或 PNG 图片");
    try {
      var imageStream =
          javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(bytes));
      if (imageStream == null)
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
      var readers = javax.imageio.ImageIO.getImageReaders(imageStream);
      if (!readers.hasNext())
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
      var reader = readers.next();
      reader.setInput(imageStream, true, true);
      if (reader.getWidth(0) > MAX_AVATAR_DIMENSION || reader.getHeight(0) > MAX_AVATAR_DIMENSION) {
        reader.dispose();
        imageStream.close();
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片尺寸过大");
      }
      var input = reader.read(0);
      reader.dispose();
      imageStream.close();
      if (input == null) throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
      var output =
          new java.awt.image.BufferedImage(
              input.getWidth(), input.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
      var graphics = output.createGraphics();
      graphics.drawImage(input, 0, 0, null);
      graphics.dispose();
      java.io.ByteArrayOutputStream normalized = new java.io.ByteArrayOutputStream();
      if (!javax.imageio.ImageIO.write(output, "PNG", normalized))
        throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "无法处理图片");
      String key = randomToken().replace("-", "_") + ".png";
      java.nio.file.Files.createDirectories(avatarPath());
      java.nio.file.Files.write(
          avatarPath().resolve(key),
          normalized.toByteArray(),
          java.nio.file.StandardOpenOption.CREATE_NEW);
      jdbc.update(
          "UPDATE user_profile SET avatar_key=?,updated_at=UTC_TIMESTAMP(3) WHERE user_id=?",
          key,
          userId);
      return Map.of("avatarUrl", "/api/v1/users/" + userId + "/avatar");
    } catch (java.io.IOException exception) {
      throw new ApiError(ApiStatus.BAD_REQUEST, "VALIDATION_FAILED", "图片无法读取");
    }
  }

  private java.nio.file.Path avatarPath() {
    return avatars;
  }

  @org.springframework.scheduling.annotation.Scheduled(
      fixedDelayString = "${WAYGO_MAIL_POLL_MILLIS:5000}")
  public void pollMailTasks() {
    deliverMailTasks(mailSender);
  }

  public boolean eligible(long userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT email_verified_at IS NOT NULL AND EXISTS (SELECT 1 FROM user_profile WHERE user_id=a.id AND nickname IS NOT NULL) FROM user_account a WHERE a.id=? AND a.status=1",
            Boolean.class,
            userId));
  }

  public boolean csrfValid(HttpServletRequest request) {
    String submitted = request.getHeader("X-CSRF-Token");
    String browser = cookie(request, CSRF_COOKIE);
    if (submitted == null
        || browser == null
        || !validCsrfSignature(submitted)
        || !MessageDigest.isEqual(
            submitted.getBytes(StandardCharsets.UTF_8), browser.getBytes(StandardCharsets.UTF_8)))
      return false;
    String session = cookie(request, SESSION_COOKIE);
    if (session == null) return true;
    List<byte[]> secrets =
        jdbc.query(
            "SELECT csrf_secret FROM login_session WHERE session_digest=? AND expires_at>UTC_TIMESTAMP(3)",
            (rs, row) -> rs.getBytes("csrf_secret"),
            digest(session));
    return !secrets.isEmpty() && MessageDigest.isEqual(digest(submitted), secrets.getFirst());
  }

  private long requireSessionValue(String cookie) {
    if (cookie == null) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "请先登录");
    List<Long> ids =
        jdbc.queryForList(
            "SELECT s.user_id FROM login_session s JOIN user_account a ON a.id=s.user_id WHERE s.session_digest=? AND s.expires_at>UTC_TIMESTAMP(3) AND a.status=1",
            Long.class,
            digest(cookie));
    if (ids.isEmpty()) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    return ids.getFirst();
  }

  private Map<String, Object> ownProfile(long userId) {
    List<Map<String, Object>> rows =
        jdbc.queryForList(
            "SELECT CAST(a.id AS CHAR) AS userId,a.email_normalized AS email,a.email_verified_at,p.nickname,p.school,p.college,p.gender,p.avatar_key FROM user_account a JOIN user_profile p ON p.user_id=a.id WHERE a.id=?",
            userId);
    if (rows.isEmpty()) throw new ApiError(ApiStatus.UNAUTHORIZED, "AUTH_REQUIRED", "登录状态已失效");
    Map<String, Object> result = projectProfile(rows.getFirst(), true);
    result.put("email", rows.getFirst().get("email"));
    result.put("emailVerified", rows.getFirst().get("email_verified_at") != null);
    result.put("profileComplete", rows.getFirst().get("nickname") != null);
    result.put("roles", List.of());
    result.put("permissions", List.of());
    return result;
  }

  private Map<String, Object> projectProfile(Map<String, Object> row, boolean owner) {
    Map<String, Object> result = new LinkedHashMap<>();
    for (String field : PUBLIC_FIELDS) {
      Object value = row.get(field);
      if (field.equals("gender") && value instanceof Number number)
        value =
            GENDERS.entrySet().stream()
                .filter(entry -> entry.getValue().equals(number.intValue()))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
      if (field.equals("avatarUrl"))
        value =
            row.get("avatar_key") == null ? null : "/api/v1/users/" + row.get("userId") + "/avatar";
      if (!field.equals("avatarUrl") && field.equals("userId")) value = String.valueOf(value);
      result.put(field, value);
    }
    return result;
  }

  private boolean profileComplete(long userId) {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM user_profile WHERE user_id=? AND nickname IS NOT NULL)",
            Boolean.class,
            userId));
  }

  private void createProfileAndSchedule(long userId) {
    jdbc.update(
        "INSERT INTO user_profile (user_id,updated_at) VALUES (?,UTC_TIMESTAMP(3))", userId);
    jdbc.update("INSERT INTO user_schedule_lock (user_id) VALUES (?)", userId);
  }

  private void createToken(long userId, int kind, String token, Duration lifetime, String email) {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES)
      throw new IllegalStateException(
          "WAYGO_TOKEN_ENCRYPTION_KEY must contain 32 base64-decoded bytes");
    jdbc.update(
        "INSERT INTO auth_token (user_id,kind,token_digest,expires_at,created_at) VALUES (?,?,?, ?,UTC_TIMESTAMP(3))",
        userId,
        kind,
        digest(token),
        Timestamp.from(Instant.now().plus(lifetime)));
    long tokenId =
        jdbc.queryForObject(
            "SELECT id FROM auth_token WHERE token_digest=?", Long.class, digest(token));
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
    jdbc.update(
        "INSERT INTO mail_task (token_id,recipient_email,key_version,nonce,encrypted_token,attempts,available_at) VALUES (?,?,?,?,?,0,UTC_TIMESTAMP(3))",
        tokenId,
        email,
        Integer.toString(TOKEN_ENCRYPTION_ALGORITHM),
        nonce,
        ciphertext);
  }

  @Transactional
  public int deliverMailTasks(org.springframework.mail.javamail.JavaMailSender sender) {
    if (encryptionKey == null || encryptionKey.length != TOKEN_BYTES) return 0;
    List<MailTask> tasks =
        jdbc.query(
            "SELECT m.id,m.token_id,m.recipient_email,m.nonce,m.encrypted_token,m.attempts,t.kind,t.expires_at,t.used_at FROM mail_task m JOIN auth_token t ON t.id=m.token_id WHERE m.available_at<=UTC_TIMESTAMP(3) AND m.attempts<? ORDER BY m.id LIMIT ? FOR UPDATE SKIP LOCKED",
            (rs, row) ->
                new MailTask(
                    rs.getLong("id"),
                    rs.getLong("token_id"),
                    rs.getString("recipient_email"),
                    rs.getBytes("nonce"),
                    rs.getBytes("encrypted_token"),
                    rs.getInt("attempts"),
                    rs.getInt("kind"),
                    rs.getTimestamp("expires_at"),
                    rs.getTimestamp("used_at")),
            MAIL_MAX_ATTEMPTS,
            MAIL_BATCH_SIZE);
    for (MailTask task : tasks) {
      if (task.usedAt() != null || task.expiresAt().toInstant().isBefore(Instant.now())) {
        jdbc.update("DELETE FROM mail_task WHERE id=?", task.id());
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
        jdbc.update("DELETE FROM mail_task WHERE id=?", task.id());
      } catch (Exception exception) {
        int attempts =
            jdbc.update(
                "UPDATE mail_task SET attempts=attempts+1,available_at=DATE_ADD(UTC_TIMESTAMP(3),INTERVAL ? SECOND) WHERE id=? AND attempts<?",
                MAIL_RETRY_SECONDS,
                task.id(),
                MAIL_MAX_ATTEMPTS);
        if (attempts == 0 || task.attempts() + 1 >= MAIL_MAX_ATTEMPTS)
          jdbc.update("DELETE FROM mail_task WHERE id=?", task.id());
      }
    }
    return tasks.size();
  }

  private long consumeToken(String token, int kind) {
    List<Long> ids =
        jdbc.queryForList(
            "SELECT user_id FROM auth_token WHERE token_digest=? AND kind=? AND used_at IS NULL AND expires_at>UTC_TIMESTAMP(3) FOR UPDATE",
            Long.class,
            digest(token),
            kind);
    if (ids.isEmpty()) throw new ApiError(ApiStatus.BAD_REQUEST, "TOKEN_INVALID", "链接无效或已过期");
    int updated =
        jdbc.update(
            "UPDATE auth_token SET used_at=UTC_TIMESTAMP(3) WHERE token_digest=? AND used_at IS NULL",
            digest(token));
    if (updated != 1) throw new ApiError(ApiStatus.BAD_REQUEST, "TOKEN_INVALID", "链接无效或已过期");
    return ids.getFirst();
  }

  private void updateField(long userId, String field, String value) {
    if (value != null && value.isEmpty()) value = null;
    jdbc.update(
        "UPDATE user_profile SET " + field + "=?,updated_at=UTC_TIMESTAMP(3) WHERE user_id=?",
        new Object[] {value, userId},
        new int[] {java.sql.Types.VARCHAR, java.sql.Types.BIGINT});
  }

  private String field(tools.jackson.databind.JsonNode patch, String name) {
    if (!patch.has(name) || patch.get(name).isNull()) return null;
    if (!patch.get(name).isTextual()) throw invalidField(name, "字段格式无效");
    return patch.get(name).asText();
  }

  private void validatePassword(String password) {
    int length = password.getBytes(StandardCharsets.UTF_8).length;
    if (length < PASSWORD_MINIMUM_BYTES || length > PASSWORD_MAXIMUM_BYTES)
      throw invalidField("password", "密码长度须为 8 到 72 个 UTF-8 字节");
  }

  private String normalizeEmail(String email) {
    String normalized = email.strip().toLowerCase(java.util.Locale.ROOT);
    if (normalized.length() > EMAIL_MAXIMUM_LENGTH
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

  private void setCookie(
      HttpServletRequest request, String name, String value, Duration lifetime, boolean readable) {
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
            .httpOnly(!readable)
            .secure(secureCookie)
            .sameSite("Lax")
            .path("/")
            .maxAge(lifetime);
    response.addHeader("Set-Cookie", builder.build().toString());
  }

  private record Account(long id, String passwordHash, int status, Timestamp emailVerifiedAt) {}

  private record MailTask(
      long id,
      long tokenId,
      String email,
      byte[] nonce,
      byte[] ciphertext,
      int attempts,
      int kind,
      Timestamp expiresAt,
      Timestamp usedAt) {}

  public static final class ApiError extends RuntimeException {
    private final int status;
    private final String code;
    private final List<Map<String, String>> fieldErrors;

    public ApiError(int status, String code, String message) {
      this(status, code, message, List.of());
    }

    public ApiError(int status, String code, String message, List<Map<String, String>> errors) {
      super(message);
      this.status = status;
      this.code = code;
      this.fieldErrors = errors;
    }

    public int status() {
      return status;
    }

    public String code() {
      return code;
    }

    public List<Map<String, String>> fieldErrors() {
      return fieldErrors;
    }
  }
}

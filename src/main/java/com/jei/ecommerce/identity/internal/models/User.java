package com.jei.ecommerce.identity.internal.models;

import com.jei.ecommerce.shared.models.AuditableEntity;
import com.jei.ecommerce.shared.utils.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends AuditableEntity {

  @Id
  @Column(name = "id", nullable = false, updatable = false)
  private UUID id;

  @Column(name = "email", nullable = false, unique = true, columnDefinition = "citext")
  private String email;

  @Column(name = "password_hash", nullable = false)
  private String passwordHash;

  @Column(name = "full_name", nullable = false, length = 120)
  private String fullName;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", nullable = false, length = 20)
  private Role role;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20)
  private UserStatus status;

  private User(
      UUID id, String email, String passwordHash, String fullName, Role role, UserStatus status) {
    this.id = Objects.requireNonNull(id, "id must not be null");
    this.email = normalizeEmail(email);
    this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash must not be null");
    this.fullName = normalizeFullName(fullName);
    this.role = Objects.requireNonNull(role, "role must not be null");
    this.status = Objects.requireNonNull(status, "status must not be null");
  }

  public static User registerCustomer(String email, String passwordHash, String fullName) {
    return new User(
        UuidV7Generator.next(), email, passwordHash, fullName, Role.CUSTOMER, UserStatus.ACTIVE);
  }

  public static User createWithRole(
      String email, String passwordHash, String fullName, Role role) {
    return new User(UuidV7Generator.next(), email, passwordHash, fullName, role, UserStatus.ACTIVE);
  }

  public boolean isActive() {
    return this.status == UserStatus.ACTIVE;
  }

  public void updateProfile(String fullName) {
    this.fullName = normalizeFullName(fullName);
  }

  public static String normalizeEmail(String rawEmail) {
    Objects.requireNonNull(rawEmail, "email must not be null");
    return rawEmail.trim().toLowerCase(Locale.ROOT);
  }

  private static String normalizeFullName(String rawName) {
    Objects.requireNonNull(rawName, "fullName must not be null");
    String trimmed = rawName.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException("fullName must not be blank");
    }
    return trimmed;
  }
}

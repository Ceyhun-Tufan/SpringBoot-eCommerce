package com.jei.ecommerce.identity.internal.services;

import com.jei.ecommerce.identity.api.IdentityQueryPort;
import com.jei.ecommerce.identity.api.UserSummary;
import com.jei.ecommerce.identity.internal.models.User;
import com.jei.ecommerce.identity.internal.repositories.UserRepository;
import com.jei.ecommerce.shared.exceptions.ResourceNotFoundException;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService implements IdentityQueryPort {

  private final UserRepository userRepository;

  @Override
  @Transactional(readOnly = true)
  public Optional<UserSummary> findById(UUID userId) {
    return userRepository.findById(userId).map(UserService::toSummary);
  }

  @Transactional(readOnly = true)
  public UserSummary getRequiredUser(UUID userId) {
    return userRepository
        .findById(userId)
        .map(UserService::toSummary)
        .orElseThrow(() -> new ResourceNotFoundException("User", userId));
  }

  @Transactional
  public UserSummary updateProfile(UUID userId, String fullName) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User", userId));
    user.updateProfile(fullName);
    return toSummary(user);
  }

  public static UserSummary toSummary(User user) {
    return new UserSummary(
        user.getId(),
        user.getEmail(),
        user.getFullName(),
        user.getRole().name(),
        user.getCreatedAt());
  }
}

package com.app.expiry_system.auth.service;

import com.app.expiry_system.common.exception.ForbiddenException;
import com.app.expiry_system.auth.dto.UserResponse;
import com.app.expiry_system.auth.dto.UserUpdateRequest;
import com.app.expiry_system.auth.entity.AppUser;
import com.app.expiry_system.auth.entity.UserRole;
import com.app.expiry_system.auth.repository.AppUserRepository;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final AppUserRepository appUserRepository;

    public UserService(AppUserRepository appUserRepository) {
        this.appUserRepository = appUserRepository;
    }

    /** A user can see themselves and the members of their own restaurant, nobody else. */
    public UserResponse getUserById(String id, AppUser currentUser) {
        AppUser user = appUserRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        boolean isSelf = user.getId().equals(currentUser.getId());
        if (!isSelf && !sameRestaurant(user, currentUser)) {
            // same answer as a missing id, so ids of other restaurants' users cannot be probed
            throw new IllegalArgumentException("User not found");
        }
        return toResponse(user);
    }

    @Transactional
    public UserResponse updateUser(String id, UserUpdateRequest request, AppUser currentUser) {
        AppUser user = appUserRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        // Only allow users to update their own profile, OR if the current user is a MANAGER and belongs to the same restaurant
        boolean isSelf = user.getId().equals(currentUser.getId());
        boolean isManagerOfSameRestaurant = currentUser.getRole() == UserRole.MANAGER
                && sameRestaurant(user, currentUser);

        if (!isSelf && !isManagerOfSameRestaurant) {
            throw new ForbiddenException("Unauthorized to update this user");
        }

        if (request.getDisplayName() != null) {
            user.setDisplayName(request.getDisplayName().trim());
        }
        if (request.getRole() != null && request.getRole() != user.getRole()) {
            // Changing role inside a restaurant would let an employee promote themselves to manager.
            // Only allow it for your own account before joining or creating a restaurant.
            if (!isSelf || hasRestaurant(user)) {
                throw new ForbiddenException("Role can only be changed before joining a restaurant");
            }
            user.setRole(request.getRole());
        }
        if (request.getRestaurantId() != null) {
            throw new IllegalArgumentException("Restaurant assignment must be managed through restaurant APIs");
        }

        AppUser updated = appUserRepository.save(user);
        return toResponse(updated);
    }

    /** Members of the caller's own restaurant only (never the whole user table). */
    public List<UserResponse> getUsers(String restaurantId, AppUser currentUser) {
        if (!hasRestaurant(currentUser)) {
            throw new IllegalArgumentException("User is not assigned to any restaurant");
        }
        if (restaurantId != null && !restaurantId.isBlank()
                && !restaurantId.trim().equals(currentUser.getRestaurantId())) {
            throw new ForbiddenException("Unauthorized to access this restaurant");
        }
        return appUserRepository.findByRestaurantId(currentUser.getRestaurantId()).stream()
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    private static boolean hasRestaurant(AppUser user) {
        return user.getRestaurantId() != null && !user.getRestaurantId().isBlank();
    }

    private static boolean sameRestaurant(AppUser a, AppUser b) {
        return hasRestaurant(a) && a.getRestaurantId().equals(b.getRestaurantId());
    }

    public UserResponse toResponse(AppUser user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.getRestaurantId()
        );
    }
}

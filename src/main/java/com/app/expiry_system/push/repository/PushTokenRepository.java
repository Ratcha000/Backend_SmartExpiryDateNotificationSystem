package com.app.expiry_system.push.repository;

import com.app.expiry_system.push.entity.PushToken;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PushTokenRepository extends JpaRepository<PushToken, String> {

    Optional<PushToken> findByToken(String token);

    List<PushToken> findByUserId(String userId);

    void deleteByTokenIn(Collection<String> tokens);
}

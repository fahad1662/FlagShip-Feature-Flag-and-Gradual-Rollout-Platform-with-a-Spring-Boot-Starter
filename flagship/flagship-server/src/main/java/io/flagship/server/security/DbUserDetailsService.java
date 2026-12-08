package io.flagship.server.security;

import io.flagship.server.repo.AppUserRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

/** Loads admin-app users from the database. Project roles are checked separately by {@link ProjectAccess}. */
@Service
public class DbUserDetailsService implements UserDetailsService {
    private final AppUserRepository users;

    public DbUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return users.findByUsername(username)
                .map(u -> User.withUsername(u.getUsername()).password(u.getPasswordHash())
                        .roles(u.isSystemAdmin() ? new String[]{"USER", "SYSTEM_ADMIN"} : new String[]{"USER"})
                        .build())
                .orElseThrow(() -> new UsernameNotFoundException(username));
    }
}

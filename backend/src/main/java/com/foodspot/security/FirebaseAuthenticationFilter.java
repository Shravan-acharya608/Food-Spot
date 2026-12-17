package com.foodspot.security;

import com.foodspot.config.AppProperties;
import com.foodspot.config.FirebaseConfig;
import com.foodspot.dto.ApiResponse;
import com.foodspot.model.AccountStatus;
import com.foodspot.model.UserProfile;
import com.foodspot.model.UserRole;
import com.foodspot.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class FirebaseAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(FirebaseAuthenticationFilter.class);

    private final FirebaseConfig firebaseConfig;
    private final UserRepository userRepository;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public FirebaseAuthenticationFilter(
            FirebaseConfig firebaseConfig,
            UserRepository userRepository,
            AppProperties properties,
            ObjectMapper objectMapper) {
        this.firebaseConfig = firebaseConfig;
        this.userRepository = userRepository;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7).trim();
        if (token.isEmpty()) {
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "Missing bearer token");
            return;
        }

        FirebaseAuth firebaseAuth = firebaseConfig.getFirebaseAuth();
        if (firebaseAuth == null) {
            writeError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "AUTH_NOT_CONFIGURED",
                    "Firebase Admin SDK is not configured on the backend");
            return;
        }

        try {
            FirebaseToken decoded = firebaseAuth.verifyIdToken(token, false);
            UserProfile profile = loadOrProvisionUser(decoded);
            if (profile.getAccountStatus() != AccountStatus.ACTIVE) {
                String reasonNote = (profile.getSuspensionReason() != null && !profile.getSuspensionReason().isBlank())
                        ? " Reason: " + profile.getSuspensionReason()
                        : "";
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "ACCOUNT_INACTIVE",
                        "Your account is currently " + profile.getAccountStatus().name().toLowerCase() + "." + reasonNote);
                return;
            }

            AuthenticatedUser principal = new AuthenticatedUser(profile, decoded.isEmailVerified());
            List<SimpleGrantedAuthority> authorities = profile.getRoles().stream()
                    .map(r -> new SimpleGrantedAuthority("ROLE_" + r.name()))
                    .toList();

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, authorities);
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filterChain.doFilter(request, response);
        } catch (FirebaseAuthException ex) {
            log.warn("Firebase token verification failed: {}", ex.getErrorCode());
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "INVALID_TOKEN", "Invalid or expired authentication token");
        } catch (Exception ex) {
            log.error("Authentication filter error", ex);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "AUTH_ERROR", "Unable to verify authentication");
        }
    }

    private UserProfile loadOrProvisionUser(FirebaseToken decoded) {
        String uid = decoded.getUid();
        long now = System.currentTimeMillis();
        String provider = extractSignInProvider(decoded);

        UserProfile profile = userRepository.findByUid(uid).orElseGet(() -> {
            UserProfile created = new UserProfile();
            created.setUid(uid);
            created.setEmail(decoded.getEmail());
            created.setFullName(decoded.getName() != null && !decoded.getName().isBlank() ? decoded.getName() : "FoodSpot User");
            created.setProfileImageUrl(decoded.getPicture());
            created.setRoles(new ArrayList<>(List.of(UserRole.CUSTOMER)));
            created.setAccountStatus(AccountStatus.ACTIVE);
            created.setEmailVerified(decoded.isEmailVerified());
            created.setPhoneVerified(false);
            created.setAuthProviders(provider != null ? new ArrayList<>(List.of(provider)) : new ArrayList<>());
            created.setNotificationPreferences(Map.of("orders", true, "reservations", true, "offers", true));
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            return created;
        });

        boolean changed = false;
        if (decoded.getName() != null && !decoded.getName().isBlank()
                && (profile.getFullName() == null || profile.getFullName().isBlank() || "FoodSpot User".equals(profile.getFullName()))) {
            profile.setFullName(decoded.getName());
            changed = true;
        }
        if (decoded.getEmail() != null && !decoded.getEmail().equals(profile.getEmail())) {
            profile.setEmail(decoded.getEmail());
            changed = true;
        }
        if (decoded.isEmailVerified() && !profile.isEmailVerified()) {
            profile.setEmailVerified(true);
            changed = true;
        }
        if (provider != null && !profile.getAuthProviders().contains(provider)) {
            profile.getAuthProviders().add(provider);
            changed = true;
        }
        if ((profile.getProfileImageUrl() == null || profile.getProfileImageUrl().isBlank()) && decoded.getPicture() != null) {
            profile.setProfileImageUrl(decoded.getPicture());
            changed = true;
        }
        if (shouldProvisionAdmin(decoded)
                && (!profile.getRoles().contains(UserRole.PLATFORM_ADMIN) || profile.getRoles().size() > 1)) {
            profile.setRoles(new java.util.ArrayList<>(java.util.List.of(UserRole.PLATFORM_ADMIN)));
            changed = true;
            log.info("Provisioned exclusive PLATFORM_ADMIN role for verified user {}", uid);
        } else if (com.foodspot.utility.UserRolePolicy.needsNormalization(profile.getRoles())) {
            profile.setRoles(com.foodspot.utility.UserRolePolicy.normalizeExclusive(profile.getRoles()));
            changed = true;
            log.info("Normalized legacy profile {} to exclusive single role {}", uid, profile.getRoles().get(0));
        }

        if (changed || profile.getCreatedAt() == now) {
            profile.setUpdatedAt(now);
            userRepository.save(profile);
        }
        return profile;
    }

    private boolean shouldProvisionAdmin(FirebaseToken decoded) {
        String adminUid = properties.getInitialAdminUid();
        if (adminUid != null && !adminUid.isBlank() && adminUid.trim().equals(decoded.getUid())) {
            return true;
        }
        String adminEmail = properties.getInitialAdminEmail();
        return adminEmail != null && !adminEmail.isBlank()
                && decoded.isEmailVerified()
                && decoded.getEmail() != null
                && adminEmail.trim().equalsIgnoreCase(decoded.getEmail().trim());
    }

    @SuppressWarnings("unchecked")
    private String extractSignInProvider(FirebaseToken decoded) {
        Object firebaseClaim = decoded.getClaims().get("firebase");
        if (firebaseClaim instanceof Map<?, ?> map) {
            Object provider = map.get("sign_in_provider");
            if (provider != null) {
                return provider.toString();
            }
        }
        return "password";
    }

    private void writeError(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(), ApiResponse.error(message, code));
    }
}

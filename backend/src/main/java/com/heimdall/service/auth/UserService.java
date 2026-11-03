package com.heimdall.service.auth;

import com.heimdall.api.dto.AuthDtos;
import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.persistence.repository.UserRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import com.heimdall.security.HeimdallUserPrincipal;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {
    /** bcrypt only uses the first 72 bytes; anything longer would be silently truncated. */
    private static final int BCRYPT_MAX_BYTES = 72;

    private final UserRepository userRepository;
    private final UserGitHubInstallationRepository installationRepository;
    private final PasswordEncoder passwordEncoder;
    private final RepositoryRepository repositoryRepository;
    private volatile String dummyHash;

    public UserService(UserRepository userRepository, UserGitHubInstallationRepository installationRepository, PasswordEncoder passwordEncoder, RepositoryRepository repositoryRepository) {
        this.userRepository = userRepository;
        this.installationRepository = installationRepository;
        this.passwordEncoder = passwordEncoder;
        this.repositoryRepository = repositoryRepository;
    }

    @Transactional
    public UserEntity register(AuthDtos.RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        String fullName = request.fullName().trim().replaceAll("\\s+", " ");
        if (fullName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Full name is required");
        }
        if (request.password().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not be blank");
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password is too long (maximum 72 bytes, fewer if it contains non-ASCII characters)");
        }
        if (request.password().equalsIgnoreCase(email)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password must not be the same as your email address");
        }
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A user with this email address already exists");
        }
        try {
            // saveAndFlush so a concurrent duplicate registration surfaces here as a 409, not a 500 at commit.
            return userRepository.saveAndFlush(new UserEntity(email, passwordEncoder.encode(request.password()), fullName, "USER"));
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A user with this email address already exists");
        }
    }

    @Transactional(readOnly = true)
    public UserEntity login(AuthDtos.LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        String password = request.password();
        boolean passwordWithinLimit = password.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES;
        UserEntity user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            // Spend comparable time so response timing does not reveal which e-mail addresses exist.
            if (passwordWithinLimit) {
                passwordEncoder.matches(password, dummyHash());
            }
            throw invalidCredentials();
        }
        if (!passwordWithinLimit || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw invalidCredentials();
        }
        return user;
    }

    private ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
    }

    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = passwordEncoder.encode("heimdall-timing-equalizer");
            dummyHash = hash;
        }
        return hash;
    }

    @Transactional(readOnly = true)
    public int getInstallationCount(UserEntity user) {
        return installationRepository.findByUserIdAndStatus(user.getId(), "ACTIVE").size();
    }

    @Transactional(readOnly = true)
    public HeimdallUserPrincipal toPrincipal(UserEntity user) {
        Set<String> authorizedRepositories = new HashSet<>();
        installationRepository.findByUserIdAndStatus(user.getId(), "ACTIVE").forEach(installation ->
            repositoryRepository.findByInstallationIdAndActiveTrue(installation.getInstallationId())
                .forEach(repository -> authorizedRepositories.add(repository.getFullName())));
        return new HeimdallUserPrincipal(user.getId(), user.getEmail(), authorizedRepositories, "ADMIN".equalsIgnoreCase(user.getRole()));
    }

    @Transactional(readOnly = true)
    public AuthDtos.CurrentUserResponse getCurrentUser(HeimdallUserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        UserEntity user = userRepository.findById(principal.getUserId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User session is no longer valid"));
        int count = installationRepository.findByUserIdAndStatus(user.getId(), "ACTIVE").size();
        return new AuthDtos.CurrentUserResponse(user.getId().toString(), user.getEmail(), user.getFullName(), user.getRole(), count);
    }
}

package com.heimdall.api;

import com.heimdall.api.dto.AuthDtos;
import com.heimdall.security.AuthorizationService;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.security.HeimdallUserPrincipal;
import com.heimdall.security.LoginAttemptService;
import com.heimdall.service.auth.UserInstallationService;
import com.heimdall.service.auth.UserService;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import com.heimdall.persistence.entity.UserEntity;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.view.RedirectView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthController.class);

    private final UserService userService;
    private final UserInstallationService installationService;
    private final AuthorizationService authorizationService;
    private final SecurityContextRepository securityContextRepository;
    private final HeimdallProperties properties;
    private final LoginAttemptService loginAttempts;

    public AuthController(
            UserService userService,
            UserInstallationService installationService,
            AuthorizationService authorizationService,
            SecurityContextRepository securityContextRepository,
            HeimdallProperties properties,
            LoginAttemptService loginAttempts) {
        this.userService = userService;
        this.installationService = installationService;
        this.authorizationService = authorizationService;
        this.securityContextRepository = securityContextRepository;
        this.properties = properties;
        this.loginAttempts = loginAttempts;
    }

    @GetMapping("/csrf")
    public ResponseEntity<String> csrf(CsrfToken token) {
        return ResponseEntity.ok(token.getToken());
    }

    @PostMapping("/register")
    public ResponseEntity<AuthDtos.AuthResponse> register(@Valid @RequestBody AuthDtos.RegisterRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        UserEntity user = userService.register(request);
        establishSession(user, servletRequest, servletResponse);
        return ResponseEntity.status(HttpStatus.CREATED).body(toAuthResponse(user));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthDtos.AuthResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request,
            HttpServletRequest servletRequest, HttpServletResponse servletResponse) {
        String attemptKey = LoginAttemptService.key(servletRequest.getRemoteAddr(), request.email());
        loginAttempts.checkAllowed(attemptKey);
        UserEntity user;
        try {
            user = userService.login(request);
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            if (ex.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                loginAttempts.recordFailure(attemptKey);
            }
            throw ex;
        }
        loginAttempts.recordSuccess(attemptKey);
        establishSession(user, servletRequest, servletResponse);
        return ResponseEntity.ok(toAuthResponse(user));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        var session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        response.addHeader("Clear-Site-Data", "\"cache\", \"cookies\"");
        return ResponseEntity.noContent().build();
    }

    private void establishSession(UserEntity user, HttpServletRequest request, HttpServletResponse response) {
        var previousSession = request.getSession(false);
        if (previousSession != null) {
            previousSession.invalidate();
        }
        request.getSession(true);
        HeimdallUserPrincipal principal = userService.toPrincipal(user);
        var authentication = new com.heimdall.security.HeimdallAuthenticationToken(principal);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
    }

    private AuthDtos.AuthResponse toAuthResponse(UserEntity user) {
        return new AuthDtos.AuthResponse(user.getId().toString(), user.getEmail(), user.getFullName(),
                user.getRole(), userService.getInstallationCount(user));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthDtos.CurrentUserResponse> me() {
        HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
        return ResponseEntity.ok(userService.getCurrentUser(principal));
    }

    @GetMapping("/github/connect")
    public ResponseEntity<AuthDtos.ConnectGitHubResponse> connectGitHub() {
        HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
        return ResponseEntity.ok(installationService.getConnectGitHubUrl(principal));
    }

    @PostMapping("/github/callback")
    public ResponseEntity<AuthDtos.UserInstallationDto> handleGitHubCallback(
            @Valid @RequestBody AuthDtos.InstallationCallbackRequest request) {
        HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
        AuthDtos.UserInstallationDto response = installationService.associateInstallation(principal, request);
        return ResponseEntity.ok(response);
    }

    /**
     * Browser redirect target after the person installs the GitHub App. This is a
     * top-level navigation (not an XHR), so every outcome, including failures, is a
     * redirect back to the frontend with a short, non-sensitive status code the UI
     * can
     * translate into a message.
     */
    @GetMapping("/github/callback")
    public RedirectView handleGitHubSetupCallback(
            @RequestParam(value = "installation_id", required = false) Long installationId,
            @RequestParam(value = "state", required = false) String state,
            @RequestParam(value = "code", required = false) String code,
            @RequestParam(value = "setup_action", required = false) String setupAction) {
        if ("request".equals(setupAction)) {
            // An organization owner must approve the installation first; nothing to
            // associate yet.
            return redirectToGitHubPage("github_error", "pending_approval");
        }
        if (setupAction != null && !setupAction.equals("install") && !setupAction.equals("update")) {
            return redirectToGitHubPage("github_error", "unsupported_action");
        }
        if (state == null || state.isBlank() || code == null || code.isBlank()) {
            return redirectToGitHubPage("github_error", "missing_parameters");
        }
        try {
            HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
            // Exchange code for user token and discover installation if not provided.
            String userToken = installationService.exchangeUserAuthorizationCode(code);
            long effectiveInstallationId;
            if (installationId != null && installationId > 0) {
                effectiveInstallationId = installationId;
            } else {
                try {
                    effectiveInstallationId = installationService.findInstallationIdForApp(userToken);
                } catch (org.springframework.web.server.ResponseStatusException missingInstallEx) {
                    if (missingInstallEx.getStatusCode().value() == HttpStatus.PRECONDITION_REQUIRED.value()) {
                        return new RedirectView(installationService.getInstallAppUrl(state));
                    }
                    throw missingInstallEx;
                }
            }
            // Build request DTO
            AuthDtos.InstallationCallbackRequest callbackRequest = new AuthDtos.InstallationCallbackRequest(
                    effectiveInstallationId, state, code);
            installationService.associateInstallation(principal, callbackRequest);
        } catch (org.springframework.web.server.ResponseStatusException ex) {
            return redirectToGitHubPage("github_error", callbackErrorCode(ex));
        } catch (Exception ex) {
            log.error("GitHub installation callback failed unexpectedly", ex);
            return redirectToGitHubPage("github_error", "failed");
        }
        return redirectToGitHubPage("connected", "true");
    }

    private RedirectView redirectToGitHubPage(String key, String value) {
        String frontend = properties.getFrontendUrl();
        if (frontend == null || frontend.isBlank())
            frontend = "http://localhost:5173";
        return new RedirectView(frontend.replaceAll("/+$", "") + "/github?" + key + "=" + value);
    }

    private static String callbackErrorCode(org.springframework.web.server.ResponseStatusException ex) {
        return switch (ex.getStatusCode().value()) {
            case 400 -> "invalid_state";
            case 401 -> "session_expired";
            case 403 -> "access_denied";
            case 409 -> "already_linked";
            case 503 -> "not_configured";
            default -> "failed";
        };
    }

    @GetMapping("/installations")
    public ResponseEntity<List<AuthDtos.UserInstallationDto>> listUserInstallations() {
        HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
        return ResponseEntity.ok(installationService.getUserInstallations(principal));
    }

    @DeleteMapping("/installations/{installationId}")
    public ResponseEntity<Void> removeInstallation(@PathVariable long installationId) {
        HeimdallUserPrincipal principal = authorizationService.getCurrentPrincipal();
        installationService.deleteInstallation(principal, installationId);
        return ResponseEntity.noContent().build();
    }
}
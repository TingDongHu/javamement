package com.example.job.auth;

import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import com.example.job.dto.LoginRequest;
import com.example.job.dto.RegisterRequest;
import com.example.job.dto.TokenResponse;
import com.example.job.dto.UserProfileDto;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
    }

    @Transactional
    public TokenResponse register(RegisterRequest req) {
        if (req.role() == UserRole.ADMIN) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cannot_register_as_admin");
        }
        if (userRepository.existsByEmail(req.email())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "email_exists");
        }
        User u = new User();
        u.setEmail(req.email().toLowerCase().trim());
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setDisplayName(req.displayName() != null ? req.displayName() : req.email());
        u.setRole(req.role());
        u.setEnabled(true);
        userRepository.save(u);
        String token = jwtService.generateToken(u);
        return new TokenResponse(token, u.getId(), u.getEmail(), u.getRole());
    }

    public TokenResponse login(LoginRequest req) {
        User u = userRepository
                .findByEmail(req.email().toLowerCase().trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid_credentials"));
        if (!u.isEnabled() || !passwordEncoder.matches(req.password(), u.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid_credentials");
        }
        String token = jwtService.generateToken(u);
        return new TokenResponse(token, u.getId(), u.getEmail(), u.getRole());
    }

    public UserProfileDto profile(UserPrincipal principal) {
        User u = userRepository
                .findById(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "user_not_found"));
        return new UserProfileDto(u.getId(), u.getEmail(), u.getDisplayName(), u.getRole());
    }
}

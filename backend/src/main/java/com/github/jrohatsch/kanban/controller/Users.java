package com.github.jrohatsch.kanban.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.dto.UserInput;
import com.github.jrohatsch.kanban.entity.UserAccount;
import com.github.jrohatsch.kanban.repository.UserAccountRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

@Controller
@RequestMapping("/api/users")
public class Users {
    @Autowired
    UserAccountRepository userRepository;

    @Autowired
    SseBroadcastService sseBroadcastService;

    @Value("${kanban.upload-dir:./uploads/profile-pictures}")
    private String uploadDir;

    private static final String[] ALLOWED_CONTENT_TYPES = {
        "image/jpeg", "image/png", "image/gif", "image/webp"
    };
    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024;

    @GetMapping
    public @ResponseBody List<UserAccount> getUsers() {
        return userRepository.findAll();
    }

    @GetMapping("/me")
    public @ResponseBody UserAccount getCurrentUser(@AuthenticationPrincipal Jwt jwt) {
        String subject = jwt.getSubject();
        String name = claim(jwt, "preferred_username", "name");

        return userRepository.findById(subject)
            .map(existing -> {
                if (name != null && !name.isBlank() && !name.equals(existing.getName())) {
                    existing.setName(name);
                    UserAccount saved = userRepository.save(existing);
                    sseBroadcastService.notifyBackendUpdated();
                    return saved;
                }
                return existing;
            })
            .orElseGet(() -> {
                // First visit of a (possibly just registered) Keycloak user:
                // provision the backend user row and notify connected clients
                // so they pick the new user up in their user lists right away.
                UserAccount created = new UserAccount(subject, name == null ? subject : name, null);
                UserAccount saved = userRepository.save(created);
                sseBroadcastService.notifyBackendUpdated();
                return saved;
            });
    }

    @GetMapping("/{id}")
    public @ResponseBody UserAccount getUser(@PathVariable String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @PatchMapping("/{id}")
    public @ResponseBody UserAccount updateUser(
            @PathVariable String id,
            @RequestBody UserInput input,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        UserAccount user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        if (input.name() != null) {
            String name = input.name().trim();
            if (name.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
            }
            userRepository.findByName(name).ifPresent(existing -> {
                if (!existing.getId().equals(id)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "A user with this name already exists");
                }
            });
            user.setName(name);
        }

        if (input.picture() != null) {
            user.setPicture(input.picture().trim().isEmpty() ? null : input.picture().trim());
        }

        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    @DeleteMapping("/{id}")
    public void deleteUser(@PathVariable String id, @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        if (!userRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        userRepository.deleteById(id);
        sseBroadcastService.notifyBackendUpdated();
    }

    @PostMapping("/{id}/picture")
    public @ResponseBody UserAccount uploadPicture(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        return uploadPictureInternal(id, file);
    }

    @DeleteMapping("/{id}/picture")
    public @ResponseBody UserAccount deletePicture(
            @PathVariable String id,
            @AuthenticationPrincipal Jwt jwt) {
        requireOwner(id, jwt);
        UserAccount user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        String pictureUrl = user.getPicture();
        if (pictureUrl != null && pictureUrl.startsWith("/uploads/profile-pictures/")) {
            String filename = pictureUrl.substring(pictureUrl.lastIndexOf('/') + 1);
            try {
                Files.deleteIfExists(Paths.get(uploadDir, filename));
            } catch (IOException e) {
                // Best-effort cleanup
            }
        }
        user.setPicture(null);
        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    public UserAccount createUser(UserInput input) {
        String name = input.name() == null ? "" : input.name().trim();
        if (name.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        String password = input.password() == null ? "" : input.password();
        UserAccount user = new UserAccount(java.util.UUID.randomUUID().toString(), name, input.picture(),
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(password));
        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    public @ResponseBody UserAccount uploadPicture(String id, MultipartFile file) {
        return uploadPictureInternal(id, file);
    }

    private UserAccount uploadPictureInternal(String id, MultipartFile file) {
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file provided");
        String contentType = file.getContentType();
        if (contentType == null || !isAllowedContentType(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unsupported file type. Allowed: JPEG, PNG, GIF, WebP");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "File too large. Maximum size is 50 MB");
        }
        if (!userRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }

        try {
            Path dir = Paths.get(uploadDir);
            Files.createDirectories(dir);
            String originalFilename = file.getOriginalFilename();
            String extension = originalFilename != null && originalFilename.contains(".")
                    ? originalFilename.substring(originalFilename.lastIndexOf('.')) : "";
            String safeFilename = java.util.UUID.randomUUID() + extension;
            Files.copy(file.getInputStream(), dir.resolve(safeFilename).normalize());

            UserAccount user = userRepository.findById(id).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
            user.setPicture("/uploads/profile-pictures/" + safeFilename);
            UserAccount saved = userRepository.save(user);
            sseBroadcastService.notifyBackendUpdated();
            return saved;
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save picture");
        }
    }

    private void requireOwner(String id, Jwt jwt) {
        if (!id.equals(jwt.getSubject())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only manage your own profile");
        }
    }

    private String claim(Jwt jwt, String... names) {
        for (String name : names) {
            String value = jwt.getClaimAsString(name);
            if (value != null && !value.isBlank()) return value;
        }
        return null;
    }

    private boolean isAllowedContentType(String contentType) {
        for (String allowed : ALLOWED_CONTENT_TYPES) {
            if (allowed.equalsIgnoreCase(contentType)) return true;
        }
        return false;
    }
}

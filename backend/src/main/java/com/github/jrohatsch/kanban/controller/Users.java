package com.github.jrohatsch.kanban.controller;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RequestPart;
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

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private static final String[] ALLOWED_CONTENT_TYPES = {
        "image/jpeg", "image/png", "image/gif", "image/webp"
    };
    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024; // 50 MB

    @GetMapping("")
    public @ResponseBody List<UserAccount> getUsers() {
        return userRepository.findAll();
    }

    @GetMapping("/{id}")
    public @ResponseBody UserAccount getUser(@PathVariable String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @PostMapping("/create")
    public @ResponseBody UserAccount createUser(@RequestBody UserInput input) {
        String name = normalizeName(input);
        String password = normalizePassword(input);

        UserAccount user = new UserAccount(
                UUID.randomUUID().toString(),
                name,
                input.picture(),
                passwordEncoder.encode(password));
        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    @PatchMapping("/{id}")
    public @ResponseBody UserAccount updateUser(@PathVariable String id, @RequestBody UserInput input) {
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

        if (input.password() != null) {
            String password = input.password().trim();
            if (password.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is required");
            }
            user.setPasswordHash(passwordEncoder.encode(password));
        }

        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    @DeleteMapping("/{id}")
    public void deleteUser(@PathVariable String id) {
        if (!userRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }

        userRepository.deleteById(id);
        sseBroadcastService.notifyBackendUpdated();
    }

    @PostMapping("/authenticate")
    public @ResponseBody UserAccount authenticate(@RequestBody UserInput input) {
        String name = input.name() == null ? "" : input.name().trim();
        String password = input.password() == null ? "" : input.password();

        UserAccount user = userRepository.findByName(name)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        return user;
    }

    @PostMapping("/{id}/picture")
    public @ResponseBody UserAccount uploadPicture(
            @PathVariable String id,
            @RequestPart("file") MultipartFile file) {

        if (!userRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }

        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file provided");
        }

        String contentType = file.getContentType();
        if (contentType == null || !isAllowedContentType(contentType)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unsupported file type. Allowed: JPEG, PNG, GIF, WebP");
        }

        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "File too large. Maximum size is 50 MB");
        }

        try {
            Path dir = Paths.get(uploadDir);
            if (!Files.exists(dir)) {
                Files.createDirectories(dir);
            }

            String originalFilename = file.getOriginalFilename();
            String extension = "";
            if (originalFilename != null && originalFilename.contains(".")) {
                extension = originalFilename.substring(originalFilename.lastIndexOf("."));
            }
            String safeFilename = UUID.randomUUID() + extension;
            Path targetPath = dir.resolve(safeFilename).normalize();

            Files.copy(file.getInputStream(), targetPath);

            UserAccount user = userRepository.findById(id).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
            user.setPicture("/uploads/profile-pictures/" + safeFilename);
            UserAccount saved = userRepository.save(user);
            sseBroadcastService.notifyBackendUpdated();
            return saved;

        } catch (IOException e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save picture");
        }
    }

    @DeleteMapping("/{id}/picture")
    public @ResponseBody UserAccount deletePicture(@PathVariable String id) {
        UserAccount user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        String pictureUrl = user.getPicture();
        if (pictureUrl != null && pictureUrl.startsWith("/uploads/profile-pictures/")) {
            String filename = pictureUrl.substring(pictureUrl.lastIndexOf('/') + 1);
            Path filePath = Paths.get(uploadDir, filename);
            try {
                Files.deleteIfExists(filePath);
            } catch (IOException e) {
                // Best-effort cleanup; don't fail the request
            }
        }

        user.setPicture(null);
        UserAccount saved = userRepository.save(user);
        sseBroadcastService.notifyBackendUpdated();
        return saved;
    }

    private boolean isAllowedContentType(String contentType) {
        for (String allowed : ALLOWED_CONTENT_TYPES) {
            if (allowed.equalsIgnoreCase(contentType)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeName(UserInput input) {
        if (input == null || input.name() == null || input.name().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Name is required");
        }
        return input.name().trim();
    }

    private String normalizePassword(UserInput input) {
        if (input == null || input.password() == null || input.password().trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password is required");
        }
        return input.password().trim();
    }
}

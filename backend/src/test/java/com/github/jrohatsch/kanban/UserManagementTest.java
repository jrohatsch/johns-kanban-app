package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.controller.Users;
import com.github.jrohatsch.kanban.dto.UserInput;
import com.github.jrohatsch.kanban.entity.UserAccount;
import com.github.jrohatsch.kanban.repository.UserAccountRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

class UserManagementTest {

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void createUserHashesPasswordAndNotifiesFrontend() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);

        when(repository.findByName("Alice")).thenReturn(Optional.empty());
        when(repository.save(org.mockito.ArgumentMatchers.any(UserAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserAccount created = controller.createUser(
                new UserInput("Alice", "https://example.test/alice.png", "secret123"));

        assertThat(created.getName()).isEqualTo("Alice");
        assertThat(created.getPicture()).isEqualTo("https://example.test/alice.png");
        assertThat(created.getPasswordHash()).isNotEqualTo("secret123");
        assertThat(new BCryptPasswordEncoder().matches("secret123", created.getPasswordHash())).isTrue();
        verify(broadcastService).notifyBackendUpdated();
    }

    @Test
    void uploadPictureFileTooLarge() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);

        String userId = "user-123";
        when(repository.findById(userId)).thenReturn(Optional.of(new UserAccount(userId, "Alice", null, "hash")));
        when(repository.existsById(userId)).thenReturn(true);

        // Mock MultipartFile larger than MAX_FILE_SIZE (50MB)
        MultipartFile mockFile = mock(MultipartFile.class);
        when(mockFile.getContentType()).thenReturn("image/jpeg");
        when(mockFile.getOriginalFilename()).thenReturn("large_image.jpg");
        when(mockFile.getSize()).thenReturn((long) (50 * 1024 * 1024 + 1)); // 50MB + 1 byte

        // Execute and assert exception
        assertThatThrownBy(() -> controller.uploadPicture(userId, mockFile))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("File too large");
        verify(repository, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
    }

    @TempDir
    Path tempDir;

    @Test
    void uploadPictureSavesFileAndUpdatesUser() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);
        setField(controller, "uploadDir", tempDir.toString());

        String userId = "user-123";
        when(repository.findById(userId)).thenReturn(Optional.of(new UserAccount(userId, "Alice", null, "hash")));
        when(repository.existsById(userId)).thenReturn(true);
        when(repository.save(org.mockito.ArgumentMatchers.any(UserAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Create a dummy image file
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 100, 100);
        g.dispose();

        // Write the image to a byte array
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        byte[] imageBytes = baos.toByteArray();

        // Mock MultipartFile with the image byte array
        MockMultipartFile mockFile = new MockMultipartFile("file", "image.jpg", "image/jpeg", imageBytes);

        UserAccount updatedUser = controller.uploadPicture(userId, mockFile);

        assertThat(updatedUser.getPicture()).startsWith("/uploads/profile-pictures/").endsWith(".jpg");
        String filename = updatedUser.getPicture().substring(updatedUser.getPicture().lastIndexOf('/') + 1);
        assertThat(tempDir.resolve(filename)).exists();
        assertThat(Files.readAllBytes(tempDir.resolve(filename))).isEqualTo(imageBytes);
        verify(repository).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
        verify(broadcastService).notifyBackendUpdated();
    }

    @Test
    void uploadPictureInvalidUser() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);

        String userId = "invalid-user";
        when(repository.findById(userId)).thenReturn(Optional.empty());

        // Create a dummy image file
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 100, 100);
        g.dispose();

        // Write the image to a byte array
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        byte[] imageBytes = baos.toByteArray();

        // Mock MultipartFile with the image byte array
        MockMultipartFile mockFile = new MockMultipartFile("file", "image.jpg", "image/jpeg", imageBytes);

        // Execute and assert exception
        assertThatThrownBy(() -> controller.uploadPicture(userId, mockFile))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("User not found");
        verify(repository, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
    }

    @Test
    void uploadRealJpgPictureForUser(@TempDir Path uploadDir) throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);
        setField(controller, "uploadDir", uploadDir.toString());

        String userId = "user-123";
        UserAccount user = new UserAccount(userId, "Alice", null, "hash");
        when(repository.existsById(userId)).thenReturn(true);
        when(repository.findById(userId)).thenReturn(Optional.of(user));
        when(repository.save(org.mockito.ArgumentMatchers.any(UserAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        BufferedImage image = new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLUE);
        graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        graphics.dispose();

        byte[] jpgBytes;
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            assertThat(ImageIO.write(image, "jpg", output)).isTrue();
            jpgBytes = output.toByteArray();
        }

        MockMultipartFile picture = new MockMultipartFile(
                "file", "alice.jpg", "image/jpeg", jpgBytes);

        UserAccount updated = controller.uploadPicture(userId, picture);

        assertThat(updated.getPicture()).startsWith("/uploads/profile-pictures/").endsWith(".jpg");
        String filename = updated.getPicture().substring(updated.getPicture().lastIndexOf('/') + 1);
        assertThat(uploadDir.resolve(filename)).exists();
        assertThat(Files.readAllBytes(uploadDir.resolve(filename))).isEqualTo(jpgBytes);
        verify(repository).save(user);
        verify(broadcastService).notifyBackendUpdated();
    }
}

package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import com.github.jrohatsch.kanban.controller.Users;
import com.github.jrohatsch.kanban.entity.UserAccount;
import com.github.jrohatsch.kanban.repository.UserAccountRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

class CurrentUserProvisioningTest {

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private Jwt jwt(String subject, String username) {
        return Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject(subject)
                .claim("preferred_username", username)
                .build();
    }

    @Test
    void firstMeCallProvisionsNewUserAndNotifiesClients() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);

        when(repository.findById("user-123")).thenReturn(Optional.empty());
        when(repository.save(org.mockito.ArgumentMatchers.any(UserAccount.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        UserAccount created = controller.getCurrentUser(jwt("user-123", "alice"));

        assertThat(created.getId()).isEqualTo("user-123");
        assertThat(created.getName()).isEqualTo("alice");
        assertThat(created.getPicture()).isNull();
        verify(repository).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
        verify(broadcastService).notifyBackendUpdated();
    }

    @Test
    void meCallForUnchangedExistingUserDoesNotSaveOrNotify() throws Exception {
        UserAccountRepository repository = mock(UserAccountRepository.class);
        SseBroadcastService broadcastService = mock(SseBroadcastService.class);
        Users controller = new Users();
        setField(controller, "userRepository", repository);
        setField(controller, "sseBroadcastService", broadcastService);

        UserAccount existing = new UserAccount("user-123", "alice", null);
        when(repository.findById("user-123")).thenReturn(Optional.of(existing));

        UserAccount result = controller.getCurrentUser(jwt("user-123", "alice"));

        assertThat(result).isSameAs(existing);
        verify(repository, never()).save(org.mockito.ArgumentMatchers.any(UserAccount.class));
        verify(broadcastService, never()).notifyBackendUpdated();
    }
}

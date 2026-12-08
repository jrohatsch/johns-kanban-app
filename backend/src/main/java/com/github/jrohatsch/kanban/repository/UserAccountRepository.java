package com.github.jrohatsch.kanban.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.github.jrohatsch.kanban.entity.UserAccount;

public interface UserAccountRepository extends JpaRepository<UserAccount, String> {
    Optional<UserAccount> findByName(String name);
}

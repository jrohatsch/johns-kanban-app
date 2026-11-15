package com.github.jrohatsch.kanban.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.github.jrohatsch.kanban.entity.Status;

@Repository
public interface StatusRepository extends JpaRepository<Status, String> {
    Optional<Status> findByName(String name);

    Optional<Status> findByNameIgnoreCase(String name);

    boolean existsByName(String name);

    boolean existsByNameIgnoreCase(String name);

    List<Status> findAllByOrderByIndexAsc();

    List<Status> findAllByOrderByIndexAscNameAsc();

    void deleteByName(String name);
}

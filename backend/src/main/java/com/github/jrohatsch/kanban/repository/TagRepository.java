package com.github.jrohatsch.kanban.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.github.jrohatsch.kanban.entity.Tag;

@Repository
public interface TagRepository extends JpaRepository<Tag, String> {
    Optional<Tag> findByName(String name);

    List<Tag> findAllByNameIn(Collection<String> names);
}

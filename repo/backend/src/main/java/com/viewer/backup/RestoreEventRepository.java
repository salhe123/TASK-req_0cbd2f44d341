package com.viewer.backup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RestoreEventRepository extends JpaRepository<RestoreEvent, UUID> {
}

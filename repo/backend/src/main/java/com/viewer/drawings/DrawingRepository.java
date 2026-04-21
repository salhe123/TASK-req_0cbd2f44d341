package com.viewer.drawings;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DrawingRepository extends JpaRepository<Drawing, UUID> {

    /**
     * Case-insensitive lookup, matching the UNIQUE (project_id, LOWER(sheet_number))
     * index declared in V1 migration.
     */
    @Query("select d from Drawing d where d.projectId = :projectId and lower(d.sheetNumber) = lower(:sheetNumber)")
    Optional<Drawing> findByProjectAndSheetIgnoreCase(@Param("projectId") UUID projectId,
                                                     @Param("sheetNumber") String sheetNumber);

    List<Drawing> findByProjectId(UUID projectId);
}

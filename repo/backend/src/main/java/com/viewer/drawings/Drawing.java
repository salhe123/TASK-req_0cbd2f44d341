package com.viewer.drawings;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "drawings")
public class Drawing {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "project_id", nullable = false, columnDefinition = "uuid")
    private UUID projectId;

    @Column(name = "sheet_number", nullable = false, length = 100)
    private String sheetNumber;

    @Column(length = 255)
    private String title;

    @Column(length = 50)
    private String discipline;

    @Column(name = "sheet_size", length = 50)
    private String sheetSize;

    @Enumerated(EnumType.STRING)
    @Column(name = "native_unit", nullable = false, length = 20)
    private NativeUnit nativeUnit = NativeUnit.UNITLESS;

    /**
     * Multiplier applied to raw coordinate deltas during measurement.
     * Stored as a positive double; the DB CHECK in V6 enforces {@code > 0}.
     */
    @Column(name = "scale_factor", nullable = false)
    private double scaleFactor = 1.0;

    public double getScaleFactor() { return scaleFactor; }
    public void setScaleFactor(double scaleFactor) { this.scaleFactor = scaleFactor; }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getProjectId() { return projectId; }
    public void setProjectId(UUID projectId) { this.projectId = projectId; }

    public String getSheetNumber() { return sheetNumber; }
    public void setSheetNumber(String sheetNumber) { this.sheetNumber = sheetNumber; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDiscipline() { return discipline; }
    public void setDiscipline(String discipline) { this.discipline = discipline; }

    public String getSheetSize() { return sheetSize; }
    public void setSheetSize(String sheetSize) { this.sheetSize = sheetSize; }

    public NativeUnit getNativeUnit() { return nativeUnit; }
    public void setNativeUnit(NativeUnit nativeUnit) { this.nativeUnit = nativeUnit; }
}

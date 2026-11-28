package com.fidegresa.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Hoja del Libro de Reclamaciones de Fidegresa (Ley 29571): reclamo, queja, solicitud de cancelación o comentario
 * de un negocio que usa la plataforma. No depende de ningún negocio de la base: se conserva aunque se borre una cuenta.
 */
@Entity
@Table(name = "complaints", indexes = @Index(name = "idx_complaint_created", columnList = "created_at"))
@Getter
@Setter
@NoArgsConstructor
public class Complaint {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Número correlativo que recibe quien reclama: 2026-000001. */
    @Column(length = 16, unique = true)
    private String code;

    /** RECLAMO, QUEJA, CANCELACION o COMENTARIO. */
    @Column(nullable = false, length = 20)
    private String type;

    @Column(name = "full_name", nullable = false, length = 120)
    private String fullName;

    /** DNI, CE, RUC o PASAPORTE. */
    @Column(name = "document_type", nullable = false, length = 10)
    private String documentType;

    @Column(name = "document_number", nullable = false, length = 15)
    private String documentNumber;

    @Column(nullable = false, length = 160)
    private String email;

    @Column(length = 20)
    private String phone;

    @Column(length = 200)
    private String address;

    @Column(name = "business_name", length = 120)
    private String businessName;

    @Column(name = "plan_id", length = 20)
    private String planId;

    /** Monto reclamado en soles (opcional). */
    @Column(precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 2000)
    private String detail;

    /** Lo que pide quien reclama (pedido). */
    @Column(name = "request_text", length = 1000)
    private String requestText;

    @Column(nullable = false, length = 20)
    private String status = "RECIBIDO";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** Fecha límite de respuesta: 15 días hábiles. */
    @Column(name = "response_due_by", nullable = false)
    private LocalDate responseDueBy;
}

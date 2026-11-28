package com.fidegresa.complaint;

import com.fidegresa.common.ApiException;
import com.fidegresa.common.Plans;
import com.fidegresa.common.Texts;
import com.fidegresa.model.Complaint;
import com.fidegresa.repository.ComplaintRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;

/** Libro de Reclamaciones de Fidegresa: valida la hoja, la guarda con su número y pide los correos de copia. */
@Service
public class ComplaintService {
    static final ZoneId LIMA = ZoneId.of("America/Lima");
    static final int RESPONSE_BUSINESS_DAYS = 15;
    static final Map<String, String> TYPES = Map.of(
            "RECLAMO", "Reclamo",
            "QUEJA", "Queja",
            "CANCELACION", "Solicitud de cancelación",
            "COMENTARIO", "Comentario o sugerencia");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999.99");

    public record ComplaintRequest(String type, String fullName, String documentType, String documentNumber, String email, String phone,
                                   String address, String businessName, String planId, BigDecimal amount, String detail, String request,
                                   Boolean consent) {
    }

    /** Lo que ve quien reclama al enviar: su número, el tipo y hasta cuándo se le responde. */
    public record ComplaintResponse(String code, String type, String typeLabel, Instant createdAt, LocalDate responseDueBy, String email) {
    }

    private final ComplaintRepository complaints;
    private final ApplicationEventPublisher events;

    public ComplaintService(ComplaintRepository complaints, ApplicationEventPublisher events) {
        this.complaints = complaints;
        this.events = events;
    }

    @Transactional
    public ComplaintResponse submit(ComplaintRequest request) {
        if (request == null) throw ApiException.badRequest("Completa el formulario.");
        String type = request.type() == null ? "" : request.type().trim().toUpperCase(Locale.ROOT);
        if (!TYPES.containsKey(type)) throw ApiException.badRequest("Elige el tipo de solicitud.");
        boolean formal = "RECLAMO".equals(type) || "QUEJA".equals(type);

        Complaint complaint = new Complaint();
        complaint.setType(type);
        complaint.setFullName(text(request.fullName(), 120, "Escribe tu nombre completo.", true));
        String documentType = request.documentType() == null ? "" : request.documentType().trim().toUpperCase(Locale.ROOT);
        complaint.setDocumentType(documentType);
        complaint.setDocumentNumber(document(documentType, request.documentNumber()));
        String email = Texts.required(request.email(), "Escribe tu correo.").toLowerCase(Locale.ROOT);
        if (email.length() > 160 || !Texts.EMAIL.matcher(email).matches()) throw ApiException.badRequest("Escribe un correo válido.");
        complaint.setEmail(email);
        complaint.setPhone(phone(request.phone()));
        complaint.setAddress(text(request.address(), 200, "Escribe tu domicilio o el de tu negocio.", formal));
        complaint.setBusinessName(text(request.businessName(), 120, null, false));
        if (request.planId() != null && !request.planId().isBlank()) {
            complaint.setPlanId(Plans.find(request.planId()).map(Plans.Plan::id).orElseThrow(() -> ApiException.badRequest("Elige un plan válido.")));
        }
        complaint.setAmount(amount(request.amount()));
        String detail = text(request.detail(), 2000, "Cuéntanos el detalle.", true);
        if (detail.length() < 10) throw ApiException.badRequest("Cuéntanos el detalle con un poco más de información.");
        complaint.setDetail(detail);
        complaint.setRequestText(text(request.request(), 1000, "Escribe qué solicitas.", !"COMENTARIO".equals(type)));
        if (!Boolean.TRUE.equals(request.consent())) throw ApiException.badRequest("Acepta el tratamiento de tus datos para registrar tu solicitud.");

        LocalDate today = LocalDate.now(LIMA);
        complaint.setResponseDueBy(addBusinessDays(today, RESPONSE_BUSINESS_DAYS));
        complaints.saveAndFlush(complaint);
        complaint.setCode(code(today.getYear(), complaint.getId()));
        events.publishEvent(new ComplaintSubmittedEvent(complaint.getId())); // copias por correo, después de guardar
        return new ComplaintResponse(complaint.getCode(), type, TYPES.get(type), complaint.getCreatedAt(), complaint.getResponseDueBy(), email);
    }

    /** 2026-000123: el año y el número de hoja (único y correlativo). */
    static String code(int year, long id) {
        return year + "-" + String.format("%06d", id);
    }

    /** Días hábiles de lunes a viernes (los feriados no se descuentan: la fecha es la máxima a esperar). */
    static LocalDate addBusinessDays(LocalDate from, int days) {
        LocalDate date = from;
        int added = 0;
        while (added < days) {
            date = date.plusDays(1);
            if (date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY) added++;
        }
        return date;
    }

    private static String text(String value, int max, String requiredMessage, boolean required) {
        String clean = value == null ? "" : value.trim();
        if (clean.isEmpty()) {
            if (required) throw ApiException.badRequest(requiredMessage);
            return null;
        }
        if (clean.length() > max) throw ApiException.badRequest("Usa hasta " + max + " caracteres.");
        return clean;
    }

    /** DNI 8 dígitos, RUC 11 dígitos, CE o pasaporte de 6 a 12 letras o números. */
    static String document(String type, String number) {
        String clean = number == null ? "" : number.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]", "");
        switch (type) {
            case "DNI" -> {
                if (!clean.matches("\\d{8}")) throw ApiException.badRequest("El DNI debe tener 8 dígitos.");
            }
            case "RUC" -> {
                if (!clean.matches("(10|15|16|17|20)\\d{9}")) throw ApiException.badRequest("El RUC debe tener 11 dígitos y empezar con 10 o 20.");
            }
            case "CE", "PASAPORTE" -> {
                if (!clean.matches("[A-Z0-9]{6,12}")) throw ApiException.badRequest("El documento debe tener entre 6 y 12 letras o números.");
            }
            default -> throw ApiException.badRequest("Elige el tipo de documento.");
        }
        return clean;
    }

    private static String phone(String value) {
        if (value == null || value.isBlank()) return null;
        String digits = value.replaceAll("[^\\d+]", "");
        if (digits.replace("+", "").length() < 7 || digits.length() > 16) throw ApiException.badRequest("Escribe un teléfono válido.");
        return digits;
    }

    private static BigDecimal amount(BigDecimal value) {
        if (value == null) return null;
        if (value.signum() < 0 || value.compareTo(MAX_AMOUNT) > 0) throw ApiException.badRequest("El monto debe estar entre S/ 0.00 y S/ 99,999.99.");
        if (value.stripTrailingZeros().scale() > 2) throw ApiException.badRequest("El monto puede tener hasta 2 decimales.");
        return value.setScale(2);
    }
}

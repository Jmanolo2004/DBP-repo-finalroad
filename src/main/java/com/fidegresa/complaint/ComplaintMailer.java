package com.fidegresa.complaint;

import com.fidegresa.common.Plans;
import com.fidegresa.mail.EmailTemplates;
import com.fidegresa.mail.MailGateway;
import com.fidegresa.model.Complaint;
import com.fidegresa.repository.ComplaintRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Después de guardar la hoja: copia a quien la envió (con su número y el plazo de respuesta) y aviso al equipo
 * (COMPLAINTS_EMAIL). Si un correo falla, el reclamo igual queda registrado.
 */
@Component
class ComplaintMailer {
    private static final Logger log = LoggerFactory.getLogger(ComplaintMailer.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.of("es", "PE"));
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ComplaintService.LIMA);

    private final ComplaintRepository complaints;
    private final MailGateway gateway;
    private final String teamEmail;

    ComplaintMailer(ComplaintRepository complaints, MailGateway gateway, @Value("${app.complaints.email:}") String teamEmail) {
        this.complaints = complaints;
        this.gateway = gateway;
        this.teamEmail = teamEmail == null ? "" : teamEmail.trim();
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSubmitted(ComplaintSubmittedEvent event) {
        Complaint complaint = complaints.findById(event.complaintId()).orElse(null);
        if (complaint == null) return;
        send(complaint.getEmail(), "Fidegresa · Recibimos tu " + label(complaint).toLowerCase(Locale.ROOT) + " N.° " + complaint.getCode(),
                intro(complaint), complaint);
        if (!teamEmail.isEmpty()) {
            send(teamEmail, "[Libro de Reclamaciones] " + label(complaint) + " N.° " + complaint.getCode() + " · " + complaint.getFullName(),
                    List.of("Llegó una nueva hoja del Libro de Reclamaciones. Respóndela a más tardar el " + DATE.format(complaint.getResponseDueBy())
                            + ", por correo a " + complaint.getEmail() + "."), complaint);
        }
    }

    private void send(String to, String subject, List<String> paragraphs, Complaint complaint) {
        List<String[]> rows = rows(complaint);
        try {
            gateway.send(new MailGateway.Mail(to, subject.replaceAll("[\\r\\n]+", " "), html(subject, paragraphs, rows), text(paragraphs, rows), null));
        } catch (Exception e) {
            log.warn("No se pudo enviar el correo de la hoja {} a {}: {}", complaint.getCode(), to, e.getMessage());
        }
    }

    /** Qué le decimos a quien envió la hoja, según lo que pidió. */
    static List<String> intro(Complaint complaint) {
        String name = complaint.getFullName().split("\\s+")[0];
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add("Hola, " + name + ". Registramos tu " + label(complaint).toLowerCase(Locale.ROOT) + " con el número " + complaint.getCode()
                + ". Guarda este correo: es tu constancia.");
        switch (complaint.getType()) {
            case "RECLAMO", "QUEJA" -> {
                paragraphs.add("Te responderemos por correo en un plazo máximo de 15 días hábiles, a más tardar el "
                        + DATE.format(complaint.getResponseDueBy()) + ".");
                paragraphs.add("La formulación del reclamo no impide acudir a otras vías de solución de controversias ni es requisito previo "
                        + "para interponer una denuncia ante el INDECOPI.");
            }
            case "CANCELACION" -> paragraphs.add("Nuestro equipo revisará tu solicitud y te confirmará por correo la cancelación y la fecha en que "
                    + "se hará efectiva, a más tardar el " + DATE.format(complaint.getResponseDueBy()) + ".");
            default -> paragraphs.add("Gracias por ayudarnos a mejorar Fidegresa. Si tu comentario necesita respuesta, te escribiremos a este correo.");
        }
        return paragraphs;
    }

    static String label(Complaint complaint) {
        return ComplaintService.TYPES.getOrDefault(complaint.getType(), "Solicitud");
    }

    private static List<String[]> rows(Complaint c) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"Número", c.getCode()});
        rows.add(new String[]{"Fecha", DATE_TIME.format(c.getCreatedAt())});
        rows.add(new String[]{"Tipo", label(c)});
        rows.add(new String[]{"Nombre", c.getFullName()});
        rows.add(new String[]{"Documento", c.getDocumentType() + " " + c.getDocumentNumber()});
        rows.add(new String[]{"Correo", c.getEmail()});
        if (c.getPhone() != null) rows.add(new String[]{"Teléfono", c.getPhone()});
        if (c.getAddress() != null) rows.add(new String[]{"Domicilio", c.getAddress()});
        if (c.getBusinessName() != null) rows.add(new String[]{"Negocio", c.getBusinessName()});
        if (c.getPlanId() != null) rows.add(new String[]{"Plan", Plans.of(c.getPlanId()).name()});
        if (c.getAmount() != null) rows.add(new String[]{"Monto reclamado", "S/ " + c.getAmount().toPlainString()});
        rows.add(new String[]{"Detalle", c.getDetail()});
        if (c.getRequestText() != null) rows.add(new String[]{"Pedido", c.getRequestText()});
        return rows;
    }

    private static String html(String title, List<String> paragraphs, List<String[]> rows) {
        StringBuilder html = new StringBuilder("<!doctype html><html lang=\"es\"><head><meta charset=\"utf-8\"><title>")
                .append(EmailTemplates.escape(title)).append("</title></head><body style=\"margin:0;background:#f6ecdd;font-family:Arial,Helvetica,sans-serif;color:#2a1a12\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\"><tr><td align=\"center\" style=\"padding:24px 12px\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:600px;background:#fff;border-radius:16px;overflow:hidden\">")
                .append("<tr><td style=\"background:#241510;color:#f6ecdd;padding:18px 24px;font-size:18px;font-weight:bold\">Fidegresa · Libro de Reclamaciones</td></tr>")
                .append("<tr><td style=\"padding:24px\">");
        for (String paragraph : paragraphs) {
            html.append("<p style=\"margin:0 0 14px;font-size:15px;line-height:1.55\">").append(EmailTemplates.escape(paragraph)).append("</p>");
        }
        html.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin-top:8px;border-collapse:collapse;font-size:14px\">");
        for (String[] row : rows) {
            html.append("<tr><td style=\"padding:8px 10px;border-top:1px solid #eee5da;color:#5e4a3c;width:34%;vertical-align:top\">")
                    .append(EmailTemplates.escape(row[0])).append("</td><td style=\"padding:8px 10px;border-top:1px solid #eee5da;white-space:pre-wrap\">")
                    .append(EmailTemplates.escape(row[1])).append("</td></tr>");
        }
        return html.append("</table></td></tr></table></td></tr></table></body></html>").toString();
    }

    private static String text(List<String> paragraphs, List<String[]> rows) {
        StringBuilder text = new StringBuilder();
        paragraphs.forEach(p -> text.append(p).append("\n\n"));
        rows.forEach(r -> text.append(r[0]).append(": ").append(r[1]).append("\n"));
        return text.append("\n— Fidegresa").toString();
    }
}
